package com.anectico;

import java.util.Locale;

public enum Severity {
    DEBUG,
    INFO,
    WARNING,
    ERROR,
    FATAL;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
