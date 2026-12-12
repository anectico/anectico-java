package com.anectico.opentelemetry;

import com.anectico.AnecticoClient;
import com.anectico.internal.Bridge;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.trace.Tracer;

public final class AnecticoOpenTelemetry {
    private AnecticoOpenTelemetry() {
    }

    public static Tracer tracer(AnecticoClient client) {
        return Bridge.access(client).tracer(client);
    }

    public static Meter meter(AnecticoClient client) {
        return Bridge.access(client).meter(client);
    }

    public static OpenTelemetry openTelemetry(AnecticoClient client) {
        return Bridge.access(client).openTelemetry(client);
    }
}
