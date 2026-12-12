package com.anectico;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class LocalEvaluation {
    private static final long MAX_BUCKET = 0xFFFFFFFFFFFFFFFL;
    private static final double MAX_SAFE_INTEGER = 9007199254740991.0;
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?");
    private static final Set<String> OPERATORS = Set.of(
        "exact", "is_not", "in", "not_in", "icontains", "gt", "lt", "is_set", "is_not_set", "in_cohort");

    record Result(Object value, Object payload, String reason, String error) {
    }

    private LocalEvaluation() {
    }

    static Result evaluate(Map<?, ?> flag, String distinctId, Map<String, Object> properties) {
        String key = String.valueOf(flag.get("key"));
        Object filters = flag.get("filters");
        List<?> groups = filters instanceof Map && ((Map<?, ?>) filters).get("groups") instanceof List
            ? (List<?>) ((Map<?, ?>) filters).get("groups") : List.of();
        for (Object rawGroup : groups) {
            Map<?, ?> group = (Map<?, ?>) rawGroup;
            String error = groupError(group, properties);
            if (error != null) {
                return new Result(null, null, "evaluation_error", error);
            }
            if (!matchGroup(key, distinctId, group, properties)) {
                continue;
            }
            if (!Boolean.TRUE.equals(flag.get("is_multivariate"))) {
                return new Result(Boolean.TRUE, copy(flag.get("default_payload")), "matched", null);
            }
            List<?> variants = flag.get("variants") instanceof List ? (List<?>) flag.get("variants") : List.of();
            Object pinned = group.get("variant");
            String variantKey = pinned instanceof String && !((String) pinned).isEmpty()
                ? (String) pinned : chooseVariant(key, distinctId, variants);
            for (Object rawVariant : variants) {
                Map<?, ?> variant = (Map<?, ?>) rawVariant;
                if (variantKey.equals(variant.get("key"))) {
                    return new Result(variant.get("key"), copy(variant.get("payload")), "matched", null);
                }
            }
            return new Result(null, null, "evaluation_error", "invalid_variant");
        }
        return new Result(flag.get("default_value"), copy(flag.get("default_payload")), "default", null);
    }

    private static Object copy(Object value) {
        return value == null ? null : Json.copy(value);
    }

    private static String groupError(Map<?, ?> group, Map<String, Object> properties) {
        Object bucketBy = group.get("bucket_by_group_type");
        if (bucketBy != null && !Boolean.FALSE.equals(bucketBy) && !"".equals(bucketBy)) {
            return "unsupported_target:group";
        }
        for (Object rawCondition : conditions(group)) {
            Map<?, ?> condition = (Map<?, ?>) rawCondition;
            Object rawType = condition.get("type");
            String type = rawType == null || "".equals(rawType) ? "person" : String.valueOf(rawType);
            String operator = String.valueOf(condition.get("operator"));
            if (!OPERATORS.contains(operator)) {
                return "unsupported_operator:" + operator;
            }
            if (type.equals("cohort") || operator.equals("in_cohort")) {
                return "unsupported_target:cohort";
            }
            if (type.equals("group")) {
                return "unsupported_target:group";
            }
            if (!type.equals("person")) {
                return "unsupported_target:" + type;
            }
            String operand = operandError(condition, properties);
            if (operand != null) {
                return operand;
            }
        }
        return null;
    }

    private static List<?> conditions(Map<?, ?> group) {
        Object value = group.get("properties");
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static boolean matchGroup(String flagKey, String distinctId, Map<?, ?> group,
                                      Map<String, Object> properties) {
        for (Object rawCondition : conditions(group)) {
            Map<?, ?> condition = (Map<?, ?>) rawCondition;
            String key = String.valueOf(condition.get("key"));
            if (!matchValue(String.valueOf(condition.get("operator")), properties.get(key), properties.containsKey(key),
                condition.get("value"))) {
                return false;
            }
        }
        Object rollout = group.get("rollout_percentage");
        double percentage = rollout instanceof Number ? ((Number) rollout).doubleValue() : 100.0;
        return percentage >= 100 || bucket(flagKey, distinctId, "") < percentage / 100;
    }

    static boolean matchValue(String operator, Object actual, boolean present, Object expected) {
        switch (operator) {
            case "is_set":
                return present;
            case "is_not_set":
                return !present;
            case "is_not":
                return !present || !scalar(actual).equals(scalar(expected));
            case "not_in":
                return !present || !inList(actual, expected);
            default:
                break;
        }
        if (!present) {
            return false;
        }
        switch (operator) {
            case "exact":
                return scalar(actual).equals(scalar(expected));
            case "in":
                return inList(actual, expected);
            case "icontains":
                return asciiFold(scalar(actual)).contains(asciiFold(scalar(expected)));
            case "gt":
            case "lt":
                Double left = finiteNumber(actual);
                Double right = finiteNumber(expected);
                if (left == null || right == null) {
                    return false;
                }
                return operator.equals("gt") ? left > right : left < right;
            default:
                return false;
        }
    }

    static String chooseVariant(String flagKey, String distinctId, List<?> variants) {
        if (variants.isEmpty()) {
            return "";
        }
        double value = bucket(flagKey, distinctId, "variant");
        double cumulative = 0.0;
        for (Object raw : variants) {
            Map<?, ?> variant = (Map<?, ?>) raw;
            cumulative += ((Number) variant.get("rollout_percentage")).doubleValue() / 100;
            if (value < cumulative) {
                return String.valueOf(variant.get("key"));
            }
        }
        return String.valueOf(((Map<?, ?>) variants.get(variants.size() - 1)).get("key"));
    }

    static double bucket(String flagKey, String distinctId, String salt) {
        String input = salt.isEmpty() ? flagKey + "." + distinctId : flagKey + "." + distinctId + "." + salt;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte item : digest) {
                hex.append(String.format("%02x", item));
            }
            return (double) Long.parseLong(hex.substring(0, 15), 16) / (double) MAX_BUCKET;
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-1 is unavailable", exception);
        }
    }

    private static boolean inList(Object actual, Object expected) {
        if (!(expected instanceof List)) {
            return false;
        }
        String wanted = scalar(actual);
        for (Object item : (List<?>) expected) {
            if (wanted.equals(scalar(item))) {
                return true;
            }
        }
        return false;
    }

    static String scalar(Object value) {
        if (value == null) {
            return "<nil>";
        }
        if (value instanceof Boolean) {
            return (Boolean) value ? "true" : "false";
        }
        if (value instanceof Long || value instanceof Integer || value instanceof BigInteger
            || value instanceof Short || value instanceof Byte) {
            return value.toString();
        }
        if (value instanceof Double || value instanceof Float) {
            return canonicalNumber(((Number) value).doubleValue());
        }
        return String.valueOf(value);
    }

    static String canonicalNumber(double value) {
        if (!Double.isFinite(value)) {
            return "";
        }
        if (value == 0) {
            return "0";
        }
        BigDecimal exact = new BigDecimal(value);
        for (int precision = 1; precision <= 17; precision++) {
            BigDecimal rounded = exact.round(new MathContext(precision, RoundingMode.HALF_EVEN));
            if (rounded.doubleValue() == value) {
                return rounded.stripTrailingZeros().toPlainString();
            }
        }
        return exact.stripTrailingZeros().toPlainString();
    }

    private static Double finiteNumber(Object value) {
        if (value instanceof Boolean || !(value instanceof Number || value instanceof String)) {
            return null;
        }
        String text = value instanceof Double || value instanceof Float
            ? Double.toString(((Number) value).doubleValue()) : value.toString().strip();
        if (!DECIMAL.matcher(text).matches()) {
            return null;
        }
        double parsed;
        try {
            parsed = Double.parseDouble(text);
        } catch (NumberFormatException exception) {
            return null;
        }
        return Double.isFinite(parsed) && Math.abs(parsed) <= MAX_SAFE_INTEGER ? parsed : null;
    }

    private static String asciiFold(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return out.toString();
    }

    private static boolean unsafeNumber(Object value) {
        if (value instanceof Boolean) {
            return false;
        }
        if (value instanceof Long) {
            return Math.abs((double) (Long) value) > MAX_SAFE_INTEGER;
        }
        if (value instanceof BigInteger) {
            return ((BigInteger) value).abs().compareTo(BigInteger.valueOf(9007199254740991L)) > 0;
        }
        if (value instanceof Double) {
            double number = (Double) value;
            return !Double.isFinite(number) || Math.abs(number) > MAX_SAFE_INTEGER;
        }
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                if (unsafeNumber(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean unsafeNumericString(Object value) {
        if (!(value instanceof String) || !DECIMAL.matcher(((String) value).strip()).matches()) {
            return false;
        }
        try {
            double parsed = Double.parseDouble(((String) value).strip());
            return !Double.isFinite(parsed) || Math.abs(parsed) > MAX_SAFE_INTEGER;
        } catch (NumberFormatException exception) {
            return true;
        }
    }

    private static boolean structured(Object value) {
        return value instanceof Map || value instanceof List;
    }

    private static String operandError(Map<?, ?> condition, Map<String, Object> properties) {
        String key = String.valueOf(condition.get("key"));
        boolean present = properties.containsKey(key);
        Object actual = properties.get(key);
        Object expected = condition.get("value");
        String operator = String.valueOf(condition.get("operator"));
        boolean scalarOperator = operator.equals("exact") || operator.equals("is_not") || operator.equals("icontains");
        boolean listOperator = operator.equals("in") || operator.equals("not_in");
        boolean orderOperator = operator.equals("gt") || operator.equals("lt");
        if ((scalarOperator || orderOperator) && (structured(expected) || (present && structured(actual)))) {
            return "unsupported_operand:structured";
        }
        if (listOperator) {
            if (!(expected instanceof List) || (present && structured(actual))) {
                return "unsupported_operand:structured";
            }
            for (Object item : (List<?>) expected) {
                if (structured(item)) {
                    return "unsupported_operand:structured";
                }
            }
        }
        if ((scalarOperator || listOperator || orderOperator)
            && (unsafeNumber(expected) || (present && unsafeNumber(actual)))) {
            return "unsupported_operand:number";
        }
        if (orderOperator && (unsafeNumericString(expected) || (present && unsafeNumericString(actual)))) {
            return "unsupported_operand:number";
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> validateSnapshot(Object raw, String projectId) {
        if (!(raw instanceof Map)) {
            throw new FlagsException("local evaluation: snapshot must be an object");
        }
        Map<String, Object> candidate = (Map<String, Object>) Json.copy(raw);
        Object schema = candidate.get("schema_version");
        if (!(schema instanceof Long) || (Long) schema != 1L) {
            throw new FlagsException("local evaluation: unsupported schema version");
        }
        if (!projectId.equals(candidate.get("project_id"))) {
            throw new FlagsException("local evaluation: project mismatch");
        }
        Object version = candidate.get("snapshot_version");
        if (!(version instanceof String) || ((String) version).isEmpty()) {
            throw new FlagsException("local evaluation: snapshot version is required");
        }
        if (!version.equals(candidate.get("etag"))) {
            throw new FlagsException("local evaluation: invalid snapshot ETag");
        }
        Object maxAge = candidate.get("max_age_seconds");
        if (!(maxAge instanceof Long) || (Long) maxAge <= 0) {
            throw new FlagsException("local evaluation: invalid max age");
        }
        if (candidate.containsKey("flags") && candidate.get("flags") == null) {
            candidate.put("flags", new ArrayList<>());
        }
        if (candidate.containsKey("feature_flag_versions") && candidate.get("feature_flag_versions") == null) {
            candidate.put("feature_flag_versions", new LinkedHashMap<>());
        }
        Object flags = candidate.get("flags");
        if (!(flags instanceof List)) {
            throw new FlagsException("local evaluation: flags must be an array");
        }
        Set<String> seen = new HashSet<>();
        for (Object flag : (List<?>) flags) {
            validateFlag(flag, projectId, seen);
        }
        return candidate;
    }

    @SuppressWarnings("unchecked")
    private static void validateFlag(Object raw, String projectId, Set<String> seen) {
        if (!(raw instanceof Map)) {
            throw new FlagsException("local evaluation: invalid flag");
        }
        Map<String, Object> flag = (Map<String, Object>) raw;
        Object key = flag.get("key");
        if (!(key instanceof String) || ((String) key).isEmpty() || seen.contains(key)) {
            throw new FlagsException("local evaluation: invalid or duplicate flag key");
        }
        if (flag.containsKey("project_id") && !projectId.equals(flag.get("project_id"))) {
            throw new FlagsException("local evaluation: flag project mismatch");
        }
        seen.add((String) key);
        if (flag.containsKey("variants") && flag.get("variants") == null) {
            flag.put("variants", new ArrayList<>());
        }
        if (flag.containsKey("filters") && flag.get("filters") == null) {
            flag.put("filters", new LinkedHashMap<>());
        }
        Object filters = flag.containsKey("filters") ? flag.get("filters") : new LinkedHashMap<>();
        if (filters instanceof Map && ((Map<?, ?>) filters).containsKey("groups")
            && ((Map<?, ?>) filters).get("groups") == null) {
            ((Map<String, Object>) filters).put("groups", new ArrayList<>());
        }
        if (!Boolean.TRUE.equals(flag.get("active")) || !(flag.get("is_multivariate") instanceof Boolean)) {
            throw new FlagsException("local evaluation: invalid active flag");
        }
        Object variants = flag.containsKey("variants") ? flag.get("variants") : new ArrayList<>();
        if (!(variants instanceof List)) {
            throw new FlagsException("local evaluation: invalid variants");
        }
        if ((Boolean) flag.get("is_multivariate")) {
            Object defaultValue = flag.get("default_value");
            if (!(defaultValue instanceof String)) {
                throw new FlagsException("local evaluation: invalid multivariate default");
            }
            Set<String> keys = new HashSet<>();
            double total = 0;
            for (Object rawVariant : (List<?>) variants) {
                if (!(rawVariant instanceof Map)) {
                    throw new FlagsException("local evaluation: invalid variant");
                }
                Map<?, ?> variant = (Map<?, ?>) rawVariant;
                Object variantKey = variant.get("key");
                Object percentage = variant.get("rollout_percentage");
                if (!(variantKey instanceof String) || ((String) variantKey).isEmpty() || keys.contains(variantKey)
                    || !percentage(percentage)) {
                    throw new FlagsException("local evaluation: invalid variant");
                }
                keys.add((String) variantKey);
                total += ((Number) percentage).doubleValue();
            }
            if (Math.abs(total - 100) > 0.0001 || !keys.contains(defaultValue)) {
                throw new FlagsException("local evaluation: invalid variant allocation");
            }
        } else if (flag.containsKey("default_value") && !(flag.get("default_value") instanceof Boolean)) {
            throw new FlagsException("local evaluation: invalid boolean default");
        }
        if (!(filters instanceof Map)) {
            throw new FlagsException("local evaluation: invalid filters");
        }
        Object groups = ((Map<?, ?>) filters).containsKey("groups") ? ((Map<?, ?>) filters).get("groups")
            : new ArrayList<>();
        if (!(groups instanceof List)) {
            throw new FlagsException("local evaluation: invalid filters");
        }
        for (Object group : (List<?>) groups) {
            validateGroup(group);
        }
    }

    private static boolean percentage(Object value) {
        if (!(value instanceof Long || value instanceof Double || value instanceof BigInteger)) {
            return false;
        }
        double number = ((Number) value).doubleValue();
        return Double.isFinite(number) && number >= 0 && number <= 100;
    }

    @SuppressWarnings("unchecked")
    private static void validateGroup(Object raw) {
        if (raw instanceof Map && ((Map<?, ?>) raw).containsKey("properties") && ((Map<?, ?>) raw).get("properties") == null) {
            ((Map<String, Object>) raw).put("properties", new ArrayList<>());
        }
        if (!(raw instanceof Map) || !(((Map<?, ?>) raw).get("properties") instanceof List)) {
            throw new FlagsException("local evaluation: invalid filter group");
        }
        Map<?, ?> group = (Map<?, ?>) raw;
        Object rollout = group.get("rollout_percentage");
        if (rollout != null && !percentage(rollout)) {
            throw new FlagsException("local evaluation: invalid rollout percentage");
        }
        for (Object rawCondition : (List<?>) group.get("properties")) {
            if (!(rawCondition instanceof Map)) {
                throw new FlagsException("local evaluation: invalid condition");
            }
            Map<?, ?> condition = (Map<?, ?>) rawCondition;
            Object key = condition.get("key");
            Object operator = condition.get("operator");
            Object type = condition.containsKey("type") ? condition.get("type") : "";
            if (!(key instanceof String) || ((String) key).isEmpty() || !(operator instanceof String)
                || ((String) operator).isEmpty()
                || !(type instanceof String && Set.of("", "person", "cohort", "group").contains(type))) {
                throw new FlagsException("local evaluation: invalid condition");
            }
        }
    }

    static String quoteEtag(String value) {
        if (!validEtag(value)) {
            throw new FlagsException("local evaluation: invalid ETag");
        }
        return "\"" + value + "\"";
    }

    static String strongEtag(String value) {
        if (value == null) {
            return null;
        }
        String candidate = value.strip();
        if (candidate.startsWith("W/") || candidate.length() < 2 || !candidate.startsWith("\"")
            || !candidate.endsWith("\"")) {
            return null;
        }
        String opaque = candidate.substring(1, candidate.length() - 1);
        return validEtag(opaque) ? opaque : null;
    }

    private static boolean validEtag(String value) {
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (c <= 0x20 || c > 0xFF || c == 0x7F || c == '"' || c == '\\') {
                return false;
            }
        }
        return true;
    }
}
