package com.anectico;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class DecideOptions {
    private final Map<String, @Nullable Object> personProperties;
    private final Map<String, String> groups;
    private final boolean inheritsGroups;

    private DecideOptions(Builder builder) {
        this.personProperties = Collections.unmodifiableMap(new LinkedHashMap<>(builder.personProperties));
        this.inheritsGroups = builder.groups == null;
        this.groups = builder.groups == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(builder.groups));
    }

    public static Builder builder() {
        return new Builder();
    }

    public static DecideOptions none() {
        return builder().build();
    }

    public Map<String, @Nullable Object> personProperties() {
        return personProperties;
    }

    public Map<String, String> groups() {
        return groups;
    }

    public boolean inheritsGroups() {
        return inheritsGroups;
    }

    public static final class Builder {
        private final Map<String, @Nullable Object> personProperties = new LinkedHashMap<>();
        private @Nullable Map<String, String> groups;

        private Builder() {
        }

        public Builder personProperties(Map<String, ?> personProperties) {
            this.personProperties.putAll(personProperties);
            return this;
        }

        public Builder personProperty(String key, @Nullable Object value) {
            this.personProperties.put(key, value);
            return this;
        }

        public Builder groups(Map<String, String> groups) {
            this.groups = new LinkedHashMap<>(groups);
            return this;
        }

        public Builder group(String groupType, String groupKey) {
            if (groups == null) {
                groups = new LinkedHashMap<>();
            }
            groups.put(groupType, groupKey);
            return this;
        }

        public DecideOptions build() {
            return new DecideOptions(this);
        }
    }
}
