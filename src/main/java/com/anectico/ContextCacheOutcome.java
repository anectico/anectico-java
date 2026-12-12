package com.anectico;

import java.util.Locale;

public enum ContextCacheOutcome {
    HIT,
    MISS,
    WRITE,
    REFRESH,
    EXPIRE;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
