package com.anectico;

import io.opentelemetry.api.baggage.Baggage;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class AnecticoClient implements AutoCloseable {
    private static final BigDecimal REVENUE_LIMIT = new BigDecimal("99999999999.9999");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    static {
        com.anectico.internal.Bridge.register(new com.anectico.internal.Bridge.Access() {
            @Override
            public io.opentelemetry.api.trace.Tracer tracer(AnecticoClient client) {
                return client.tracer();
            }

            @Override
            public io.opentelemetry.api.metrics.Meter meter(AnecticoClient client) {
                return client.telemetry.meter();
            }

            @Override
            public io.opentelemetry.api.OpenTelemetry openTelemetry(AnecticoClient client) {
                return client.telemetry.openTelemetry();
            }

            @Override
            public void recordContextAssembly(AgentRun run, com.anectico.experimental.ContextAssembly value) {
                run.recordContextAssembly(value);
            }

            @Override
            public void recordContextCompaction(AgentRun run, com.anectico.experimental.ContextCompaction value) {
                run.recordContextCompaction(value);
            }

            @Override
            public void recordContextCache(AgentRun run, ContextCache value) {
                run.recordContextCache(value);
            }
        });
    }

    private final AnecticoOptions options;
    private final @Nullable ProductQueue queue;
    private final Telemetry telemetry;
    private final LogSanitizer sanitizer;
    private final Breadcrumbs breadcrumbs = new Breadcrumbs();
    private final Object lock = new Object();
    private @Nullable FeatureFlags flags;
    private volatile boolean running = true;
    private final CompletableFuture<FlushResult> finalResult = new CompletableFuture<>();
    private final Diagnostics log;

    public AnecticoClient(AnecticoOptions options) {
        this.options = Objects.requireNonNull(options, "options");
        this.log = new Diagnostics(options.logLevel());
        this.sanitizer = new LogSanitizer(options.logRedactionFields());
        if (options.hasCaptureApiKey()) {
            HttpTransport transport = options.seams.captureTransport != null ? options.seams.captureTransport
                : HttpTransport.jdk(options.timeout());
            this.queue = new ProductQueue(options.endpoint(), options.captureApiKey(), options.flushInterval(),
                options.timeout(), transport, options.onDeliveryError(), options.onEventOutcome(), options.seams.nanoTime,
                log);
        } else {
            this.queue = null;
        }
        if (options.telemetryEnabled()) {
            this.telemetry = Telemetry.managed(options, this::telemetryDistinctId, log);
        } else if (options.openTelemetryMode() == OpenTelemetryMode.EXISTING) {
            this.telemetry = Telemetry.existing(options, log);
        } else {
            this.telemetry = Telemetry.off(options, log);
        }
    }

    public AnecticoOptions options() {
        return options;
    }

    public FeatureFlags flags() {
        synchronized (lock) {
            if (flags == null) {
                if (!options.hasFlagsApiKey()) {
                    throw new ConfigurationException("flagsApiKey is required for flags (or set ANECTICO_FLAGS_API_KEY)");
                }
                HttpTransport transport = options.seams.flagsTransport != null ? options.seams.flagsTransport
                    : HttpTransport.jdk(options.timeout());
                flags = new FeatureFlags(options.endpoint(), options.flagsApiKey(), options.timeout(), transport,
                    queue == null ? null : this::expose, options.flagsEvaluation(),
                    options.flagsProjectId() == null ? "" : options.flagsProjectId(),
                    options.seams.nanoTime);
            }
            return flags;
        }
    }

    private boolean expose(String distinctId, Map<String, Object> properties) {
        return capture("$feature_flag_called", properties, CaptureOptions.distinctId(distinctId)) != null;
    }

    private ProductQueue productQueue() {
        if (!running) {
            throw new ClientClosedException("the client is shut down");
        }
        if (queue == null) {
            throw new ConfigurationException(
                "captureApiKey is required for capture, identify and group (or set ANECTICO_CAPTURE_API_KEY)");
        }
        return queue;
    }

    private @Nullable String telemetryDistinctId(@Nullable Context context) {
        ScopeState scope = ScopeState.from(context);
        if (scope != null && scope.distinctId() != null) {
            return scope.distinctId();
        }
        if (options.trustIncomingIdentity() && context != null) {
            String value = Baggage.fromContext(context).getEntryValue(Telemetry.DISTINCT_ID);
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private String resolveDistinctId(@Nullable String explicit) {
        if (explicit != null) {
            return Ids.identity(explicit, "distinctId");
        }
        String resolved = telemetryDistinctId(Context.current());
        if (resolved == null) {
            throw new IllegalStateException(
                "distinctId is required: pass it in the options or call inside Scope.open(distinctId)");
        }
        return Ids.identity(resolved, "distinctId");
    }

    public @Nullable String capture(String event) {
        return capture(event, null, CaptureOptions.none());
    }

    public @Nullable String capture(String event, @Nullable Map<String, ?> properties) {
        return capture(event, properties, CaptureOptions.none());
    }

    public @Nullable String capture(String event, @Nullable Map<String, ?> properties,
                                    @Nullable CaptureOptions captureOptions) {
        ProductQueue product = productQueue();
        if (event == null || event.isEmpty()) {
            throw new IllegalArgumentException("event is required");
        }
        CaptureOptions effective = captureOptions == null ? CaptureOptions.none() : captureOptions;
        String distinctId = resolveDistinctId(effective.distinctId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", event);
        payload.put("distinct_id", distinctId);
        payload.put("timestamp", timestamp(effective.timestamp()));
        Map<String, Object> merged = new LinkedHashMap<>();
        if (options.release() != null) {
            merged.put("$release", options.release());
        }
        if (options.environment() != null) {
            merged.put("$environment", options.environment());
        }
        merged.putAll(Scope.activityAttributes());
        Map<String, String> groups = new LinkedHashMap<>();
        ScopeState scope = ScopeState.current();
        if (scope != null) {
            groups.putAll(scope.groupsFor(distinctId));
        }
        effective.groups().forEach((type, key) -> {
            if (type != null && !type.isEmpty() && key != null && !key.isEmpty()) {
                groups.put(type, key);
            }
        });
        if (!groups.isEmpty()) {
            merged.put("$groups", groups);
        }
        if (properties != null) {
            merged.putAll(properties);
        }
        if (!merged.isEmpty()) {
            payload.put("properties", merged);
        }
        if (effective.sessionId() != null && !effective.sessionId().isEmpty()) {
            payload.put("session_id", Ids.identity(effective.sessionId(), "sessionId"));
        }
        return enqueue(product, payload, effective.messageId(), null);
    }

    private @Nullable String enqueue(ProductQueue product, Map<String, Object> payload, @Nullable String messageId,
                                     @Nullable Runnable admitted) {
        String id = Ids.messageId(messageId);
        if (product.disabled()) {
            return null;
        }
        payload.put("message_id", id);
        String json = Json.write(payload);
        product.enqueue(new ProductQueue.Event((String) payload.get("event"), id, json));
        if (admitted != null) {
            admitted.run();
        }
        return id;
    }

    private static String timestamp(@Nullable OffsetDateTime value) {
        OffsetDateTime when = value != null ? value : OffsetDateTime.now(ZoneOffset.UTC);
        return when.format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public @Nullable String captureVerification(String event, @Nullable Map<String, ?> properties) {
        return captureVerification(event, properties, CaptureOptions.none());
    }

    public @Nullable String captureVerification(String event, @Nullable Map<String, ?> properties,
                                                @Nullable CaptureOptions captureOptions) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (properties != null) {
            merged.putAll(properties);
        }
        merged.put("$verification", true);
        return capture(event, merged, captureOptions);
    }

    public @Nullable String captureRevenue(String event, BigDecimal amount, String currency,
                                           @Nullable Map<String, ?> properties) {
        return captureRevenue(event, amount, currency, properties, CaptureOptions.none());
    }

    public @Nullable String captureRevenue(String event, BigDecimal amount, String currency,
                                           @Nullable Map<String, ?> properties,
                                           @Nullable CaptureOptions captureOptions) {
        if (amount == null || amount.abs().compareTo(REVENUE_LIMIT) > 0 || amount.stripTrailingZeros().scale() > 4) {
            throw new IllegalArgumentException(
                "revenue amount must be finite, at most four decimal places and within bounds");
        }
        if (currency == null || !CURRENCY.matcher(currency).matches()) {
            throw new IllegalArgumentException("revenue currency must be three uppercase letters");
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        if (properties != null) {
            merged.putAll(properties);
        }
        merged.put("$revenue", amount.doubleValue());
        merged.put("$currency", currency);
        return capture(event, merged, captureOptions);
    }

    public @Nullable String identify(String distinctId) {
        return identify(distinctId, null, IdentifyOptions.none());
    }

    public @Nullable String identify(String distinctId, @Nullable Map<String, ?> properties) {
        return identify(distinctId, properties, IdentifyOptions.none());
    }

    public @Nullable String identify(String distinctId, @Nullable Map<String, ?> properties,
                                     @Nullable IdentifyOptions identifyOptions) {
        ProductQueue product = productQueue();
        Ids.identity(distinctId, "distinctId");
        IdentifyOptions effective = identifyOptions == null ? IdentifyOptions.none() : identifyOptions;
        ScopeState scope = ScopeState.current();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", "identify");
        payload.put("distinct_id", distinctId);
        payload.put("timestamp", timestamp(null));
        String anon = effective.anonDistinctId();
        if ((anon == null || anon.isEmpty()) && scope != null && scope.distinctId() != null
            && !scope.distinctId().equals(distinctId)) {
            anon = scope.distinctId();
        }
        if (anon != null && !anon.isEmpty()) {
            payload.put("anon_distinct_id", Ids.identity(anon, "anonDistinctId"));
        }
        if (properties != null && !properties.isEmpty()) {
            payload.put("set", new LinkedHashMap<>(properties));
        }
        return enqueue(product, payload, effective.messageId(), scope == null ? null : () -> scope.identify(distinctId));
    }

    public @Nullable String group(String groupType, String groupKey) {
        return group(groupType, groupKey, null, GroupOptions.none());
    }

    public @Nullable String group(String groupType, String groupKey, @Nullable Map<String, ?> properties) {
        return group(groupType, groupKey, properties, GroupOptions.none());
    }

    public @Nullable String group(String groupType, String groupKey, @Nullable Map<String, ?> properties,
                                  @Nullable GroupOptions groupOptions) {
        ProductQueue product = productQueue();
        Ids.text(groupType, "groupType");
        Ids.text(groupKey, "groupKey");
        GroupOptions effective = groupOptions == null ? GroupOptions.none() : groupOptions;
        String distinctId = resolveDistinctId(effective.distinctId());
        ScopeState scope = ScopeState.current();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", "$groupidentify");
        payload.put("distinct_id", distinctId);
        payload.put("group_type", groupType);
        payload.put("group_key", groupKey);
        payload.put("timestamp", timestamp(null));
        if (properties != null && !properties.isEmpty()) {
            payload.put("set", new LinkedHashMap<>(properties));
        }
        return enqueue(product, payload, effective.messageId(),
            scope == null ? null : () -> scope.group(groupType, groupKey, distinctId));
    }

    public void optOut() {
        if (queue != null) {
            queue.optOut();
        }
    }

    public void optIn() {
        if (queue != null) {
            queue.optIn();
        }
    }

    public FlushResult flush() {
        FlushResult product = queue != null ? queue.flush() : new FlushResult(0, 0, 0);
        Boolean telemetryFlushed = telemetry.flush(options.timeout());
        return new FlushResult(product.accepted(), product.dropped(), product.pending(), telemetryFlushed);
    }

    public FlushResult flush(Duration timeout) {
        Objects.requireNonNull(timeout, "timeout");
        long deadline = System.nanoTime() + timeout.toNanos();
        FlushResult product = queue != null ? queue.flush(timeout) : new FlushResult(0, 0, 0);
        Duration remaining = Duration.ofNanos(Math.max(deadline - System.nanoTime(), 1_000_000L));
        Boolean telemetryFlushed = telemetry.flush(remaining);
        return new FlushResult(product.accepted(), product.dropped(), product.pending(), telemetryFlushed);
    }

    public FlushResult shutdown() {
        boolean first;
        synchronized (lock) {
            first = running;
            running = false;
        }
        if (!first) {
            return finalResult.join();
        }
        FlushResult result = new FlushResult(0, 0, 0);
        try {
            FlushResult product = queue != null ? queue.shutdown() : result;
            if (product.pending() > 0) {
                log.warn("anectico: " + product.pending() + " events were still awaiting retry at shutdown");
            }
            Boolean telemetryFlushed = telemetry.shutdown();
            result = new FlushResult(product.accepted(), product.dropped(), product.pending(), telemetryFlushed);
        } finally {
            finalResult.complete(result);
            Anectico.forget(this);
        }
        return result;
    }

    @Override
    public void close() {
        shutdown();
    }

    public boolean isRunning() {
        return running;
    }

    public Stats stats() {
        return queue == null ? new Stats(0, 0, 0, 0) : queue.stats();
    }

    Tracer tracer() {
        return new TrackingTracer(telemetry.tracer());
    }

    private boolean tracesActive() {
        return running && options.enableTraces() && telemetry.tracesAvailable();
    }

    public void addBreadcrumb(String category, String message) {
        addBreadcrumb(category, message, Severity.INFO, null);
    }

    public void addBreadcrumb(String category, String message, @Nullable Severity level,
                              @Nullable Map<String, ?> data) {
        if (!running) {
            return;
        }
        currentBreadcrumbs().add(category, message, level == null ? Severity.INFO : level, data);
    }

    private Breadcrumbs currentBreadcrumbs() {
        ScopeState scope = ScopeState.current();
        return scope == null ? breadcrumbs : scope.breadcrumbs(this);
    }

    public @Nullable String captureError(Throwable error) {
        return captureError(error, ErrorOptions.defaults());
    }

    public @Nullable String captureError(Throwable error, @Nullable ErrorOptions errorOptions) {
        Objects.requireNonNull(error, "error");
        ErrorOptions effective = errorOptions == null ? ErrorOptions.defaults() : errorOptions;
        if (!errorsActive(effective.level())) {
            return null;
        }
        Span span = tracer().spanBuilder("error.capture")
            .setAttribute("error.level", effective.level().wireName())
            .startSpan();
        try (io.opentelemetry.context.Scope ignored = span.makeCurrent()) {
            if (!span.isRecording()) {
                return null;
            }
            String errorId = HexFormat.of().formatHex(randomBytes());
            String text = error.getMessage() == null ? "" : error.getMessage();
            span.setStatus(StatusCode.ERROR, text);
            AttributesBuilder event = Attributes.builder()
                .put("exception.type", error.getClass().getName())
                .put("exception.message", text);
            if (options.attachStackTrace()) {
                String stack = error.getStackTrace().length > 0
                    ? StackTraces.format(error, options.maxStackTraceFrames())
                    : StackTraces.current(2, options.maxStackTraceFrames());
                if (!stack.isEmpty()) {
                    event.put("exception.stacktrace", stack);
                }
            }
            String frames = StackTraces.framesJson(error, options.inAppPackages());
            if (!frames.isEmpty()) {
                span.setAttribute("exception.stacktrace_frames", frames);
            }
            span.addEvent("exception", event.build());
            span.setAttribute("error.id", errorId);
            decorate(span, effective, true);
            if (!effective.fingerprint().isEmpty()) {
                span.setAttribute("error.fingerprint", String.join(",", effective.fingerprint()));
            }
            String trail = currentBreadcrumbs().drain();
            if (!trail.isEmpty()) {
                span.setAttribute("anectico.breadcrumbs", trail);
            }
            return errorId;
        } finally {
            span.end();
        }
    }

    public @Nullable String captureMessage(@Nullable String message) {
        return captureMessage(message, ErrorOptions.defaults());
    }

    public @Nullable String captureMessage(@Nullable String message, @Nullable ErrorOptions errorOptions) {
        if (message == null || message.isEmpty()) {
            return null;
        }
        ErrorOptions effective = errorOptions == null ? ErrorOptions.defaults() : errorOptions;
        if (!errorsActive(effective.level())) {
            return null;
        }
        Span span = tracer().spanBuilder("message.capture")
            .setAttribute("error.level", effective.level().wireName())
            .startSpan();
        try (io.opentelemetry.context.Scope ignored = span.makeCurrent()) {
            if (!span.isRecording()) {
                return null;
            }
            String messageId = HexFormat.of().formatHex(randomBytes());
            if (effective.level() == Severity.ERROR || effective.level() == Severity.FATAL) {
                span.setStatus(StatusCode.ERROR, message);
            } else {
                span.setStatus(StatusCode.OK);
            }
            span.addEvent("message", Attributes.builder()
                .put("message.level", effective.level().wireName())
                .put("message.content", message)
                .build());
            span.setAttribute("message.id", messageId);
            decorate(span, effective, false);
            return messageId;
        } finally {
            span.end();
        }
    }

    private boolean errorsActive(Severity level) {
        if (!tracesActive()) {
            return false;
        }
        return !(telemetry.managed() && options.errorsSampleRate() == 0 && level != Severity.FATAL);
    }

    private static byte[] randomBytes() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private void decorate(Span span, ErrorOptions effective, boolean error) {
        span.setAttribute("error.level", effective.level().wireName());
        span.setAttribute("anectico.tag.error.level", effective.level().wireName());
        if (error) {
            String distinctId = telemetryDistinctId(Context.current());
            if (distinctId != null) {
                span.setAttribute(Telemetry.DISTINCT_ID, distinctId);
            }
            String release = effective.release() != null ? effective.release() : options.release();
            String environment = effective.environment() != null ? effective.environment() : options.environment();
            if (release != null && !release.isEmpty()) {
                span.setAttribute("error.release", release);
            }
            if (environment != null && !environment.isEmpty()) {
                span.setAttribute("error.environment", environment);
            }
        }
        User user = effective.user();
        if (user == null) {
            ScopeState scope = ScopeState.current();
            user = scope == null ? null : scope.user();
        }
        if (user != null) {
            user.attributes().forEach((key, value) -> setAttribute(span, key, value));
        }
        effective.tags().forEach((key, value) -> span.setAttribute(
            key.startsWith("anectico.tag.") || key.startsWith("tag.") ? key : "anectico.tag." + key,
            String.valueOf(value)));
        effective.extra().forEach((key, value) -> span.setAttribute("extra." + key, String.valueOf(value)));
    }

    private static void setAttribute(Span span, String key, Object value) {
        if (value instanceof Boolean) {
            span.setAttribute(key, (Boolean) value);
        } else if (value instanceof Long || value instanceof Integer) {
            span.setAttribute(key, ((Number) value).longValue());
        } else if (value instanceof Double) {
            span.setAttribute(key, (Double) value);
        } else {
            span.setAttribute(key, String.valueOf(value));
        }
    }

    public void log(@Nullable String message) {
        log(message, Severity.INFO, null);
    }

    public void log(@Nullable String message, @Nullable Severity level) {
        log(message, level, null);
    }

    public void log(@Nullable String message, @Nullable Severity level, @Nullable Map<String, ?> attributes) {
        if (!running || !options.enableLogs()) {
            return;
        }
        Severity effective = level == null ? Severity.INFO : level;
        Map<String, Object> values = new LinkedHashMap<>(sanitizer.attributes(attributes));
        if (!values.containsKey("code.file.path") && !values.containsKey("code.line.number")
            && !values.containsKey("code.function.name")) {
            StackWalker.getInstance().walk(frames -> frames
                .dropWhile(frame -> frame.getClassName().equals(AnecticoClient.class.getName()))
                .findFirst())
                .ifPresent(frame -> {
                    values.put("code.file.path", frame.getClassName().contains(".")
                        ? frame.getClassName().substring(0, frame.getClassName().lastIndexOf('.')).replace('.', '/')
                        + "/" + (frame.getFileName() == null ? "" : frame.getFileName())
                        : String.valueOf(frame.getFileName()));
                    values.put("code.line.number", (long) Math.max(frame.getLineNumber(), 0));
                    values.put("code.function.name", frame.getClassName() + "." + frame.getMethodName());
                });
        }
        LogRecordBuilder record = telemetry.logger().logRecordBuilder()
            .setTimestamp(Instant.now())
            .setSeverity(severity(effective))
            .setSeverityText(effective.wireName().toUpperCase(java.util.Locale.ROOT))
            .setBody(sanitizer.text(message == null ? "" : message))
            .setContext(Context.current());
        values.forEach((key, value) -> {
            if (value instanceof Boolean) {
                record.setAttribute(AttributeKey.booleanKey(key), (Boolean) value);
            } else if (value instanceof Long) {
                record.setAttribute(AttributeKey.longKey(key), (Long) value);
            } else if (value instanceof Double) {
                record.setAttribute(AttributeKey.doubleKey(key), (Double) value);
            } else {
                record.setAttribute(AttributeKey.stringKey(key), String.valueOf(value));
            }
        });
        record.emit();
    }

    private static io.opentelemetry.api.logs.Severity severity(Severity level) {
        switch (level) {
            case DEBUG:
                return io.opentelemetry.api.logs.Severity.DEBUG;
            case WARNING:
                return io.opentelemetry.api.logs.Severity.WARN;
            case ERROR:
                return io.opentelemetry.api.logs.Severity.ERROR;
            case FATAL:
                return io.opentelemetry.api.logs.Severity.FATAL;
            default:
                return io.opentelemetry.api.logs.Severity.INFO;
        }
    }

    public void recordGauge(String name, double value) {
        recordGauge(name, value, null);
    }

    public void recordGauge(String name, double value, @Nullable Map<String, ?> attributes) {
        if (!running || !options.enableMetrics()) {
            return;
        }
        AttributesBuilder builder = Attributes.builder();
        if (attributes != null) {
            attributes.forEach((key, item) -> {
                if (item instanceof Boolean) {
                    builder.put(key, (Boolean) item);
                } else if (item instanceof Long || item instanceof Integer) {
                    builder.put(key, ((Number) item).longValue());
                } else if (item instanceof Double || item instanceof Float) {
                    builder.put(key, ((Number) item).doubleValue());
                } else {
                    builder.put(key, String.valueOf(item));
                }
            });
        }
        telemetry.meter().gaugeBuilder(name).build().set(value, builder.build());
    }

    public void recordLlmCall(LlmCall call) {
        Objects.requireNonNull(call, "call");
        Attributes cache = call.contextCache() == null ? null : ContextAttributes.cache(call.contextCache());
        if (!tracesActive()) {
            return;
        }
        SpanBuilder builder = tracer().spanBuilder(call.operation() + " " + call.model())
            .setSpanKind(SpanKind.CLIENT)
            .setAttribute(GenAi.OPERATION_NAME, call.operation());
        if (call.startTime() != null) {
            builder.setStartTimestamp(call.startTime());
        }
        Span span = builder.startSpan();
        try {
            span.setAttribute(GenAi.REQUEST_MODEL, call.model());
            optional(span, GenAi.RESPONSE_MODEL, call.responseModel());
            optional(span, GenAi.RESPONSE_ID, call.responseId());
            optional(span, GenAi.SYSTEM, call.provider());
            optional(span, GenAi.INPUT_TOKENS, call.inputTokens());
            optional(span, GenAi.OUTPUT_TOKENS, call.outputTokens());
            optional(span, GenAi.REASONING_TOKENS, call.reasoningTokens());
            optional(span, GenAi.CACHE_READ_TOKENS, call.cacheReadTokens());
            optional(span, GenAi.CACHE_CREATION_TOKENS, call.cacheWriteTokens());
            if (call.costUsd() != null) {
                span.setAttribute(GenAi.COST_USD, call.costUsd());
            }
            if (call.streamAbandoned()) {
                span.setAttribute(GenAi.STREAM_ABANDONED, true);
            }
            optional(span, GenAi.FINISH_REASONS, call.finishReason());
            if (cache != null) {
                span.addEvent(ContextAttributes.CACHE_EVENT, cache);
            }
            if (!call.messages().isEmpty()) {
                span.addEvent(GenAi.CONTENT_PROMPT, Attributes.of(AttributeKey.stringKey(GenAi.PROMPT),
                    Json.write(call.messages())));
            }
            if (call.output() != null && !call.output().isEmpty()) {
                Map<String, Object> completion = new LinkedHashMap<>();
                completion.put("role", "assistant");
                completion.put("content", call.output());
                span.addEvent(GenAi.CONTENT_COMPLETION, Attributes.of(AttributeKey.stringKey(GenAi.COMPLETION),
                    Json.write(List.of(completion))));
            }
            span.setStatus(call.isError() ? StatusCode.ERROR : StatusCode.OK);
        } finally {
            if (call.endTime() != null) {
                span.end(call.endTime());
            } else {
                span.end();
            }
        }
    }

    private static void optional(Span span, String key, @Nullable String value) {
        if (value != null && !value.isEmpty()) {
            span.setAttribute(key, value);
        }
    }

    private static void optional(Span span, String key, @Nullable Long value) {
        if (value != null) {
            span.setAttribute(key, value);
        }
    }

    public void recordToolCall(ToolCall call) {
        Objects.requireNonNull(call, "call");
        if (!tracesActive()) {
            return;
        }
        Span span = tracer().spanBuilder("execute_tool " + call.name()).setSpanKind(SpanKind.INTERNAL).startSpan();
        try {
            span.setAttribute(GenAi.OPERATION_NAME, "execute_tool");
            span.setAttribute(GenAi.TOOL_NAME, call.name());
            optional(span, GenAi.TOOL_TYPE, call.toolType());
            optional(span, GenAi.TOOL_CALL_ID, call.callId());
            optional(span, GenAi.CONVERSATION_ID, call.conversationId());
            optional(span, GenAi.AGENT_NAME, call.agentName());
            if (call.arguments() != null && !call.arguments().isEmpty()) {
                GenAi.Bounded bounded = GenAi.bound(call.arguments());
                span.setAttribute(GenAi.TOOL_CALL_ARGUMENTS, bounded.value());
                span.setAttribute(GenAi.TOOL_CALL_ARGUMENTS_BYTES, bounded.size());
            }
            if (call.result() != null && !call.result().isEmpty()) {
                GenAi.Bounded bounded = GenAi.bound(call.result());
                span.setAttribute(GenAi.TOOL_CALL_RESULT, bounded.value());
                span.setAttribute(GenAi.TOOL_CALL_RESULT_BYTES, bounded.size());
            }
            span.setStatus(call.isError() ? StatusCode.ERROR : StatusCode.OK);
        } finally {
            span.end();
        }
    }

    public AgentRun startAgentRun(String agent) {
        return startAgentRun(agent, AgentRunOptions.none());
    }

    public AgentRun startAgentRun(String agent, @Nullable AgentRunOptions runOptions) {
        if (agent == null || agent.isBlank()) {
            throw new IllegalArgumentException("agent is required");
        }
        if (!tracesActive()) {
            return new AgentRun(null);
        }
        AgentRunOptions effective = runOptions == null ? AgentRunOptions.none() : runOptions;
        Span span = tracer().spanBuilder("invoke_agent " + agent).setSpanKind(SpanKind.INTERNAL).startSpan();
        span.setAttribute(GenAi.OPERATION_NAME, "invoke_agent");
        span.setAttribute(GenAi.AGENT_NAME, agent);
        optional(span, GenAi.AGENT_ID, effective.agentId());
        optional(span, GenAi.AGENT_VERSION, effective.agentVersion());
        optional(span, GenAi.CONVERSATION_ID, effective.conversationId());
        return new AgentRun(span);
    }

    public <T extends @Nullable Object, E extends Exception> T runAgent(String agent,
                                                                        @Nullable AgentRunOptions runOptions,
                                                                        AgentRunBody<T, E> body) throws E {
        Objects.requireNonNull(body, "body");
        AgentRun run = startAgentRun(agent, runOptions);
        T result;
        try {
            result = body.run(run);
        } catch (Exception | Error failure) {
            run.end(AgentRunTerminalStatus.FAILED, "exception");
            throw failure;
        }
        run.end();
        return result;
    }
}
