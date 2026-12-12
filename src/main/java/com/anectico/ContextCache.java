package com.anectico;

import java.time.Duration;
import org.jspecify.annotations.Nullable;

public final class ContextCache {
    private final ContextCacheProvider provider;
    private final ContextCacheOutcome outcome;
    private final @Nullable String keySha256;
    private final @Nullable String configVersion;
    private final @Nullable Duration ttl;
    private final @Nullable Long reusedTokens;
    private final @Nullable Duration latencySaved;
    private final @Nullable Double costSavedUsd;

    private ContextCache(Builder builder) {
        this.provider = builder.provider;
        this.outcome = builder.outcome;
        this.keySha256 = builder.keySha256;
        this.configVersion = builder.configVersion;
        this.ttl = builder.ttl;
        this.reusedTokens = builder.reusedTokens;
        this.latencySaved = builder.latencySaved;
        this.costSavedUsd = builder.costSavedUsd;
    }

    public static Builder builder(ContextCacheProvider provider, ContextCacheOutcome outcome) {
        return new Builder(provider, outcome);
    }

    public ContextCacheProvider provider() {
        return provider;
    }

    public ContextCacheOutcome outcome() {
        return outcome;
    }

    public @Nullable String keySha256() {
        return keySha256;
    }

    public @Nullable String configVersion() {
        return configVersion;
    }

    public @Nullable Duration ttl() {
        return ttl;
    }

    public @Nullable Long reusedTokens() {
        return reusedTokens;
    }

    public @Nullable Duration latencySaved() {
        return latencySaved;
    }

    public @Nullable Double costSavedUsd() {
        return costSavedUsd;
    }

    public static final class Builder {
        private final ContextCacheProvider provider;
        private final ContextCacheOutcome outcome;
        private @Nullable String keySha256;
        private @Nullable String configVersion;
        private @Nullable Duration ttl;
        private @Nullable Long reusedTokens;
        private @Nullable Duration latencySaved;
        private @Nullable Double costSavedUsd;

        private Builder(ContextCacheProvider provider, ContextCacheOutcome outcome) {
            this.provider = provider;
            this.outcome = outcome;
        }

        public Builder keySha256(@Nullable String keySha256) {
            this.keySha256 = keySha256;
            return this;
        }

        public Builder configVersion(@Nullable String configVersion) {
            this.configVersion = configVersion;
            return this;
        }

        public Builder ttl(@Nullable Duration ttl) {
            this.ttl = ttl;
            return this;
        }

        public Builder reusedTokens(long reusedTokens) {
            this.reusedTokens = reusedTokens;
            return this;
        }

        public Builder latencySaved(@Nullable Duration latencySaved) {
            this.latencySaved = latencySaved;
            return this;
        }

        public Builder costSavedUsd(double costSavedUsd) {
            this.costSavedUsd = costSavedUsd;
            return this;
        }

        public ContextCache build() {
            return new ContextCache(this);
        }
    }
}
