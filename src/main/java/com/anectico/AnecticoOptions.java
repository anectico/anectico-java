package com.anectico;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class AnecticoOptions {
    private static final Pattern KEY_REGION = Pattern.compile("^an_([a-z]{2}[0-9]?)_");
    private static final Pattern PROJECT_ID = Pattern.compile(
        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final String apiKey;
    private final String captureApiKey;
    private final String flagsApiKey;
    private final String endpoint;
    private final String serviceName;
    private final String release;
    private final String environment;
    private final OpenTelemetryMode openTelemetryMode;
    private final double tracesSampleRate;
    private final double errorsSampleRate;
    private final boolean enableTraces;
    private final boolean enableMetrics;
    private final boolean enableLogs;
    private final List<String> logRedactionFields;
    private final LogLevel logLevel;
    private final boolean attachStackTrace;
    private final int maxStackTraceFrames;
    private final List<String> inAppPackages;
    private final boolean trustIncomingIdentity;
    private final Map<String, String> resourceAttributes;
    private final Duration flushInterval;
    private final Duration timeout;
    private final FlagsEvaluation flagsEvaluation;
    private final String flagsProjectId;
    private final @Nullable Consumer<EventOutcome> onEventOutcome;
    private final @Nullable Consumer<DeliveryError> onDeliveryError;
    final Seams seams;

    private AnecticoOptions(Builder builder, Resolved resolved) {
        this.apiKey = resolved.apiKey;
        this.captureApiKey = resolved.captureApiKey;
        this.flagsApiKey = resolved.flagsApiKey;
        this.endpoint = resolved.endpoint;
        this.serviceName = resolved.serviceName;
        this.release = resolved.release;
        this.environment = resolved.environment;
        this.openTelemetryMode = resolved.openTelemetryMode;
        this.tracesSampleRate = builder.tracesSampleRate;
        this.errorsSampleRate = builder.errorsSampleRate;
        this.enableTraces = builder.enableTraces;
        this.enableMetrics = builder.enableMetrics;
        this.enableLogs = builder.enableLogs;
        this.logRedactionFields = List.copyOf(resolved.logRedactionFields);
        this.logLevel = resolved.logLevel;
        this.attachStackTrace = builder.attachStackTrace;
        this.maxStackTraceFrames = builder.maxStackTraceFrames;
        this.inAppPackages = List.copyOf(builder.inAppPackages);
        this.trustIncomingIdentity = builder.trustIncomingIdentity;
        this.resourceAttributes = Collections.unmodifiableMap(new LinkedHashMap<>(resolved.resourceAttributes));
        this.flushInterval = builder.flushInterval;
        this.timeout = builder.timeout;
        this.flagsEvaluation = builder.flagsEvaluation;
        this.flagsProjectId = builder.flagsProjectId.strip();
        this.onEventOutcome = builder.onEventOutcome;
        this.onDeliveryError = builder.onDeliveryError;
        this.seams = builder.seams;
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean hasApiKey() {
        return !apiKey.isEmpty();
    }

    public boolean hasCaptureApiKey() {
        return !captureApiKey.isEmpty();
    }

    public boolean hasFlagsApiKey() {
        return !flagsApiKey.isEmpty();
    }

    String apiKey() {
        return apiKey;
    }

    String captureApiKey() {
        return captureApiKey;
    }

    String flagsApiKey() {
        return flagsApiKey;
    }

    public String endpoint() {
        return endpoint;
    }

    public @Nullable String serviceName() {
        return unsetAsNull(serviceName);
    }

    public @Nullable String release() {
        return unsetAsNull(release);
    }

    public @Nullable String environment() {
        return unsetAsNull(environment);
    }

    public OpenTelemetryMode openTelemetryMode() {
        return openTelemetryMode;
    }

    public double tracesSampleRate() {
        return tracesSampleRate;
    }

    public double errorsSampleRate() {
        return errorsSampleRate;
    }

    public boolean enableTraces() {
        return enableTraces;
    }

    public boolean enableMetrics() {
        return enableMetrics;
    }

    public boolean enableLogs() {
        return enableLogs;
    }

    public List<String> logRedactionFields() {
        return logRedactionFields;
    }

    public LogLevel logLevel() {
        return logLevel;
    }

    public boolean attachStackTrace() {
        return attachStackTrace;
    }

    public int maxStackTraceFrames() {
        return maxStackTraceFrames;
    }

    public List<String> inAppPackages() {
        return inAppPackages;
    }

    public boolean trustIncomingIdentity() {
        return trustIncomingIdentity;
    }

    public Map<String, String> resourceAttributes() {
        return resourceAttributes;
    }

    public Duration flushInterval() {
        return flushInterval;
    }

    public Duration timeout() {
        return timeout;
    }

    public FlagsEvaluation flagsEvaluation() {
        return flagsEvaluation;
    }

    public @Nullable String flagsProjectId() {
        return unsetAsNull(flagsProjectId);
    }

    private static @Nullable String unsetAsNull(@Nullable String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    @Nullable Consumer<EventOutcome> onEventOutcome() {
        return onEventOutcome;
    }

    @Nullable Consumer<DeliveryError> onDeliveryError() {
        return onDeliveryError;
    }

    boolean telemetryEnabled() {
        return !apiKey.isEmpty() && openTelemetryMode == OpenTelemetryMode.MANAGED;
    }

    String otlpEndpoint(String signal) {
        return stripSlash(endpoint) + "/v1/" + signal;
    }

    static String stripSlash(String value) {
        String result = value;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    @Override
    public String toString() {
        return "AnecticoOptions{endpoint=" + endpoint + ", serviceName=" + serviceName + ", release=" + release
            + ", environment=" + environment + ", openTelemetryMode=" + openTelemetryMode.wireName() + "}";
    }

    static @Nullable String endpointForKey(@Nullable String key) {
        Matcher matcher = KEY_REGION.matcher(key == null ? "" : key);
        if (!matcher.find()) {
            return null;
        }
        String region = matcher.group(1);
        if (region.equals("eu")) {
            return "https://ingest.anectico.com";
        }
        return "https://ingest." + region + ".anectico.com";
    }

    static void validateApiKey(String key, String label) {
        if (key.isEmpty()) {
            throw new ConfigurationException(label + " is empty");
        }
        if (!key.startsWith("an_") || key.length() <= 3 || key.chars().anyMatch(Character::isWhitespace)) {
            throw new ConfigurationException(label + " must start with an_ and contain no whitespace");
        }
    }

    static void validateEndpoint(String endpoint) {
        if (endpoint.isEmpty()) {
            throw new ConfigurationException("endpoint is required");
        }
        if (!endpoint.strip().equals(endpoint) || endpoint.contains("\\")
            || endpoint.chars().anyMatch(Character::isWhitespace)) {
            throw new ConfigurationException("endpoint contains invalid whitespace");
        }
        URI uri;
        try {
            uri = new URI(endpoint);
        } catch (URISyntaxException exception) {
            throw new ConfigurationException("endpoint is malformed");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null
            || uri.getRawUserInfo() != null || endpoint.contains("?") || endpoint.contains("#")
            || uri.getPort() == 0) {
            throw new ConfigurationException(
                "endpoint must be an absolute http(s) URL without credentials, query, or fragment");
        }
    }

    static final class Seams {
        @Nullable HttpTransport captureTransport;
        java.util.function.LongSupplier nanoTime = System::nanoTime;
        Telemetry.@Nullable Exporters exporters;
        @Nullable HttpTransport flagsTransport;
    }

    private static final class Resolved {
        String apiKey;
        String captureApiKey;
        String flagsApiKey;
        String endpoint;
        String serviceName;
        String release;
        String environment;
        OpenTelemetryMode openTelemetryMode;
        LogLevel logLevel;
        List<String> logRedactionFields;
        Map<String, String> resourceAttributes;
    }

    public static final class Builder {
        private @Nullable String apiKey;
        private @Nullable String captureApiKey;
        private @Nullable String flagsApiKey;
        private @Nullable String endpoint;
        private @Nullable String serviceName;
        private @Nullable String release;
        private @Nullable String environment;
        private @Nullable OpenTelemetryMode openTelemetryMode;
        private double tracesSampleRate = 0.1;
        private double errorsSampleRate = 1.0;
        private boolean enableTraces = true;
        private boolean enableMetrics = true;
        private boolean enableLogs = true;
        private @Nullable List<String> logRedactionFields;
        private @Nullable LogLevel logLevel;
        private boolean attachStackTrace = true;
        private int maxStackTraceFrames = 50;
        private final List<String> inAppPackages = new ArrayList<>();
        private boolean trustIncomingIdentity;
        private @Nullable Map<String, String> resourceAttributes;
        private Duration flushInterval = Duration.ofSeconds(5);
        private Duration timeout = Duration.ofSeconds(10);
        private FlagsEvaluation flagsEvaluation = FlagsEvaluation.REMOTE;
        private String flagsProjectId = "";
        private @Nullable Consumer<EventOutcome> onEventOutcome;
        private @Nullable Consumer<DeliveryError> onDeliveryError;
        private UnaryOperator<String> env = System::getenv;
        private final Seams seams = new Seams();

        private Builder() {
        }

        public Builder apiKey(@Nullable String apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public Builder captureApiKey(@Nullable String captureApiKey) {
            this.captureApiKey = captureApiKey;
            return this;
        }

        public Builder flagsApiKey(@Nullable String flagsApiKey) {
            this.flagsApiKey = flagsApiKey;
            return this;
        }

        public Builder endpoint(@Nullable String endpoint) {
            this.endpoint = endpoint;
            return this;
        }

        public Builder serviceName(@Nullable String serviceName) {
            this.serviceName = serviceName;
            return this;
        }

        public Builder release(@Nullable String release) {
            this.release = release;
            return this;
        }

        public Builder environment(@Nullable String environment) {
            this.environment = environment;
            return this;
        }

        public Builder openTelemetryMode(@Nullable OpenTelemetryMode openTelemetryMode) {
            this.openTelemetryMode = openTelemetryMode;
            return this;
        }

        public Builder tracesSampleRate(double tracesSampleRate) {
            this.tracesSampleRate = tracesSampleRate;
            return this;
        }

        public Builder errorsSampleRate(double errorsSampleRate) {
            this.errorsSampleRate = errorsSampleRate;
            return this;
        }

        public Builder enableTraces(boolean enableTraces) {
            this.enableTraces = enableTraces;
            return this;
        }

        public Builder enableMetrics(boolean enableMetrics) {
            this.enableMetrics = enableMetrics;
            return this;
        }

        public Builder enableLogs(boolean enableLogs) {
            this.enableLogs = enableLogs;
            return this;
        }

        public Builder logRedactionFields(List<String> logRedactionFields) {
            this.logRedactionFields = List.copyOf(logRedactionFields);
            return this;
        }

        public Builder logLevel(@Nullable LogLevel logLevel) {
            this.logLevel = logLevel;
            return this;
        }

        public Builder attachStackTrace(boolean attachStackTrace) {
            this.attachStackTrace = attachStackTrace;
            return this;
        }

        public Builder maxStackTraceFrames(int maxStackTraceFrames) {
            this.maxStackTraceFrames = maxStackTraceFrames;
            return this;
        }

        public Builder inAppPackages(List<String> inAppPackages) {
            this.inAppPackages.clear();
            this.inAppPackages.addAll(inAppPackages);
            return this;
        }

        public Builder trustIncomingIdentity(boolean trustIncomingIdentity) {
            this.trustIncomingIdentity = trustIncomingIdentity;
            return this;
        }

        public Builder resourceAttributes(Map<String, String> resourceAttributes) {
            this.resourceAttributes = new LinkedHashMap<>(resourceAttributes);
            return this;
        }

        public Builder flushInterval(Duration flushInterval) {
            this.flushInterval = flushInterval;
            return this;
        }

        public Builder timeout(Duration timeout) {
            this.timeout = timeout;
            return this;
        }

        public Builder flagsEvaluation(FlagsEvaluation flagsEvaluation) {
            this.flagsEvaluation = flagsEvaluation;
            return this;
        }

        public Builder flagsProjectId(@Nullable String flagsProjectId) {
            this.flagsProjectId = flagsProjectId == null ? "" : flagsProjectId;
            return this;
        }

        public Builder onEventOutcome(@Nullable Consumer<EventOutcome> onEventOutcome) {
            this.onEventOutcome = onEventOutcome;
            return this;
        }

        public Builder onDeliveryError(@Nullable Consumer<DeliveryError> onDeliveryError) {
            this.onDeliveryError = onDeliveryError;
            return this;
        }

        Builder env(UnaryOperator<String> env) {
            this.env = env;
            return this;
        }

        Builder captureTransport(HttpTransport transport) {
            this.seams.captureTransport = transport;
            return this;
        }

        Builder nanoTime(java.util.function.LongSupplier nanoTime) {
            this.seams.nanoTime = nanoTime;
            return this;
        }

        Builder exporters(Telemetry.Exporters exporters) {
            this.seams.exporters = exporters;
            return this;
        }

        Builder flagsTransport(HttpTransport transport) {
            this.seams.flagsTransport = transport;
            return this;
        }

        public AnecticoOptions build() {
            Resolved resolved = new Resolved();
            resolved.apiKey = pick(apiKey, "ANECTICO_INGEST_KEY");
            resolved.captureApiKey = pick(captureApiKey, "ANECTICO_CAPTURE_API_KEY");
            resolved.flagsApiKey = pick(flagsApiKey, "ANECTICO_FLAGS_API_KEY");
            resolved.serviceName = pick(serviceName, "OTEL_SERVICE_NAME");
            resolved.release = pick(release, "ANECTICO_RELEASE");
            resolved.environment = pick(environment, "ANECTICO_ENVIRONMENT");
            String explicitEndpoint = endpoint != null ? endpoint : envValue("ANECTICO_INGEST_URL");
            String key = !resolved.apiKey.isEmpty() ? resolved.apiKey
                : !resolved.captureApiKey.isEmpty() ? resolved.captureApiKey : resolved.flagsApiKey;
            if (explicitEndpoint == null || explicitEndpoint.isEmpty()) {
                String derived = endpointForKey(key);
                resolved.endpoint = derived == null ? "" : derived;
            } else {
                resolved.endpoint = explicitEndpoint;
            }
            String mode = envValue("ANECTICO_OTEL_MODE");
            resolved.openTelemetryMode = openTelemetryMode != null ? openTelemetryMode
                : mode == null || mode.isEmpty() ? OpenTelemetryMode.MANAGED : OpenTelemetryMode.parse(mode);
            String level = envValue("ANECTICO_LOG_LEVEL");
            resolved.logLevel = logLevel != null ? logLevel
                : level == null || level.isEmpty() ? LogLevel.WARN : LogLevel.parse(level);
            if (logRedactionFields != null) {
                resolved.logRedactionFields = logRedactionFields;
            } else {
                List<String> fields = new ArrayList<>();
                String raw = envValue("ANECTICO_LOG_REDACTION_FIELDS");
                if (raw != null) {
                    for (String item : raw.split(",")) {
                        if (!item.strip().isEmpty()) {
                            fields.add(item.strip());
                        }
                    }
                }
                resolved.logRedactionFields = fields;
            }
            resolved.resourceAttributes = resourceAttributes != null ? resourceAttributes
                : pairs(envValue("OTEL_RESOURCE_ATTRIBUTES"));
            AnecticoOptions options = new AnecticoOptions(this, resolved);
            validate(options);
            return options;
        }

        private String envValue(String name) {
            String value = env.apply(name);
            return value == null ? null : value.strip();
        }

        private String pick(String explicit, String variable) {
            if (explicit != null) {
                return explicit.strip();
            }
            String value = envValue(variable);
            return value == null ? "" : value;
        }

        private static Map<String, String> pairs(String raw) {
            Map<String, String> result = new LinkedHashMap<>();
            if (raw == null) {
                return result;
            }
            for (String pair : raw.split(",")) {
                String[] parts = pair.strip().split("=", 2);
                if (parts.length == 2 && !parts[0].strip().isEmpty()) {
                    result.put(parts[0].strip(), parts[1].strip());
                }
            }
            return result;
        }

        private static void validate(AnecticoOptions options) {
            if (options.apiKey.isEmpty() && options.captureApiKey.isEmpty() && options.flagsApiKey.isEmpty()) {
                throw new ConfigurationException("set apiKey, captureApiKey or flagsApiKey "
                    + "(or ANECTICO_INGEST_KEY, ANECTICO_CAPTURE_API_KEY, ANECTICO_FLAGS_API_KEY)");
            }
            if (!options.apiKey.isEmpty()) {
                validateApiKey(options.apiKey, "apiKey");
            }
            if (!options.captureApiKey.isEmpty()) {
                validateApiKey(options.captureApiKey, "captureApiKey");
            }
            if (!options.flagsApiKey.isEmpty()) {
                validateApiKey(options.flagsApiKey, "flagsApiKey");
            }
            if (!options.captureApiKey.isEmpty() && options.captureApiKey.equals(options.apiKey)) {
                throw new ConfigurationException("captureApiKey must differ from apiKey");
            }
            if (options.endpoint.isEmpty()) {
                throw new ConfigurationException("endpoint is required when the API key has no region prefix");
            }
            validateEndpoint(options.endpoint);
            if (!options.apiKey.isEmpty() && options.openTelemetryMode == OpenTelemetryMode.MANAGED
                && options.serviceName.isEmpty()) {
                throw new ConfigurationException("serviceName is required for telemetry (or set OTEL_SERVICE_NAME)");
            }
            rate(options.tracesSampleRate, "tracesSampleRate");
            rate(options.errorsSampleRate, "errorsSampleRate");
            positive(options.flushInterval, "flushInterval");
            positive(options.timeout, "timeout");
            if (options.maxStackTraceFrames < 0) {
                throw new ConfigurationException("maxStackTraceFrames must not be negative");
            }
            for (String name : options.inAppPackages) {
                if (name == null || name.isBlank()) {
                    throw new ConfigurationException("inAppPackages entries must be non-empty package names");
                }
            }
            if (options.flagsEvaluation == null) {
                throw new ConfigurationException("flagsEvaluation must be REMOTE or LOCAL");
            }
            if (options.flagsEvaluation == FlagsEvaluation.LOCAL
                && (!PROJECT_ID.matcher(options.flagsProjectId).matches()
                || options.flagsProjectId.equals("00000000-0000-0000-0000-000000000000"))) {
                throw new ConfigurationException("flagsProjectId must be a canonical project UUID for local evaluation");
            }
        }

        private static void rate(double value, String label) {
            if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
                throw new ConfigurationException(label + " must be between 0 and 1");
            }
        }

        private static void positive(Duration value, String label) {
            if (value == null || value.isZero() || value.isNegative()) {
                throw new ConfigurationException(label + " must be a positive duration");
            }
        }
    }
}
