package com.anectico;

import io.opentelemetry.context.Context;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;

public final class Scope implements AutoCloseable {
    static final String ACCOUNT_TYPE = "anectico.account.type";
    static final String ACCOUNT_KEY = "anectico.account.key";
    static final String OPERATION_ID = "anectico.operation.id";
    static final String ATTEMPT_ID = "anectico.attempt.id";

    private final ScopeState state;
    private final io.opentelemetry.context.Scope attached;
    private final AtomicBoolean closed = new AtomicBoolean();

    private Scope(ScopeState state) {
        this.state = state;
        this.attached = Context.current().with(ScopeState.KEY, state).makeCurrent();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static Scope open(String distinctId) {
        return builder().distinctId(distinctId).open();
    }

    public static Optional<String> currentDistinctId() {
        ScopeState current = ScopeState.current();
        return current == null ? Optional.empty() : Optional.ofNullable(current.distinctId());
    }

    public static Map<String, String> currentGroups() {
        ScopeState current = ScopeState.current();
        return current == null ? Map.of() : Map.copyOf(current.groups());
    }

    public static Runnable wrap(Runnable task) {
        return Context.current().wrap(task);
    }

    public static <T extends @Nullable Object> Callable<T> wrap(Callable<T> task) {
        return Context.current().wrap(task);
    }

    public static Executor wrap(Executor executor) {
        return Context.taskWrapping(executor);
    }

    public Optional<String> distinctId() {
        return Optional.ofNullable(state.distinctId());
    }

    public Map<String, String> groups() {
        return Map.copyOf(state.groups());
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            attached.close();
        }
    }

    static Map<String, String> activityAttributes() {
        ScopeState current = ScopeState.current();
        return current == null ? Map.of() : current.activity();
    }

    private static boolean validActivity(String value) {
        if (value.isEmpty() || value.getBytes(StandardCharsets.UTF_8).length > 255 || !value.strip().equals(value)
            || !Ids.wellFormed(value)) {
            return false;
        }
        return value.codePoints().noneMatch(Character::isISOControl);
    }

    public static final class Builder {
        private @Nullable String distinctId;
        private final Map<String, String> groups = new LinkedHashMap<>();
        private @Nullable User user;
        private @Nullable String accountType;
        private @Nullable String accountKey;
        private @Nullable String operationId;
        private @Nullable String attemptId;
        private boolean activitySet;

        private Builder() {
        }

        public Builder distinctId(String distinctId) {
            this.distinctId = Ids.identity(distinctId, "distinctId");
            return this;
        }

        public Builder group(String groupType, String groupKey) {
            groups.put(Ids.text(groupType, "groupType"), Ids.text(groupKey, "groupKey"));
            return this;
        }

        public Builder groups(Map<String, String> groups) {
            groups.forEach(this::group);
            return this;
        }

        public Builder user(@Nullable User user) {
            this.user = user;
            return this;
        }

        public Builder account(@Nullable String accountType, @Nullable String accountKey) {
            this.accountType = accountType;
            this.accountKey = accountKey;
            this.activitySet = true;
            return this;
        }

        public Builder operation(@Nullable String operationId) {
            return operation(operationId, null);
        }

        public Builder operation(@Nullable String operationId, @Nullable String attemptId) {
            this.operationId = operationId;
            this.attemptId = attemptId;
            this.activitySet = true;
            return this;
        }

        public Scope open() {
            ScopeState parent = ScopeState.current();
            String id = distinctId != null ? distinctId : parent == null ? null : parent.distinctId();
            boolean samePerson = parent != null && java.util.Objects.equals(id, parent.distinctId());
            Map<String, String> merged = new LinkedHashMap<>(samePerson ? parent.groups() : Map.of());
            merged.putAll(groups);
            User effectiveUser = user != null ? user : parent == null ? null : parent.user();
            Map<String, String> activity = activitySet ? activity() : parent == null ? Map.of() : parent.activity();
            return new Scope(new ScopeState(id, merged, effectiveUser, activity));
        }

        private Map<String, String> activity() {
            boolean hasType = accountType != null && !accountType.isEmpty();
            boolean hasKey = accountKey != null && !accountKey.isEmpty();
            boolean hasOperation = operationId != null && !operationId.isEmpty();
            boolean hasAttempt = attemptId != null && !attemptId.isEmpty();
            if (hasType != hasKey || (hasAttempt && !hasOperation)) {
                throw new IllegalArgumentException(
                    "accountType and accountKey must be paired; attemptId requires operationId");
            }
            Map<String, String> values = new LinkedHashMap<>();
            put(values, ACCOUNT_TYPE, accountType);
            put(values, ACCOUNT_KEY, accountKey);
            put(values, OPERATION_ID, operationId);
            put(values, ATTEMPT_ID, attemptId);
            return values;
        }

        private static void put(Map<String, String> values, String key, @Nullable String value) {
            if (value == null || value.isEmpty()) {
                return;
            }
            if (!validActivity(value)) {
                throw new IllegalArgumentException(
                    "activity values require 1-255 UTF-8 bytes without controls or surrounding whitespace");
            }
            values.put(key, value);
        }
    }
}
