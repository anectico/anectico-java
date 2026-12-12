package com.anectico;

import java.util.Locale;

public enum OpenTelemetryMode {
    MANAGED,
    EXISTING;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }

    static OpenTelemetryMode parse(String value) {
        for (OpenTelemetryMode mode : values()) {
            if (mode.wireName().equals(value.trim().toLowerCase(Locale.ROOT))) {
                return mode;
            }
        }
        throw new ConfigurationException("openTelemetryMode must be 'managed' or 'existing'");
    }
}
