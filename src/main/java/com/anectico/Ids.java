package com.anectico;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;

final class Ids {
    static final int MAX_MESSAGE_ID_LENGTH = 128;
    private static final Pattern INVALID = Pattern.compile(
        "[^\\p{L}\\p{M}\\p{N}\\p{P}\\p{S}\\p{Zs}]|[\\x{FFFD}\\x{034F}\\x{115F}\\x{1160}\\x{3164}\\x{FFA0}"
            + "\\x{180B}-\\x{180F}\\x{17B4}\\x{17B5}\\x{2800}\\x{FE00}-\\x{FE0F}\\x{E0100}-\\x{E01EF}]");

    private Ids() {
    }

    static String identity(String value, String label) {
        if (value != null && (value.startsWith("$cl:") || value.startsWith("$cls:"))) {
            throw new IllegalArgumentException(label + " must not start with $cl: or $cls:, which are reserved for cookieless visitors");
        }
        return text(value, label);
    }

    static String text(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " must be a non-empty string");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > 200 || !wellFormed(value) || INVALID.matcher(value).find()) {
            throw new IllegalArgumentException(label
                + " must be valid UTF-8, at most 200 bytes, without control or invisible characters");
        }
        return value;
    }

    static String messageId(String value) {
        if (value == null) {
            return UUID.randomUUID().toString();
        }
        if (value.isBlank() || value.length() > MAX_MESSAGE_ID_LENGTH) {
            throw new IllegalArgumentException("messageId must be 1 to 128 printable ASCII characters");
        }
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (c < ' ' || c > '~') {
                throw new IllegalArgumentException("messageId must be 1 to 128 printable ASCII characters");
            }
        }
        return value;
    }

    static boolean wellFormed(String value) {
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (Character.isHighSurrogate(c)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    return false;
                }
                index++;
            } else if (Character.isLowSurrogate(c)) {
                return false;
            }
        }
        return true;
    }
}
