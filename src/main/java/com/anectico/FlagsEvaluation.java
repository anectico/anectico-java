package com.anectico;

import java.util.Locale;

public enum FlagsEvaluation {
    REMOTE,
    LOCAL;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
