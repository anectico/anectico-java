package com.anectico;

import java.util.function.Supplier;
import java.util.logging.Logger;

final class Diagnostics {
    private static final Logger LOG = Logger.getLogger("com.anectico");
    private final LogLevel level;

    Diagnostics(LogLevel level) {
        this.level = level;
    }

    void warn(String message) {
        if (level.ordinal() <= LogLevel.WARN.ordinal()) {
            LOG.warning(message);
        }
    }

    void debug(Supplier<String> message) {
        if (level == LogLevel.DEBUG) {
            LOG.fine(message);
        }
    }
}
