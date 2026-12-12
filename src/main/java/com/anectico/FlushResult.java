package com.anectico;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class FlushResult {
    private final int accepted;
    private final int dropped;
    private final int pending;
    private final @Nullable Boolean telemetryFlushed;

    FlushResult(int accepted, int dropped, int pending, @Nullable Boolean telemetryFlushed) {
        this.accepted = accepted;
        this.dropped = dropped;
        this.pending = pending;
        this.telemetryFlushed = telemetryFlushed;
    }

    FlushResult(int accepted, int dropped, int pending) {
        this(accepted, dropped, pending, null);
    }

    public int accepted() {
        return accepted;
    }

    public int dropped() {
        return dropped;
    }

    public int pending() {
        return pending;
    }

    public @Nullable Boolean telemetryFlushed() {
        return telemetryFlushed;
    }

    public boolean ok() {
        return dropped == 0 && pending == 0 && !Boolean.FALSE.equals(telemetryFlushed);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof FlushResult)) {
            return false;
        }
        FlushResult that = (FlushResult) other;
        return accepted == that.accepted && dropped == that.dropped && pending == that.pending
            && Objects.equals(telemetryFlushed, that.telemetryFlushed);
    }

    @Override
    public int hashCode() {
        return Objects.hash(accepted, dropped, pending, telemetryFlushed);
    }

    @Override
    public String toString() {
        return "FlushResult[accepted=" + accepted + ", dropped=" + dropped + ", pending=" + pending
            + ", telemetryFlushed=" + telemetryFlushed + "]";
    }
}
