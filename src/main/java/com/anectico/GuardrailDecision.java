package com.anectico;

import org.jspecify.annotations.Nullable;

public final class GuardrailDecision {
    private final String name;
    private final @Nullable String result;
    private final @Nullable String findingClass;
    private final @Nullable String policyId;
    private final @Nullable String policyVersion;
    private final @Nullable PolicyDecision decision;

    private GuardrailDecision(Builder builder) {
        this.name = builder.name;
        this.result = builder.result;
        this.findingClass = builder.findingClass;
        this.policyId = builder.policyId;
        this.policyVersion = builder.policyVersion;
        this.decision = builder.decision;
    }

    public static Builder builder(String name) {
        return new Builder(name);
    }

    public String name() {
        return name;
    }

    public @Nullable String result() {
        return result;
    }

    public @Nullable String findingClass() {
        return findingClass;
    }

    public @Nullable String policyId() {
        return policyId;
    }

    public @Nullable String policyVersion() {
        return policyVersion;
    }

    public @Nullable PolicyDecision decision() {
        return decision;
    }

    public static final class Builder {
        private final String name;
        private @Nullable String result;
        private @Nullable String findingClass;
        private @Nullable String policyId;
        private @Nullable String policyVersion;
        private @Nullable PolicyDecision decision;

        private Builder(String name) {
            this.name = name;
        }

        public Builder result(@Nullable String result) {
            this.result = result;
            return this;
        }

        public Builder findingClass(@Nullable String findingClass) {
            this.findingClass = findingClass;
            return this;
        }

        public Builder policyId(@Nullable String policyId) {
            this.policyId = policyId;
            return this;
        }

        public Builder policyVersion(@Nullable String policyVersion) {
            this.policyVersion = policyVersion;
            return this;
        }

        public Builder decision(@Nullable PolicyDecision decision) {
            this.decision = decision;
            return this;
        }

        public GuardrailDecision build() {
            return new GuardrailDecision(this);
        }
    }
}
