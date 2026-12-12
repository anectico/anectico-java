package com.anectico;

import org.jspecify.annotations.Nullable;

public final class GroupOptions {
    private final @Nullable String distinctId;
    private final @Nullable String messageId;

    private GroupOptions(Builder builder) {
        this.distinctId = builder.distinctId;
        this.messageId = builder.messageId;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static GroupOptions none() {
        return builder().build();
    }

    public @Nullable String distinctId() {
        return distinctId;
    }

    public @Nullable String messageId() {
        return messageId;
    }

    public static final class Builder {
        private @Nullable String distinctId;
        private @Nullable String messageId;

        private Builder() {
        }

        public Builder distinctId(@Nullable String distinctId) {
            this.distinctId = distinctId;
            return this;
        }

        public Builder messageId(@Nullable String messageId) {
            this.messageId = messageId;
            return this;
        }

        public GroupOptions build() {
            return new GroupOptions(this);
        }
    }
}
