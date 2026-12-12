package com.anectico;

import io.opentelemetry.context.Context;
import io.opentelemetry.context.ContextKey;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

final class ScopeState {
    static final ContextKey<ScopeState> KEY = ContextKey.named("anectico.scope");

    private String distinctId;
    private final Map<String, String> groups;
    private final User user;
    private final Map<String, String> activity;
    private final Map<Object, Breadcrumbs> breadcrumbs = Collections.synchronizedMap(new IdentityHashMap<>());

    ScopeState(String distinctId, Map<String, String> groups, User user, Map<String, String> activity) {
        this.distinctId = distinctId;
        this.groups = new LinkedHashMap<>(groups);
        this.user = user;
        this.activity = Collections.unmodifiableMap(new LinkedHashMap<>(activity));
    }

    static ScopeState current() {
        return Context.current().get(KEY);
    }

    static ScopeState from(Context context) {
        return context == null ? null : context.get(KEY);
    }

    synchronized String distinctId() {
        return distinctId;
    }

    synchronized Map<String, String> groups() {
        return new LinkedHashMap<>(groups);
    }

    synchronized Map<String, String> groupsFor(String id) {
        if (id == null || id.equals(distinctId)) {
            return new LinkedHashMap<>(groups);
        }
        return new LinkedHashMap<>();
    }

    User user() {
        return user;
    }

    Map<String, String> activity() {
        return activity;
    }

    synchronized void identify(String id) {
        if (!id.equals(distinctId)) {
            groups.clear();
        }
        distinctId = id;
    }

    synchronized void group(String type, String key, String id) {
        if (id == null || id.equals(distinctId)) {
            groups.put(type, key);
        }
    }

    Breadcrumbs breadcrumbs(Object owner) {
        return breadcrumbs.computeIfAbsent(owner, ignored -> new Breadcrumbs());
    }
}
