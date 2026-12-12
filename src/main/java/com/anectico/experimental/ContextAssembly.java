package com.anectico.experimental;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class ContextAssembly {
    private final long budgetTokens;
    private final long reservedOutputTokens;
    private final long assembledTokens;
    private final String overflow;
    private final List<ContextSource> sources;
    private final @Nullable String assemblySha256;

    private ContextAssembly(Builder builder) {
        this.budgetTokens = builder.budgetTokens;
        this.reservedOutputTokens = builder.reservedOutputTokens;
        this.assembledTokens = builder.assembledTokens;
        this.overflow = builder.overflow;
        this.sources = List.copyOf(builder.sources);
        this.assemblySha256 = builder.assemblySha256;
    }

    public static Builder builder() {
        return new Builder();
    }

    public long budgetTokens() {
        return budgetTokens;
    }

    public long reservedOutputTokens() {
        return reservedOutputTokens;
    }

    public long assembledTokens() {
        return assembledTokens;
    }

    public String overflow() {
        return overflow;
    }

    public List<ContextSource> sources() {
        return sources;
    }

    public @Nullable String assemblySha256() {
        return assemblySha256;
    }

    public static final class Builder {
        private long budgetTokens;
        private long reservedOutputTokens;
        private long assembledTokens;
        private String overflow = "none";
        private final List<ContextSource> sources = new ArrayList<>();
        private @Nullable String assemblySha256;

        private Builder() {
        }

        public Builder budgetTokens(long budgetTokens) {
            this.budgetTokens = budgetTokens;
            return this;
        }

        public Builder reservedOutputTokens(long reservedOutputTokens) {
            this.reservedOutputTokens = reservedOutputTokens;
            return this;
        }

        public Builder assembledTokens(long assembledTokens) {
            this.assembledTokens = assembledTokens;
            return this;
        }

        public Builder overflow(String overflow) {
            this.overflow = overflow;
            return this;
        }

        public Builder source(ContextSource source) {
            this.sources.add(source);
            return this;
        }

        public Builder sources(List<ContextSource> sources) {
            this.sources.clear();
            this.sources.addAll(sources);
            return this;
        }

        public Builder assemblySha256(@Nullable String assemblySha256) {
            this.assemblySha256 = assemblySha256;
            return this;
        }

        public ContextAssembly build() {
            return new ContextAssembly(this);
        }
    }
}
