package com.anectico;

import java.util.Locale;

public enum LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
    OFF;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }

    static LogLevel parse(String value) {
        for (LogLevel level : values()) {
            if (level.wireName().equals(value.trim().toLowerCase(Locale.ROOT))) {
                return level;
            }
        }
        throw new ConfigurationException("logLevel must be one of debug, info, warn, error, off");
    }
}
