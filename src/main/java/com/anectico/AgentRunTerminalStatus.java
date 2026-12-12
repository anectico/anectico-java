package com.anectico;

import java.util.Locale;

public enum AgentRunTerminalStatus {
    COMPLETED,
    FAILED,
    TIMED_OUT,
    CANCELLED,
    MAX_STEPS;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }

    String defaultReason() {
        switch (this) {
            case TIMED_OUT:
                return "timeout";
            case CANCELLED:
                return "user_cancelled";
            default:
                return wireName();
        }
    }
}
