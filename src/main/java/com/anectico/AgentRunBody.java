package com.anectico;

import org.jspecify.annotations.Nullable;

@FunctionalInterface
public interface AgentRunBody<T extends @Nullable Object, E extends Exception> {
    T run(AgentRun run) throws E;
}
