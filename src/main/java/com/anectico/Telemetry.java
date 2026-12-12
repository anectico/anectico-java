package com.anectico;

import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.baggage.Baggage;
import io.opentelemetry.api.baggage.propagation.W3CBaggagePropagator;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.logs.Logger;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.context.propagation.TextMapPropagator;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.exporter.otlp.http.metrics.OtlpHttpMetricExporter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.logs.LogRecordProcessor;
import io.opentelemetry.sdk.logs.ReadWriteLogRecord;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.export.MetricReader;
import io.opentelemetry.sdk.metrics.export.PeriodicMetricReader;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.data.LinkData;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import io.opentelemetry.sdk.trace.samplers.SamplingResult;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

final class Telemetry {
    static final String DISTINCT_ID = "anectico.distinct_id";

    interface Exporters {
        SpanExporter spans(AnecticoOptions options);

        MetricReader metrics(AnecticoOptions options);

        LogRecordExporter logs(AnecticoOptions options);
    }

    private enum Mode {
        MANAGED,
        EXISTING,
        OFF
    }

    private final AnecticoOptions options;
    private final OpenTelemetrySdk sdk;
    private final Mode mode;
    private final Diagnostics log;

    private Telemetry(AnecticoOptions options, OpenTelemetrySdk sdk, Mode mode, Diagnostics log) {
        this.options = options;
        this.sdk = sdk;
        this.mode = mode;
        this.log = log;
    }

    static Telemetry managed(AnecticoOptions options, Function<Context, String> identity, Diagnostics log) {
        Exporters exporters = options.seams.exporters != null ? options.seams.exporters : new OtlpExporters();
        Resource resource = resource(options);
        var builder = OpenTelemetrySdk.builder()
            .setPropagators(ContextPropagators.create(TextMapPropagator.composite(
                W3CTraceContextPropagator.getInstance(), W3CBaggagePropagator.getInstance())));
        long delay = options.flushInterval().toMillis();
        if (options.enableTraces()) {
            builder.setTracerProvider(SdkTracerProvider.builder()
                .setResource(resource)
                .setSampler(new ErrorAwareSampler(options.tracesSampleRate(), options.errorsSampleRate()))
                .addSpanProcessor(new IdentitySpanProcessor(identity))
                .addSpanProcessor(BatchSpanProcessor.builder(exporters.spans(options))
                    .setScheduleDelay(delay, TimeUnit.MILLISECONDS)
                    .setExporterTimeout(options.timeout())
                    .build())
                .build());
        }
        if (options.enableMetrics()) {
            builder.setMeterProvider(SdkMeterProvider.builder()
                .setResource(resource)
                .registerMetricReader(exporters.metrics(options))
                .build());
        }
        if (options.enableLogs()) {
            builder.setLoggerProvider(SdkLoggerProvider.builder()
                .setResource(resource)
                .addLogRecordProcessor(new IdentityLogProcessor(identity))
                .addLogRecordProcessor(BatchLogRecordProcessor.builder(exporters.logs(options))
                    .setScheduleDelay(delay, TimeUnit.MILLISECONDS)
                    .setExporterTimeout(options.timeout())
                    .build())
                .build());
        }
        return new Telemetry(options, builder.build(), Mode.MANAGED, log);
    }

    static Telemetry existing(AnecticoOptions options, Diagnostics log) {
        return new Telemetry(options, null, Mode.EXISTING, log);
    }

    static Telemetry off(AnecticoOptions options, Diagnostics log) {
        return new Telemetry(options, null, Mode.OFF, log);
    }

    static Resource resource(AnecticoOptions options) {
        AttributesBuilder attributes = Attributes.builder()
            .put("service.name", options.serviceName() == null ? "" : options.serviceName())
            .put("telemetry.sdk.name", "anectico")
            .put("telemetry.sdk.language", Version.LANGUAGE)
            .put("telemetry.sdk.version", Version.VERSION);
        if (options.release() != null) {
            attributes.put("service.version", options.release());
        }
        if (options.environment() != null) {
            attributes.put("deployment.environment", options.environment());
            attributes.put("deployment.environment.name", options.environment());
        }
        options.resourceAttributes().forEach(attributes::put);
        return Resource.create(attributes.build());
    }

    OpenTelemetry openTelemetry() {
        switch (mode) {
            case MANAGED:
                return sdk;
            case EXISTING:
                return GlobalOpenTelemetry.get();
            default:
                return OpenTelemetry.noop();
        }
    }

    boolean managed() {
        return mode == Mode.MANAGED;
    }

    boolean tracesAvailable() {
        return mode != Mode.OFF && options.enableTraces();
    }

    Tracer tracer() {
        return openTelemetry().getTracerProvider().get(scopeName(), scopeVersion());
    }

    Meter meter() {
        var builder = openTelemetry().getMeterProvider().meterBuilder(scopeName());
        if (options.release() != null) {
            builder.setInstrumentationVersion(options.release());
        }
        return builder.build();
    }

    Logger logger() {
        var builder = openTelemetry().getLogsBridge().loggerBuilder(scopeName());
        if (options.release() != null) {
            builder.setInstrumentationVersion(options.release());
        }
        return builder.build();
    }

    private String scopeName() {
        return options.serviceName() == null ? "anectico" : options.serviceName();
    }

    private String scopeVersion() {
        return options.release() == null ? Version.VERSION : options.release();
    }

