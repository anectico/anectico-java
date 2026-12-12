package com.anectico;

import org.jspecify.annotations.Nullable;

public final class ToolCall {
    private final String name;
    private final @Nullable String toolType;
    private final @Nullable String callId;
    private final @Nullable String conversationId;
    private final @Nullable String agentName;
    private final boolean error;
    private final @Nullable String arguments;
    private final @Nullable String result;

    private ToolCall(Builder builder) {
        this.name = builder.name;
        this.toolType = builder.toolType;
        this.callId = builder.callId;
        this.conversationId = builder.conversationId;
        this.agentName = builder.agentName;
        this.error = builder.error;
        this.arguments = builder.arguments;
        this.result = builder.result;
    }

    public static Builder builder(String name) {
        return new Builder(name);
    }

    public String name() {
        return name;
    }

    public @Nullable String toolType() {
        return toolType;
    }

    public @Nullable String callId() {
        return callId;
    }

    public @Nullable String conversationId() {
        return conversationId;
    }

    public @Nullable String agentName() {
        return agentName;
    }

    public boolean isError() {
        return error;
    }

    public @Nullable String arguments() {
        return arguments;
    }

    public @Nullable String result() {
        return result;
    }

    public static final class Builder {
        private final String name;
        private @Nullable String toolType;
        private @Nullable String callId;
        private @Nullable String conversationId;
        private @Nullable String agentName;
        private boolean error;
        private @Nullable String arguments;
        private @Nullable String result;

        private Builder(String name) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("tool name is required");
            }
            this.name = name;
        }

        public Builder toolType(@Nullable String toolType) {
            this.toolType = toolType;
            return this;
        }

        public Builder callId(@Nullable String callId) {
            this.callId = callId;
            return this;
        }

        public Builder conversationId(@Nullable String conversationId) {
            this.conversationId = conversationId;
            return this;
        }

        public Builder agentName(@Nullable String agentName) {
            this.agentName = agentName;
            return this;
        }

        public Builder error(boolean error) {
            this.error = error;
            return this;
        }

        public Builder arguments(@Nullable String arguments) {
            this.arguments = arguments;
            return this;
        }

        public Builder result(@Nullable String result) {
            this.result = result;
            return this;
        }

        public ToolCall build() {
            return new ToolCall(this);
        }
    }
}
