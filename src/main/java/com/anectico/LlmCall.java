package com.anectico;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class LlmCall {
    private final String model;
    private final @Nullable String responseModel;
    private final @Nullable String responseId;
    private final @Nullable String provider;
    private final String operation;
    private final @Nullable Long inputTokens;
    private final @Nullable Long outputTokens;
    private final @Nullable Long reasoningTokens;
    private final @Nullable Long cacheReadTokens;
    private final @Nullable Long cacheWriteTokens;
    private final @Nullable Double costUsd;
    private final @Nullable String finishReason;
    private final boolean error;
    private final boolean streamAbandoned;
    private final List<Map<String, Object>> messages;
    private final @Nullable String output;
    private final @Nullable Instant startTime;
    private final @Nullable Instant endTime;
    private final @Nullable ContextCache contextCache;

    private LlmCall(Builder builder) {
        this.model = builder.model;
        this.responseModel = builder.responseModel;
        this.responseId = builder.responseId;
        this.provider = builder.provider;
        this.operation = builder.operation;
        this.inputTokens = builder.inputTokens;
        this.outputTokens = builder.outputTokens;
        this.reasoningTokens = builder.reasoningTokens;
        this.cacheReadTokens = builder.cacheReadTokens;
        this.cacheWriteTokens = builder.cacheWriteTokens;
        this.costUsd = builder.costUsd;
        this.finishReason = builder.finishReason;
        this.error = builder.error;
        this.streamAbandoned = builder.streamAbandoned;
        List<Map<String, Object>> copied = new ArrayList<>();
        for (Map<String, ?> message : builder.messages) {
            copied.add(Collections.unmodifiableMap(new LinkedHashMap<>(message)));
        }
        this.messages = Collections.unmodifiableList(copied);
        this.output = builder.output;
        this.startTime = builder.startTime;
        this.endTime = builder.endTime;
        this.contextCache = builder.contextCache;
    }

    public static Builder builder(String model) {
        return new Builder(model);
    }

    public String model() {
        return model;
    }

    public @Nullable String responseModel() {
        return responseModel;
    }

    public @Nullable String responseId() {
        return responseId;
    }

    public @Nullable String provider() {
        return provider;
    }

    public String operation() {
        return operation;
    }

    public @Nullable Long inputTokens() {
        return inputTokens;
    }

    public @Nullable Long outputTokens() {
        return outputTokens;
    }

    public @Nullable Long reasoningTokens() {
        return reasoningTokens;
    }

    public @Nullable Long cacheReadTokens() {
        return cacheReadTokens;
    }

    public @Nullable Long cacheWriteTokens() {
        return cacheWriteTokens;
    }

    public @Nullable Double costUsd() {
        return costUsd;
    }

    public @Nullable String finishReason() {
        return finishReason;
    }

    public boolean isError() {
        return error;
    }

    public boolean streamAbandoned() {
        return streamAbandoned;
    }

    public List<Map<String, Object>> messages() {
        return messages;
    }

    public @Nullable String output() {
        return output;
    }

    public @Nullable Instant startTime() {
        return startTime;
    }

    public @Nullable Instant endTime() {
        return endTime;
    }

    public @Nullable ContextCache contextCache() {
        return contextCache;
    }

    public static final class Builder {
        private final String model;
        private @Nullable String responseModel;
        private @Nullable String responseId;
        private @Nullable String provider;
        private String operation = "chat";
        private @Nullable Long inputTokens;
        private @Nullable Long outputTokens;
        private @Nullable Long reasoningTokens;
        private @Nullable Long cacheReadTokens;
        private @Nullable Long cacheWriteTokens;
        private @Nullable Double costUsd;
        private @Nullable String finishReason;
        private boolean error;
        private boolean streamAbandoned;
        private final List<Map<String, ?>> messages = new ArrayList<>();
        private @Nullable String output;
        private @Nullable Instant startTime;
        private @Nullable Instant endTime;
        private @Nullable ContextCache contextCache;

        private Builder(String model) {
            if (model == null || model.isBlank()) {
                throw new IllegalArgumentException("model is required");
            }
            this.model = model;
        }

        public Builder responseModel(@Nullable String responseModel) {
            this.responseModel = responseModel;
            return this;
        }

        public Builder responseId(@Nullable String responseId) {
            this.responseId = responseId;
            return this;
        }

        public Builder provider(@Nullable String provider) {
            this.provider = provider;
            return this;
        }

        public Builder operation(String operation) {
            if (operation == null || operation.isBlank()) {
                throw new IllegalArgumentException("operation must be a non-empty string");
            }
            this.operation = operation;
            return this;
        }

        public Builder inputTokens(long inputTokens) {
            this.inputTokens = inputTokens;
            return this;
        }

        public Builder outputTokens(long outputTokens) {
            this.outputTokens = outputTokens;
            return this;
        }

        public Builder reasoningTokens(long reasoningTokens) {
            this.reasoningTokens = reasoningTokens;
            return this;
        }

        public Builder cacheReadTokens(long cacheReadTokens) {
            this.cacheReadTokens = cacheReadTokens;
            return this;
        }

        public Builder cacheWriteTokens(long cacheWriteTokens) {
            this.cacheWriteTokens = cacheWriteTokens;
            return this;
        }

        public Builder costUsd(double costUsd) {
            this.costUsd = costUsd;
            return this;
        }

        public Builder finishReason(@Nullable String finishReason) {
            this.finishReason = finishReason;
            return this;
        }

        public Builder error(boolean error) {
            this.error = error;
            return this;
        }

        public Builder streamAbandoned(boolean streamAbandoned) {
            this.streamAbandoned = streamAbandoned;
            return this;
        }

        public Builder messages(List<? extends Map<String, ?>> messages) {
            this.messages.clear();
            this.messages.addAll(messages);
            return this;
        }

        public Builder output(@Nullable String output) {
            this.output = output;
            return this;
        }

        public Builder startTime(@Nullable Instant startTime) {
            this.startTime = startTime;
            return this;
        }

        public Builder endTime(@Nullable Instant endTime) {
            this.endTime = endTime;
            return this;
        }

        public Builder contextCache(@Nullable ContextCache contextCache) {
            this.contextCache = contextCache;
            return this;
        }

        public LlmCall build() {
            return new LlmCall(this);
        }
    }
}
