package com.anectico;

import org.jspecify.annotations.Nullable;

public final class AgentRunOptions {
    private final @Nullable String agentId;
    private final @Nullable String agentVersion;
    private final @Nullable String conversationId;

    private AgentRunOptions(Builder builder) {
        this.agentId = builder.agentId;
        this.agentVersion = builder.agentVersion;
        this.conversationId = builder.conversationId;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static AgentRunOptions none() {
        return builder().build();
    }

    public @Nullable String agentId() {
        return agentId;
    }

    public @Nullable String agentVersion() {
        return agentVersion;
    }

    public @Nullable String conversationId() {
        return conversationId;
    }

    public static final class Builder {
        private @Nullable String agentId;
        private @Nullable String agentVersion;
        private @Nullable String conversationId;

        private Builder() {
        }

        public Builder agentId(@Nullable String agentId) {
            this.agentId = agentId;
            return this;
        }

        public Builder agentVersion(@Nullable String agentVersion) {
            this.agentVersion = agentVersion;
            return this;
        }

        public Builder conversationId(@Nullable String conversationId) {
            this.conversationId = conversationId;
            return this;
        }

        public AgentRunOptions build() {
            return new AgentRunOptions(this);
        }
    }
}
