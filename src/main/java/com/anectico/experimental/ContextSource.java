package com.anectico.experimental;

import org.jspecify.annotations.Nullable;

public final class ContextSource {
    private final String kind;
    private final String id;
    private final String sensitivity;
    private final long tokens;
    private final long position;
    private final String visibility;
    private final @Nullable String version;
    private final @Nullable String sha256;
    private final @Nullable String owner;
    private final @Nullable String reason;

    private ContextSource(Builder builder) {
        this.kind = builder.kind;
        this.id = builder.id;
        this.sensitivity = builder.sensitivity;
        this.tokens = builder.tokens;
        this.position = builder.position;
        this.visibility = builder.visibility;
        this.version = builder.version;
        this.sha256 = builder.sha256;
        this.owner = builder.owner;
        this.reason = builder.reason;
    }

    public static Builder builder(String kind, String id) {
        return new Builder(kind, id);
    }

    public String kind() {
        return kind;
    }

    public String id() {
        return id;
    }

    public String sensitivity() {
        return sensitivity;
    }

    public long tokens() {
        return tokens;
    }

    public long position() {
        return position;
    }

    public String visibility() {
        return visibility;
    }

    public @Nullable String version() {
        return version;
    }

    public @Nullable String sha256() {
        return sha256;
    }

    public @Nullable String owner() {
        return owner;
    }

    public @Nullable String reason() {
        return reason;
    }

    public static final class Builder {
        private final String kind;
        private final String id;
        private String sensitivity = "unspecified";
        private long tokens;
        private long position;
        private String visibility = "included";
        private @Nullable String version;
        private @Nullable String sha256;
        private @Nullable String owner;
        private @Nullable String reason;

        private Builder(String kind, String id) {
            this.kind = kind;
            this.id = id;
        }

        public Builder sensitivity(String sensitivity) {
            this.sensitivity = sensitivity;
            return this;
        }

        public Builder tokens(long tokens) {
            this.tokens = tokens;
            return this;
        }

        public Builder position(long position) {
            this.position = position;
            return this;
        }

        public Builder visibility(String visibility) {
            this.visibility = visibility;
            return this;
        }

        public Builder version(@Nullable String version) {
            this.version = version;
            return this;
        }

        public Builder sha256(@Nullable String sha256) {
            this.sha256 = sha256;
            return this;
        }

        public Builder owner(@Nullable String owner) {
            this.owner = owner;
            return this;
        }

        public Builder reason(@Nullable String reason) {
            this.reason = reason;
            return this;
        }

        public ContextSource build() {
            return new ContextSource(this);
        }
    }
}
