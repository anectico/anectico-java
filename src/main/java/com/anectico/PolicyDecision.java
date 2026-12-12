package com.anectico;

import java.util.Locale;

public enum PolicyDecision {
    ALLOW,
    DENY,
    MODIFY,
    ESCALATE;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
