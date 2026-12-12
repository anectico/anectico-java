package com.anectico;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

final class Json {
    private static final int MAX_DEPTH = 64;

    private Json() {
    }

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
        return out.toString();
    }

    static Object copy(Object value) {
        return parse(write(value));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> copyObject(Map<String, ?> value) {
        if (value == null) {
            return new LinkedHashMap<>();
        }
        return (Map<String, Object>) copy(value);
    }

    private static void write(StringBuilder out, Object value, Set<Object> path, int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("value is nested more than " + MAX_DEPTH + " levels deep");
        }
        if (value == null) {
            out.append("null");
        } else if (value instanceof String || value instanceof Character) {
            string(out, value.toString());
        } else if (value instanceof Boolean) {
            out.append(value);
        } else if (value instanceof Integer || value instanceof Long || value instanceof Short
            || value instanceof Byte || value instanceof BigInteger || value instanceof AtomicInteger
            || value instanceof AtomicLong) {
            out.append(value);
        } else if (value instanceof Double || value instanceof Float) {
            double number = ((Number) value).doubleValue();
            if (!Double.isFinite(number)) {
                throw new IllegalArgumentException("non-finite numbers are not JSON serializable");
            }
            out.append(number);
        } else if (value instanceof BigDecimal) {
            out.append(((BigDecimal) value).toString());
        } else if (value instanceof CharSequence || value instanceof UUID || value instanceof Instant
            || value instanceof LocalDate) {
            string(out, value.toString());
        } else if (value instanceof OffsetDateTime) {
            string(out, ((OffsetDateTime) value).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        } else if (value instanceof ZonedDateTime) {
            string(out, ((ZonedDateTime) value).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        } else if (value instanceof Map) {
            enter(path, value);
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!(entry.getKey() instanceof String)) {
                    throw new IllegalArgumentException("JSON object keys must be strings");
                }
                if (!first) {
                    out.append(',');
                }
                first = false;
                string(out, (String) entry.getKey());
                out.append(':');
                write(out, entry.getValue(), path, depth + 1);
            }
            out.append('}');
            path.remove(value);
        } else if (value instanceof Iterable) {
            enter(path, value);
            out.append('[');
            Iterator<?> iterator = ((Iterable<?>) value).iterator();
            boolean first = true;
            while (iterator.hasNext()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                write(out, iterator.next(), path, depth + 1);
            }
            out.append(']');
            path.remove(value);
        } else if (value.getClass().isArray()) {
            enter(path, value);
            out.append('[');
            int length = java.lang.reflect.Array.getLength(value);
            for (int index = 0; index < length; index++) {
                if (index > 0) {
                    out.append(',');
                }
                write(out, java.lang.reflect.Array.get(value, index), path, depth + 1);
            }
            out.append(']');
            path.remove(value);
        } else {
            throw new IllegalArgumentException(value.getClass().getName() + " is not JSON serializable");
        }
    }

    private static void enter(Set<Object> path, Object value) {
        if (!path.add(value)) {
            throw new IllegalArgumentException("value contains a reference cycle");
        }
    }

    static void string(StringBuilder out, String value) {
        out.append('"');
        int length = value.length();
        for (int index = 0; index < length; index++) {
            char c = value.charAt(index);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                case '\b':
                    out.append("\\b");
                    break;
                case '\f':
                    out.append("\\f");
                    break;
                default:
                    if (c < 0x20 || c == 0x7f) {
                        unicode(out, c);
                    } else if (Character.isHighSurrogate(c)) {
                        if (index + 1 < length && Character.isLowSurrogate(value.charAt(index + 1))) {
                            out.append(c).append(value.charAt(index + 1));
                            index++;
                        } else {
                            unicode(out, c);
                        }
                    } else if (Character.isLowSurrogate(c)) {
                        unicode(out, c);
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    private static void unicode(StringBuilder out, char c) {
        out.append(String.format("\\u%04x", (int) c));
    }

    static Object parse(byte[] raw) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw))
                .toString();
            return parse(text);
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("JSON is not valid UTF-8", exception);
        }
    }

    static Object parse(String text) {
        Parser parser = new Parser(text);
        parser.whitespace();
        Object value = parser.value(0);
        parser.whitespace();
        if (parser.position != text.length()) {
            throw new IllegalArgumentException("trailing content after JSON value");
        }
        return value;
    }

    private static final class Parser {
        private final String text;
        private int position;

        Parser(String text) {
            this.text = text;
        }

        void whitespace() {
            while (position < text.length()) {
                char c = text.charAt(position);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    position++;
                } else {
                    break;
                }
            }
        }

        Object value(int depth) {
            if (depth > 512) {
                throw new IllegalArgumentException("JSON is nested too deeply");
            }
            if (position >= text.length()) {
                throw new IllegalArgumentException("unexpected end of JSON");
            }
            char c = text.charAt(position);
            switch (c) {
                case '{':
                    return object(depth);
                case '[':
                    return array(depth);
                case '"':
                    return string();
                case 't':
                    literal("true");
                    return Boolean.TRUE;
                case 'f':
                    literal("false");
                    return Boolean.FALSE;
                case 'n':
                    literal("null");
                    return null;
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        return number();
                    }
                    throw new IllegalArgumentException("unexpected character in JSON at " + position);
            }
        }

        private void literal(String expected) {
            if (!text.startsWith(expected, position)) {
                throw new IllegalArgumentException("invalid JSON literal at " + position);
            }
            position += expected.length();
        }

        private Map<String, Object> object(int depth) {
            position++;
            Map<String, Object> result = new LinkedHashMap<>();
            whitespace();
            if (peek() == '}') {
                position++;
                return result;
            }
            while (true) {
                whitespace();
                if (peek() != '"') {
                    throw new IllegalArgumentException("expected a JSON object key at " + position);
                }
                String key = string();
                whitespace();
                expect(':');
                whitespace();
                Object value = value(depth + 1);
                if (result.containsKey(key)) {
                    throw new IllegalArgumentException("duplicate JSON object key");
                }
                result.put(key, value);
                whitespace();
                char c = next();
                if (c == '}') {
                    return result;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("expected , or } in JSON object");
                }
            }
        }

        private List<Object> array(int depth) {
            position++;
            List<Object> result = new ArrayList<>();
            whitespace();
            if (peek() == ']') {
                position++;
                return result;
            }
            while (true) {
                whitespace();
                result.add(value(depth + 1));
                whitespace();
                char c = next();
                if (c == ']') {
                    return result;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("expected , or ] in JSON array");
                }
            }
        }

        private String string() {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (true) {
                char c = next();
                if (c == '"') {
                    return out.toString();
                }
                if (c < 0x20) {
                    throw new IllegalArgumentException("control character in JSON string");
                }
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                char escape = next();
                switch (escape) {
                    case '"':
                    case '\\':
                    case '/':
                        out.append(escape);
                        break;
                    case 'b':
                        out.append('\b');
                        break;
                    case 'f':
                        out.append('\f');
                        break;
                    case 'n':
                        out.append('\n');
                        break;
                    case 'r':
                        out.append('\r');
                        break;
                    case 't':
                        out.append('\t');
                        break;
                    case 'u':
                        if (position + 4 > text.length()) {
                            throw new IllegalArgumentException("truncated JSON unicode escape");
                        }
                        String hex = text.substring(position, position + 4);
                        for (int index = 0; index < 4; index++) {
                            if (Character.digit(hex.charAt(index), 16) < 0) {
                                throw new IllegalArgumentException("invalid JSON unicode escape");
                            }
                        }
                        out.append((char) Integer.parseInt(hex, 16));
                        position += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("invalid JSON escape");
                }
            }
        }

        private Object number() {
            int start = position;
            if (peek() == '-') {
                position++;
            }
            if (peek() == '0') {
                position++;
            } else if (peek() >= '1' && peek() <= '9') {
                while (Character.isDigit(peek()) && peek() < 128) {
                    position++;
                }
            } else {
                throw new IllegalArgumentException("invalid JSON number");
            }
            boolean integral = true;
            if (peek() == '.') {
                integral = false;
                position++;
                digits();
            }
            if (peek() == 'e' || peek() == 'E') {
                integral = false;
                position++;
                if (peek() == '+' || peek() == '-') {
                    position++;
                }
                digits();
            }
            String literal = text.substring(start, position);
            if (integral) {
                BigInteger value = new BigInteger(literal);
                if (value.bitLength() < 64) {
                    return value.longValue();
                }
                return value;
            }
            return Double.parseDouble(literal);
        }

        private void digits() {
            if (!(peek() >= '0' && peek() <= '9')) {
                throw new IllegalArgumentException("invalid JSON number");
            }
            while (peek() >= '0' && peek() <= '9') {
                position++;
            }
        }

        private char peek() {
            return position < text.length() ? text.charAt(position) : '\0';
        }

        private char next() {
            if (position >= text.length()) {
                throw new IllegalArgumentException("unexpected end of JSON");
            }
            return text.charAt(position++);
        }

        private void expect(char expected) {
            if (next() != expected) {
                throw new IllegalArgumentException("expected " + expected + " in JSON");
            }
        }
    }
}
