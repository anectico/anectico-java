package com.anectico;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class DeliveryError {
    private final int status;
    private final int dropped;
    private final String reason;

    DeliveryError(int status, int dropped, String reason) {
        this.status = status;
        this.dropped = dropped;
        this.reason = reason;
    }

    public int status() {
        return status;
    }

    public int dropped() {
        return dropped;
    }

    public String reason() {
        return reason;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DeliveryError)) {
            return false;
        }
        DeliveryError that = (DeliveryError) other;
        return status == that.status && dropped == that.dropped && Objects.equals(reason, that.reason);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, dropped, reason);
    }

    @Override
    public String toString() {
        return "DeliveryError[status=" + status + ", dropped=" + dropped + ", reason=" + reason + "]";
    }
}
