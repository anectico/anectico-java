package com.anectico;

import org.jspecify.annotations.Nullable;

public final class IdentifyOptions {
    private final @Nullable String anonDistinctId;
    private final @Nullable String messageId;

    private IdentifyOptions(Builder builder) {
        this.anonDistinctId = builder.anonDistinctId;
        this.messageId = builder.messageId;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static IdentifyOptions none() {
        return builder().build();
    }

    public @Nullable String anonDistinctId() {
        return anonDistinctId;
    }

    public @Nullable String messageId() {
        return messageId;
    }

    public static final class Builder {
        private @Nullable String anonDistinctId;
        private @Nullable String messageId;

        private Builder() {
        }

        public Builder anonDistinctId(@Nullable String anonDistinctId) {
            this.anonDistinctId = anonDistinctId;
            return this;
        }

        public Builder messageId(@Nullable String messageId) {
            this.messageId = messageId;
            return this;
        }

        public IdentifyOptions build() {
            return new IdentifyOptions(this);
        }
    }
}
