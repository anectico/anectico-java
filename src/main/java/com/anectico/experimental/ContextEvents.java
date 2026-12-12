package com.anectico.experimental;

import com.anectico.AgentRun;
import com.anectico.ContextCache;
import com.anectico.internal.Bridge;

public final class ContextEvents {
    private ContextEvents() {
    }

    public static void recordContextAssembly(AgentRun run, ContextAssembly value) {
        Bridge.access(run).recordContextAssembly(run, value);
    }

    public static void recordContextCompaction(AgentRun run, ContextCompaction value) {
        Bridge.access(run).recordContextCompaction(run, value);
    }

    public static void recordContextCache(AgentRun run, ContextCache value) {
        Bridge.access(run).recordContextCache(run, value);
    }
}
