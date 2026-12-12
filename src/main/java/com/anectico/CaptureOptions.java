package com.anectico;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class CaptureOptions {
    private final @Nullable String distinctId;
    private final Map<String, String> groups;
    private final @Nullable String sessionId;
    private final @Nullable OffsetDateTime timestamp;
    private final @Nullable String messageId;

    private CaptureOptions(Builder builder) {
        this.distinctId = builder.distinctId;
        this.groups = Collections.unmodifiableMap(new LinkedHashMap<>(builder.groups));
        this.sessionId = builder.sessionId;
        this.timestamp = builder.timestamp;
        this.messageId = builder.messageId;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static CaptureOptions none() {
        return builder().build();
    }

    public static CaptureOptions distinctId(@Nullable String distinctId) {
        return builder().distinctId(distinctId).build();
    }

    public @Nullable String distinctId() {
        return distinctId;
    }

    public Map<String, String> groups() {
        return groups;
    }

    public @Nullable String sessionId() {
        return sessionId;
    }

    public @Nullable OffsetDateTime timestamp() {
        return timestamp;
    }

    public @Nullable String messageId() {
        return messageId;
    }

    public static final class Builder {
        private @Nullable String distinctId;
        private final Map<String, String> groups = new LinkedHashMap<>();
        private @Nullable String sessionId;
        private @Nullable OffsetDateTime timestamp;
        private @Nullable String messageId;

        private Builder() {
        }

        public Builder distinctId(@Nullable String distinctId) {
            this.distinctId = distinctId;
            return this;
        }

        public Builder group(String groupType, String groupKey) {
            this.groups.put(groupType, groupKey);
            return this;
        }

        public Builder groups(Map<String, String> groups) {
            this.groups.putAll(groups);
            return this;
        }

        public Builder sessionId(@Nullable String sessionId) {
            this.sessionId = sessionId;
            return this;
        }

        public Builder timestamp(@Nullable OffsetDateTime timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public Builder timestamp(@Nullable Instant timestamp) {
            this.timestamp = timestamp == null ? null : timestamp.atOffset(java.time.ZoneOffset.UTC);
            return this;
        }

        public Builder messageId(@Nullable String messageId) {
            this.messageId = messageId;
            return this;
        }

        public CaptureOptions build() {
            return new CaptureOptions(this);
        }
    }
}
