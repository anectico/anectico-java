package com.anectico;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class User {
    private final @Nullable String id;
    private final @Nullable String email;
    private final @Nullable String username;
    private final @Nullable String ipAddress;
    private final @Nullable String segment;
    private final Map<String, Object> data;

    private User(Builder builder) {
        this.id = builder.id;
        this.email = builder.email;
        this.username = builder.username;
        this.ipAddress = builder.ipAddress;
        this.segment = builder.segment;
        this.data = Collections.unmodifiableMap(new LinkedHashMap<>(builder.data));
    }

    public static Builder builder() {
        return new Builder();
    }

    public static User ofId(@Nullable String id) {
        return builder().id(id).build();
    }

    public @Nullable String id() {
        return id;
    }

    public @Nullable String email() {
        return email;
    }

    public @Nullable String username() {
        return username;
    }

    public @Nullable String ipAddress() {
        return ipAddress;
    }

    public @Nullable String segment() {
        return segment;
    }

    public Map<String, Object> data() {
        return data;
    }

    Map<String, Object> attributes() {
        Map<String, Object> attributes = new LinkedHashMap<>();
        put(attributes, "enduser.id", id);
        put(attributes, "enduser.email", email);
        put(attributes, "enduser.username", username);
        put(attributes, "enduser.ip_address", ipAddress);
        put(attributes, "enduser.segment", segment);
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String || value instanceof Boolean || value instanceof Long
                || value instanceof Integer || value instanceof Double) {
                attributes.put("user.data." + entry.getKey(), value);
            } else {
                attributes.put("user.data." + entry.getKey(), String.valueOf(value));
            }
        }
        return attributes;
    }

    private static void put(Map<String, Object> attributes, String key, @Nullable String value) {
        if (value != null && !value.isEmpty()) {
            attributes.put(key, value);
        }
    }

    public static final class Builder {
        private @Nullable String id;
        private @Nullable String email;
        private @Nullable String username;
        private @Nullable String ipAddress;
        private @Nullable String segment;
        private final Map<String, Object> data = new LinkedHashMap<>();

        private Builder() {
        }

        public Builder id(@Nullable String id) {
            this.id = id == null || id.isEmpty() ? null : id;
            return this;
        }

        public Builder email(@Nullable String email) {
            this.email = email == null || email.isEmpty() ? null : email;
            return this;
        }

        public Builder username(@Nullable String username) {
            this.username = username == null || username.isEmpty() ? null : username;
            return this;
        }

        public Builder ipAddress(@Nullable String ipAddress) {
            this.ipAddress = ipAddress == null || ipAddress.isEmpty() ? null : ipAddress;
            return this;
        }

        public Builder segment(@Nullable String segment) {
            this.segment = segment == null || segment.isEmpty() ? null : segment;
            return this;
        }

        public Builder data(String key, Object value) {
            this.data.put(key, value);
            return this;
        }

        public Builder data(Map<String, ?> data) {
            this.data.putAll(data);
            return this;
        }

        public User build() {
            return new User(this);
        }
    }
}
