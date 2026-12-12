package com.anectico;

import java.util.Locale;

public enum EventOutcomeKind {
    QUEUED,
    REJECTED,
    DROPPED,
    UNKNOWN;

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
