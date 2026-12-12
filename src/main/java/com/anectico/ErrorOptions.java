package com.anectico;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class ErrorOptions {
    private final Severity level;
    private final @Nullable User user;
    private final Map<String, String> tags;
    private final Map<String, Object> extra;
    private final List<String> fingerprint;
    private final @Nullable String release;
    private final @Nullable String environment;

    private ErrorOptions(Builder builder) {
        this.level = builder.level;
        this.user = builder.user;
        this.tags = Collections.unmodifiableMap(new LinkedHashMap<>(builder.tags));
        this.extra = Collections.unmodifiableMap(new LinkedHashMap<>(builder.extra));
        this.fingerprint = List.copyOf(builder.fingerprint);
        this.release = builder.release;
        this.environment = builder.environment;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static ErrorOptions defaults() {
        return builder().build();
    }

    public static ErrorOptions level(Severity level) {
        return builder().level(level).build();
    }

    public Severity level() {
        return level;
    }

    public @Nullable User user() {
        return user;
    }

    public Map<String, String> tags() {
        return tags;
    }

    public Map<String, Object> extra() {
        return extra;
    }

    public List<String> fingerprint() {
        return fingerprint;
    }

    public @Nullable String release() {
        return release;
    }

    public @Nullable String environment() {
        return environment;
    }

    public static final class Builder {
        private Severity level = Severity.ERROR;
        private @Nullable User user;
        private final Map<String, String> tags = new LinkedHashMap<>();
        private final Map<String, Object> extra = new LinkedHashMap<>();
        private final List<String> fingerprint = new ArrayList<>();
        private @Nullable String release;
        private @Nullable String environment;

        private Builder() {
        }

        public Builder level(Severity level) {
            if (level == null) {
                throw new IllegalArgumentException("level is required");
            }
            this.level = level;
            return this;
        }

        public Builder user(@Nullable User user) {
            this.user = user;
            return this;
        }

        public Builder tag(String key, String value) {
            this.tags.put(key, value);
            return this;
        }

        public Builder tags(Map<String, String> tags) {
            this.tags.putAll(tags);
            return this;
        }

        public Builder extra(String key, Object value) {
            this.extra.put(key, value);
            return this;
        }

        public Builder extra(Map<String, ?> extra) {
            this.extra.putAll(extra);
            return this;
        }

        public Builder fingerprint(List<String> fingerprint) {
            this.fingerprint.clear();
            this.fingerprint.addAll(fingerprint);
            return this;
        }

        public Builder fingerprint(String... fingerprint) {
            return fingerprint(List.of(fingerprint));
        }

        public Builder release(@Nullable String release) {
            this.release = release;
            return this;
        }

        public Builder environment(@Nullable String environment) {
            this.environment = environment;
            return this;
        }

        public ErrorOptions build() {
            return new ErrorOptions(this);
        }
    }
}
