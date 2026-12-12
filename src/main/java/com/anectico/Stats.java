package com.anectico;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class Stats {
    private final long recorded;
    private final long delivered;
    private final long dropped;
    private final long queued;

    Stats(long recorded, long delivered, long dropped, long queued) {
        this.recorded = recorded;
        this.delivered = delivered;
        this.dropped = dropped;
        this.queued = queued;
    }

    public long recorded() {
        return recorded;
    }

    public long delivered() {
        return delivered;
    }

    public long dropped() {
        return dropped;
    }

    public long queued() {
        return queued;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Stats)) {
            return false;
        }
        Stats that = (Stats) other;
        return recorded == that.recorded && delivered == that.delivered && dropped == that.dropped
            && queued == that.queued;
    }

    @Override
    public int hashCode() {
        return Objects.hash(recorded, delivered, dropped, queued);
    }

    @Override
    public String toString() {
        return "Stats[recorded=" + recorded + ", delivered=" + delivered + ", dropped=" + dropped + ", queued="
            + queued + "]";
    }
}
