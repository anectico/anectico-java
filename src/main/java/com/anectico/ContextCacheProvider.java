package com.anectico;

import java.util.Locale;

public enum ContextCacheProvider {
    ANTHROPIC,
    OPENAI,
    GEMINI,
    ADK,
    CUSTOM;

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
