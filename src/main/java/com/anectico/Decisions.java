package com.anectico;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import org.jspecify.annotations.Nullable;

public final class Decisions {
    private final String distinctId;
    private final boolean evaluationErrors;
    private final Map<String, Object> values;
    private final Map<String, Object> payloads;
    private final BiConsumer<String, Object> expose;

    Decisions(String distinctId, boolean evaluationErrors, Map<String, Object> values, Map<String, Object> payloads,
              BiConsumer<String, Object> expose) {
        this.distinctId = distinctId;
        this.evaluationErrors = evaluationErrors;
        this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        this.payloads = Collections.unmodifiableMap(new LinkedHashMap<>(payloads));
        this.expose = expose;
    }

    public String distinctId() {
        return distinctId;
    }

    public boolean evaluationErrors() {
        return evaluationErrors;
    }

    public @Nullable Object value(String key) {
        Object found = values.get(key);
        if (found != null) {
            expose.accept(key, found);
        }
        return found;
    }

    public boolean isEnabled(String key) {
        Object found = value(key);
        return Boolean.TRUE.equals(found) || (found instanceof String && !((String) found).isEmpty());
    }

    public @Nullable String variant(String key) {
        Object found = value(key);
        return found instanceof String ? (String) found : null;
    }

    public @Nullable Object payload(String key) {
        Object found = payloads.get(key);
        return found == null ? null : Json.copy(found);
    }

    public Map<String, Object> all() {
        return values;
    }

    @Override
    public String toString() {
        return "Decisions{distinctId=" + distinctId + ", flags=" + values.keySet() + "}";
    }
}