    Boolean flush(Duration timeout) {
        if (mode != Mode.MANAGED) {
            return null;
        }
        CompletableResultCode result = CompletableResultCode.ofAll(List.of(
            sdk.getSdkTracerProvider().forceFlush(),
            sdk.getSdkMeterProvider().forceFlush(),
            sdk.getSdkLoggerProvider().forceFlush()));
        result.join(timeout.toMillis(), TimeUnit.MILLISECONDS);
        if (!result.isSuccess()) {
            log.warn("anectico: telemetry flush did not complete within the timeout or the exporter failed");
        }
        return result.isSuccess();
    }

    Boolean shutdown() {
        if (mode != Mode.MANAGED) {
            return null;
        }
        Boolean flushed = flush(options.timeout());
        CompletableResultCode closed = sdk.shutdown();
        closed.join(options.timeout().toMillis(), TimeUnit.MILLISECONDS);
        if (!closed.isSuccess()) {
            log.warn("anectico: telemetry shutdown failed");
        }
        return Boolean.TRUE.equals(flushed) && closed.isSuccess();
    }

    static final class OtlpExporters implements Exporters {
        private static Map<String, String> headers(AnecticoOptions options) {
            Map<String, String> headers = new java.util.LinkedHashMap<>(Version.HEADERS);
            headers.put("x-anectico-api-key", options.apiKey());
            return headers;
        }

        @Override
        public SpanExporter spans(AnecticoOptions options) {
            var builder = OtlpHttpSpanExporter.builder()
                .setEndpoint(options.otlpEndpoint("traces"))
                .setTimeout(options.timeout());
            headers(options).forEach(builder::addHeader);
            return builder.build();
        }

        @Override
        public MetricReader metrics(AnecticoOptions options) {
            var builder = OtlpHttpMetricExporter.builder()
                .setEndpoint(options.otlpEndpoint("metrics"))
                .setTimeout(options.timeout());
            headers(options).forEach(builder::addHeader);
            return PeriodicMetricReader.builder(builder.build()).setInterval(Duration.ofSeconds(60)).build();
        }

        @Override
        public LogRecordExporter logs(AnecticoOptions options) {
            var builder = OtlpHttpLogRecordExporter.builder()
                .setEndpoint(options.otlpEndpoint("logs"))
                .setTimeout(options.timeout());
            headers(options).forEach(builder::addHeader);
            return builder.build();
        }
    }

    static final class ErrorAwareSampler implements Sampler {
        private static final Set<String> ERROR_SPANS = Set.of("error.capture", "message.capture");
        private static final AttributeKey<String> LEVEL = AttributeKey.stringKey("error.level");
        private final Sampler traces;
        private final Sampler errors;

        ErrorAwareSampler(double tracesRate, double errorsRate) {
            this.traces = Sampler.traceIdRatioBased(tracesRate);
            this.errors = Sampler.traceIdRatioBased(errorsRate);
        }

        @Override
        public SamplingResult shouldSample(Context parentContext, String traceId, String name, SpanKind spanKind,
                                           Attributes attributes, List<LinkData> parentLinks) {
            if ("true".equals(Baggage.fromContext(parentContext).getEntryValue("anectico.diagnostic.required"))) {
                return Sampler.alwaysOff().shouldSample(parentContext, traceId, name, spanKind, attributes, parentLinks);
            }
            if (ERROR_SPANS.contains(name)) {
                Sampler chosen = "fatal".equals(attributes.get(LEVEL)) ? Sampler.alwaysOn() : errors;
                return chosen.shouldSample(parentContext, traceId, name, spanKind, attributes, parentLinks);
            }
            SpanContext parent = Span.fromContext(parentContext).getSpanContext();
            if (parent.isValid()) {
                Sampler follow = parent.isSampled() ? Sampler.alwaysOn() : Sampler.alwaysOff();
                return follow.shouldSample(parentContext, traceId, name, spanKind, attributes, parentLinks);
            }
            return traces.shouldSample(parentContext, traceId, name, spanKind, attributes, parentLinks);
        }

        @Override
        public String getDescription() {
            return "AnecticoErrorAwareSampler{traces=" + traces.getDescription() + ",errors="
                + errors.getDescription() + "}";
        }
    }

    static final class IdentitySpanProcessor implements SpanProcessor {
        private final Function<Context, String> identity;

        IdentitySpanProcessor(Function<Context, String> identity) {
            this.identity = identity;
        }

        @Override
        public void onStart(Context parentContext, ReadWriteSpan span) {
            ScopeState scope = ScopeState.from(parentContext);
            if (scope != null) {
                scope.activity().forEach(span::setAttribute);
            }
            String distinctId = identity.apply(parentContext);
            if (distinctId != null) {
                span.setAttribute(DISTINCT_ID, distinctId);
            }
        }

        @Override
        public boolean isStartRequired() {
            return true;
        }

        @Override
        public void onEnd(ReadableSpan span) {
        }

        @Override
        public boolean isEndRequired() {
            return false;
        }
    }

    static final class IdentityLogProcessor implements LogRecordProcessor {
        private final Function<Context, String> identity;

        IdentityLogProcessor(Function<Context, String> identity) {
            this.identity = identity;
        }

        @Override
        public void onEmit(Context context, ReadWriteLogRecord logRecord) {
            ScopeState scope = ScopeState.from(context);
            if (scope != null) {
                scope.activity().forEach((key, value) -> logRecord.setAttribute(AttributeKey.stringKey(key), value));
            }
            String distinctId = identity.apply(context);
            if (distinctId != null) {
                logRecord.setAttribute(AttributeKey.stringKey(DISTINCT_ID), distinctId);
            }
        }
    }
}
