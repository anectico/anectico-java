package com.anectico;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LogSanitizer {
    static final String REDACTED = "[REDACTED]";
    static final int MAX_ATTRIBUTES = 64;
    static final int MAX_KEY_LENGTH = 128;
    static final int MAX_STRING_LENGTH = 4096;
    static final int MAX_STRUCTURED_DEPTH = 6;
    static final int MAX_STRUCTURED_ITEMS = 64;
    static final int MAX_REDACTION_FIELDS = 64;
    private static final Set<String> DEFAULT_FIELDS = Set.of(
        "password", "passwd", "pwd", "authorization", "auth", "bearer", "token", "tokens", "access_token",
        "id_token", "refresh_token", "api_token", "api_key", "apikey", "x_api_key", "cookie", "cookies",
        "set_cookie", "secret", "client_secret", "private_key", "bank_account", "bank_account_number",
        "account_number", "routing_number", "iban", "swift", "bic", "card", "card_number", "cardnumber", "cvv",
        "cvc", "ssn", "pin");
    private static final Pattern AUTH_SCHEME = Pattern.compile("(?i)\\b(?:bearer|basic)\\s+[a-z0-9._~+/=-]+");
    private static final Pattern JWT = Pattern.compile(
        "\\beyJ[a-zA-Z0-9_-]{8,}\\.[a-zA-Z0-9_-]{8,}(?:\\.[a-zA-Z0-9_-]{8,})?\\b");
    private static final Pattern CREDENTIAL_URL = Pattern.compile(
        "(?i)\\b(?:postgres(?:ql)?|mysql|redis)://[^\\s/:]+:[^@\\s]+@");
    private static final Pattern IBAN = Pattern.compile("(?i)\\b[A-Z]{2}\\d{2}[A-Z0-9]{11,30}\\b");
    private static final Pattern CARD = Pattern.compile("\\b(?:\\d{4}[-\\s]?){3}\\d{1,7}\\b");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final Pattern PATH = Pattern.compile("[./\\[\\]]+");

    private final Set<String> fields;
    private final Pattern quoted;
    private final Pattern unquoted;

    LogSanitizer(List<String> additional) {
        Set<String> all = new HashSet<>(DEFAULT_FIELDS);
        int count = 0;
        for (String field : additional) {
            if (count++ >= MAX_REDACTION_FIELDS) {
                break;
            }
            String normalized = normalize(field);
            if (!normalized.isEmpty()) {
                all.add(normalized);
            }
        }
        this.fields = Set.copyOf(all);
        List<String> sorted = new ArrayList<>(all);
        sorted.sort(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
        List<String> variants = new ArrayList<>();
        for (String field : sorted) {
            variants.add(Pattern.quote(field).replace("_", "\\E[\\s_.-]*\\Q"));
        }
        String prefix = "(?<prefix>(?<![\\w])['\"]?(?:" + String.join("|", variants) + ")['\"]?\\s*[:=]\\s*)";
        this.quoted = Pattern.compile(prefix + "(?<quote>['\"])(?<value>[^\\r\\n]*?)\\k<quote>",
            Pattern.CASE_INSENSITIVE);
        this.unquoted = Pattern.compile(prefix + "(?!['\"])(?<value>[^\\s,;}&]+)", Pattern.CASE_INSENSITIVE);
    }

    static String normalize(String value) {
        String normalized = NON_ALNUM.matcher(value.toLowerCase(Locale.ROOT)).replaceAll("_");
        int start = 0;
        int end = normalized.length();
        while (start < end && normalized.charAt(start) == '_') {
            start++;
        }
        while (end > start && normalized.charAt(end - 1) == '_') {
            end--;
        }
        normalized = normalized.substring(start, end);
        return normalized.length() > MAX_KEY_LENGTH ? normalized.substring(0, MAX_KEY_LENGTH) : normalized;
    }

    boolean sensitive(String key) {
        if (fields.contains(normalize(key))) {
            return true;
        }
        String[] parts = PATH.split(key);
        for (int index = parts.length - 1; index >= 0; index--) {
            if (!parts[index].isEmpty()) {
                return fields.contains(normalize(parts[index]));
            }
        }
        return false;
    }

    String text(String value) {
        String sanitized = AUTH_SCHEME.matcher(value).replaceAll(REDACTED);
        Matcher matcher = quoted.matcher(sanitized);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String replacement = matcher.group("prefix") + matcher.group("quote") + REDACTED + matcher.group("quote");
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        matcher = unquoted.matcher(out.toString());
        out = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group("prefix") + REDACTED));
        }
        matcher.appendTail(out);
        sanitized = JWT.matcher(out.toString()).replaceAll(REDACTED);
        sanitized = CREDENTIAL_URL.matcher(sanitized).replaceAll(REDACTED);
        sanitized = replaceIf(IBAN, sanitized, LogSanitizer::ibanChecksum);
        sanitized = replaceIf(CARD, sanitized, LogSanitizer::luhn);
        return bounded(sanitized, MAX_STRING_LENGTH);
    }

    private interface Check {
        boolean test(String value);
    }

    private static String replaceIf(Pattern pattern, String value, Check check) {
        Matcher matcher = pattern.matcher(value);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String match = matcher.group();
            matcher.appendReplacement(out, Matcher.quoteReplacement(check.test(match) ? REDACTED : match));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    static boolean luhn(String value) {
        StringBuilder digits = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (c >= '0' && c <= '9') {
                digits.append(c);
            }
        }
        if (digits.length() < 13 || digits.length() > 19) {
            return false;
        }
        int total = 0;
        boolean twice = false;
        for (int index = digits.length() - 1; index >= 0; index--) {
            int number = digits.charAt(index) - '0';
            if (twice) {
                number *= 2;
                if (number > 9) {
                    number -= 9;
                }
            }
            total += number;
            twice = !twice;
        }
        return total % 10 == 0;
    }

    static boolean ibanChecksum(String value) {
        StringBuilder compact = new StringBuilder();
        for (char c : value.toUpperCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                compact.append(c);
            }
        }
        if (compact.length() < 15 || compact.length() > 34) {
            return false;
        }
        String rearranged = compact.substring(4) + compact.substring(0, 4);
        int remainder = 0;
        for (char c : rearranged.toCharArray()) {
            String digits;
            if (c >= '0' && c <= '9') {
                digits = String.valueOf(c);
            } else if (c >= 'A' && c <= 'Z') {
                digits = String.valueOf(c - 'A' + 10);
            } else {
                return false;
            }
            for (char digit : digits.toCharArray()) {
                remainder = (remainder * 10 + (digit - '0')) % 97;
            }
        }
        return remainder == 1;
    }

    static String bounded(String value, int limit) {
        if (value.length() <= limit) {
            return value;
        }
        String marker = "…[truncated]";
        return value.substring(0, limit - marker.length()) + marker;
    }

    Map<String, Object> attributes(Map<String, ?> attributes) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (attributes == null) {
            return result;
        }
        int count = 0;
        for (Map.Entry<String, ?> entry : attributes.entrySet()) {
            if (count++ >= MAX_ATTRIBUTES) {
                break;
            }
            String key = bounded(String.valueOf(entry.getKey()), MAX_KEY_LENGTH);
            if (normalize(key).isEmpty() || key.startsWith("_")) {
                continue;
            }
            if (sensitive(key)) {
                result.put(key, REDACTED);
                continue;
            }
            Object converted = value(entry.getValue());
            if (converted != null) {
                result.put(key, converted);
            }
        }
        return result;
    }

    private Object value(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String) {
            return text((String) value);
        }
        if (value instanceof Boolean || value instanceof Long || value instanceof Double) {
            return value;
        }
        if (value instanceof Integer || value instanceof Short || value instanceof Byte) {
            return ((Number) value).longValue();
        }
        if (value instanceof Float) {
            double number = ((Float) value).doubleValue();
            return Double.isFinite(number) ? number : String.valueOf(number);
        }
        if (value instanceof Map || value instanceof Collection || value.getClass().isArray()) {
            Object tree = tree(value, 0);
            String json;
            try {
                json = Json.write(tree);
            } catch (IllegalArgumentException exception) {
                return "<" + value.getClass().getSimpleName() + ">";
            }
            if (json.length() <= MAX_STRING_LENGTH) {
                return json;
            }
            int preview = MAX_STRING_LENGTH / 2;
            while (preview > 0) {
                Map<String, Object> truncated = new TreeMap<>();
                truncated.put("_anectico_truncated", true);
                truncated.put("preview", json.substring(0, preview));
                String bounded = Json.write(truncated);
                if (bounded.length() <= MAX_STRING_LENGTH) {
                    return bounded;
                }
                preview /= 2;
            }
            return "{\"_anectico_truncated\":true}";
        }
        return text(String.valueOf(value));
    }

    private Object tree(Object value, int depth) {
        if (depth >= MAX_STRUCTURED_DEPTH) {
            return "<max_depth>";
        }
        if (value instanceof Map) {
            Map<String, Object> result = new TreeMap<>();
            int count = 0;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (count++ >= MAX_STRUCTURED_ITEMS) {
                    break;
                }
                String key = String.valueOf(entry.getKey());
                result.put(key, sensitive(key) ? REDACTED : tree(entry.getValue(), depth + 1));
            }
            return result;
        }
        if (value instanceof Collection || (value != null && value.getClass().isArray())) {
            List<Object> result = new ArrayList<>();
            Iterable<?> items = value instanceof Collection ? (Collection<?>) value : arrayList(value);
            for (Object item : items) {
                if (result.size() >= MAX_STRUCTURED_ITEMS) {
                    break;
                }
                result.add(tree(item, depth + 1));
            }
            return result;
        }
        if (value instanceof String) {
            return text((String) value);
        }
        if (value == null || value instanceof Boolean || value instanceof Number) {
            if (value instanceof Double && !Double.isFinite((Double) value)) {
                return String.valueOf(value);
            }
            return value;
        }
        return text(String.valueOf(value));
    }

    private static List<Object> arrayList(Object array) {
        int length = java.lang.reflect.Array.getLength(array);
        List<Object> result = new ArrayList<>(length);
        for (int index = 0; index < length; index++) {
            result.add(java.lang.reflect.Array.get(array, index));
        }
        return result;
    }
}
