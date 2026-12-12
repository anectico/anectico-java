package com.anectico.experimental;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class ContextCompaction {
    private final String trigger;
    private final String strategy;
    private final long thresholdTokens;
    private final long retainedOverlapTokens;
    private final long beforeTokens;
    private final long afterTokens;
    private final String beforeSha256;
    private final String afterSha256;
    private final List<String> removedSourceIds;
    private final @Nullable String summarizerModel;
    private final @Nullable String summarizerVersion;

    private ContextCompaction(Builder builder) {
        this.trigger = builder.trigger;
        this.strategy = builder.strategy;
        this.thresholdTokens = builder.thresholdTokens;
        this.retainedOverlapTokens = builder.retainedOverlapTokens;
        this.beforeTokens = builder.beforeTokens;
        this.afterTokens = builder.afterTokens;
        this.beforeSha256 = builder.beforeSha256;
        this.afterSha256 = builder.afterSha256;
        this.removedSourceIds = List.copyOf(builder.removedSourceIds);
        this.summarizerModel = builder.summarizerModel;
        this.summarizerVersion = builder.summarizerVersion;
    }

    public static Builder builder(String trigger, String strategy) {
        return new Builder(trigger, strategy);
    }

    public String trigger() {
        return trigger;
    }

    public String strategy() {
        return strategy;
    }

    public long thresholdTokens() {
        return thresholdTokens;
    }

    public long retainedOverlapTokens() {
        return retainedOverlapTokens;
    }

    public long beforeTokens() {
        return beforeTokens;
    }

    public long afterTokens() {
        return afterTokens;
    }

    public String beforeSha256() {
        return beforeSha256;
    }

    public String afterSha256() {
        return afterSha256;
    }

    public List<String> removedSourceIds() {
        return removedSourceIds;
    }

    public @Nullable String summarizerModel() {
        return summarizerModel;
    }

    public @Nullable String summarizerVersion() {
        return summarizerVersion;
    }

    public static final class Builder {
        private final String trigger;
        private final String strategy;
        private long thresholdTokens;
        private long retainedOverlapTokens;
        private long beforeTokens;
        private long afterTokens;
        private String beforeSha256 = "";
        private String afterSha256 = "";
        private final List<String> removedSourceIds = new ArrayList<>();
        private @Nullable String summarizerModel;
        private @Nullable String summarizerVersion;

        private Builder(String trigger, String strategy) {
            this.trigger = trigger;
            this.strategy = strategy;
        }

        public Builder thresholdTokens(long thresholdTokens) {
            this.thresholdTokens = thresholdTokens;
            return this;
        }

        public Builder retainedOverlapTokens(long retainedOverlapTokens) {
            this.retainedOverlapTokens = retainedOverlapTokens;
            return this;
        }

        public Builder beforeTokens(long beforeTokens) {
            this.beforeTokens = beforeTokens;
            return this;
        }

        public Builder afterTokens(long afterTokens) {
            this.afterTokens = afterTokens;
            return this;
        }

        public Builder beforeSha256(String beforeSha256) {
            this.beforeSha256 = beforeSha256;
            return this;
        }

        public Builder afterSha256(String afterSha256) {
            this.afterSha256 = afterSha256;
            return this;
        }

        public Builder removedSourceIds(List<String> removedSourceIds) {
            this.removedSourceIds.clear();
            this.removedSourceIds.addAll(removedSourceIds);
            return this;
        }

        public Builder summarizerModel(@Nullable String summarizerModel) {
            this.summarizerModel = summarizerModel;
            return this;
        }

        public Builder summarizerVersion(@Nullable String summarizerVersion) {
            this.summarizerVersion = summarizerVersion;
            return this;
        }

        public ContextCompaction build() {
            return new ContextCompaction(this);
        }
    }
}
