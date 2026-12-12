package com.anectico.internal;

import com.anectico.AgentRun;
import com.anectico.AnecticoClient;
import com.anectico.ContextCache;
import com.anectico.experimental.ContextAssembly;
import com.anectico.experimental.ContextCompaction;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.trace.Tracer;

public final class Bridge {
    private static volatile Access access;

    public interface Access {
        Tracer tracer(AnecticoClient client);

        Meter meter(AnecticoClient client);

        OpenTelemetry openTelemetry(AnecticoClient client);

        void recordContextAssembly(AgentRun run, ContextAssembly value);

        void recordContextCompaction(AgentRun run, ContextCompaction value);

        void recordContextCache(AgentRun run, ContextCache value);
    }

    private Bridge() {
    }

    public static void register(Access value) {
        Class<?> caller = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).getCallerClass();
        if (caller != AnecticoClient.class) {
            throw new IllegalCallerException("the Anectico bridge is registered only by AnecticoClient");
        }
        if (access == null) {
            access = value;
        }
    }

    public static Access access(AnecticoClient client) {
        if (client == null) {
            throw new NullPointerException("client");
        }
        return access;
    }

    public static Access access(AgentRun run) {
        if (run == null) {
            throw new NullPointerException("run");
        }
        return access;
    }
}
