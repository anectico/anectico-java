package com.anectico;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class CaptureReceipt {
    static final int MAX_RECEIPT_BYTES = 64 << 10;

    record Item(int index, EventOutcomeKind outcome, String reason, String field, String rule) {
        Item(int index, EventOutcomeKind outcome, String reason) {
            this(index, outcome, reason, "", "");
        }
    }

    private static final String RULE_PREFIX = "CAPTURE_REFUSAL_RULE_";

    final int delivered;
    final List<String> rejected;
    final List<Integer> retryIndices;
    final List<Item> items;

    private CaptureReceipt(int delivered, List<String> rejected, List<Integer> retryIndices, List<Item> items) {
        this.delivered = delivered;
        this.rejected = Collections.unmodifiableList(rejected);
        this.retryIndices = Collections.unmodifiableList(retryIndices);
        this.items = Collections.unmodifiableList(items);
    }

    static CaptureReceipt decode(byte[] raw, int status, List<ProductQueue.Event> events) {
        if (raw == null || raw.length > MAX_RECEIPT_BYTES) {
            throw new IllegalArgumentException("invalid capture response bytes");
        }
        Object parsed = Json.parse(raw);
        boolean failure = parsed instanceof Map && ((Map<?, ?>) parsed).containsKey("failure");
        Map<?, ?> value = object(parsed, Set.of("version", "request_id", failure ? "failure" : "batch"));
        if (failure && value.containsKey("batch")) {
            throw new IllegalArgumentException("invalid capture object");
        }
        if (integer(value.get("version")) != 1 || events.isEmpty() || events.size() > 100) {
            throw new IllegalArgumentException("invalid capture version or input count");
        }
        Object requestId = value.get("request_id");
        if (!(requestId instanceof String)) {
            throw new IllegalArgumentException("invalid capture request ID");
        }
        UUID uuid;
        try {
            uuid = UUID.fromString((String) requestId);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("invalid capture request ID");
        }
        if ((uuid.getMostSignificantBits() == 0 && uuid.getLeastSignificantBits() == 0)
            || !uuid.toString().equals(requestId)) {
            throw new IllegalArgumentException("invalid capture request ID");
        }
        if (failure) {
            return decodeFailure(value.get("failure"), status, events.size());
        }
        Map<?, ?> batch = object(value.get("batch"), Set.of("received", "queued", "rejected", "unknown", "items"));
        if (status != 200 || integer(batch.get("received")) != events.size()) {
            throw new IllegalArgumentException("invalid capture count or status");
        }
        Object rawItems = batch.get("items");
        if (!(rawItems instanceof List) || ((List<?>) rawItems).size() != events.size()) {
            throw new IllegalArgumentException("invalid capture item count");
        }
        List<?> itemList = (List<?>) rawItems;
        int delivered = 0;
        List<String> rejected = new ArrayList<>();
        List<Integer> retry = new ArrayList<>();
        List<Item> outcomes = new ArrayList<>();
        for (int index = 0; index < itemList.size(); index++) {
            Map<?, ?> item = object(itemList.get(index), Set.of("index", "delivery", "code", "retry"));
            if (integer(item.get("index")) != index) {
                throw new IllegalArgumentException("invalid capture index");
            }
            String field = optionalText(item, "field");
            String rule = optionalText(item, "rule");
            Object delivery = item.get("delivery");
            Object code = item.get("code");
            Object retryInstruction = item.get("retry");
            if ("CAPTURE_DELIVERY_QUEUED".equals(delivery)) {
                if (!"CAPTURE_FAILURE_CODE_UNSPECIFIED".equals(code) || !"CAPTURE_RETRY_NONE".equals(retryInstruction)) {
                    throw new IllegalArgumentException("invalid queued evidence");
                }
                delivered++;
                outcomes.add(new Item(index, EventOutcomeKind.QUEUED, ""));
            } else if ("CAPTURE_DELIVERY_REJECTED".equals(delivery)) {
                if (!"CAPTURE_RETRY_AFTER_CHANGE".equals(retryInstruction)) {
                    throw new IllegalArgumentException("invalid refusal retry instruction");
                }
                String reason;
                if ("CAPTURE_FAILURE_CODE_INVALID_EVENT".equals(code)) {
                    reason = DeliveryErrorReason.INVALID_EVENT;
                } else if ("CAPTURE_FAILURE_CODE_QUOTA_EXCEEDED".equals(code)) {
                    String name = events.get(index).name;
                    if (name.equals("identify") || name.equals("$groupidentify")) {
                        throw new IllegalArgumentException("identity control cannot be quota-rejected");
                    }
                    reason = DeliveryErrorReason.QUOTA_EXCEEDED;
                } else {
                    throw new IllegalArgumentException("invalid refusal code");
                }
                rejected.add(reason);
                boolean invalidEvent = DeliveryErrorReason.INVALID_EVENT.equals(reason);
                outcomes.add(new Item(
                    index, EventOutcomeKind.REJECTED, reason, invalidEvent ? field : "", invalidEvent ? refusalRule(rule) : ""));
            } else if ("CAPTURE_DELIVERY_UNKNOWN".equals(delivery)) {
                if (!"CAPTURE_FAILURE_CODE_PUBLISH_UNCERTAIN".equals(code)
                    || !"CAPTURE_RETRY_SAME_MESSAGE_ID".equals(retryInstruction)
                    || events.get(index).messageId.isEmpty()) {
                    throw new IllegalArgumentException("invalid uncertainty evidence");
                }
                retry.add(index);
            } else {
                throw new IllegalArgumentException("invalid capture outcome");
            }
        }
        if (integer(batch.get("queued")) != delivered || integer(batch.get("rejected")) != rejected.size()
            || integer(batch.get("unknown")) != retry.size()) {
            throw new IllegalArgumentException("inconsistent capture totals");
        }
        return new CaptureReceipt(delivered, rejected, retry, outcomes);
    }

    private static CaptureReceipt decodeFailure(Object raw, int status, int count) {
        Map<?, ?> failure = object(raw, Set.of("code", "retry"));
        Object code = failure.get("code");
        int expected;
        String reason;
        if ("CAPTURE_FAILURE_CODE_INVALID_REQUEST".equals(code)) {
            expected = 400;
            reason = DeliveryErrorReason.BAD_REQUEST;
        } else if ("CAPTURE_FAILURE_CODE_UNAUTHENTICATED".equals(code)) {
            expected = 401;
            reason = DeliveryErrorReason.UNAUTHORIZED;
        } else if ("CAPTURE_FAILURE_CODE_FORBIDDEN".equals(code)
            || "CAPTURE_FAILURE_CODE_PROXY_SIGNATURE_INVALID".equals(code)
            || "CAPTURE_FAILURE_CODE_PROXY_SIGNATURE_STALE".equals(code)) {
            expected = 403;
            reason = DeliveryErrorReason.FORBIDDEN;
        } else if ("CAPTURE_FAILURE_CODE_TOO_LARGE".equals(code)) {
            expected = 413;
            reason = DeliveryErrorReason.PAYLOAD_TOO_LARGE;
        } else if ("CAPTURE_FAILURE_CODE_RATE_LIMITED".equals(code)) {
            expected = 429;
            reason = DeliveryErrorReason.REJECTED;
        } else if ("CAPTURE_FAILURE_CODE_DEPENDENCY_UNAVAILABLE".equals(code)) {
            expected = 503;
            reason = DeliveryErrorReason.REJECTED;
        } else {
            throw new IllegalArgumentException("invalid request failure code");
        }
        boolean retryable = status == 429 || status == 503;
        String instruction = retryable ? "CAPTURE_RETRY_BACKOFF" : "CAPTURE_RETRY_AFTER_CHANGE";
        if (status != expected || !instruction.equals(failure.get("retry"))) {
            throw new IllegalArgumentException("invalid request failure status or retry");
        }
        List<String> rejected = new ArrayList<>();
        List<Integer> retry = new ArrayList<>();
        List<Item> items = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            if (retryable) {
                retry.add(index);
            } else {
                rejected.add(reason);
                items.add(new Item(index, EventOutcomeKind.REJECTED, reason));
            }
        }
        return new CaptureReceipt(0, rejected, retry, items);
    }

    private static Map<?, ?> object(Object value, Set<String> keys) {
        if (!(value instanceof Map) || !((Map<?, ?>) value).keySet().containsAll(keys)) {
            throw new IllegalArgumentException("invalid capture object");
        }
        return (Map<?, ?>) value;
    }

    private static String optionalText(Map<?, ?> item, String key) {
        if (!item.containsKey(key)) {
            return "";
        }
        Object value = item.get(key);
        if (!(value instanceof String)) {
            throw new IllegalArgumentException("invalid capture refusal " + key);
        }
        return (String) value;
    }

    private static String refusalRule(String raw) {
        String name = raw.startsWith(RULE_PREFIX) ? raw.substring(RULE_PREFIX.length()) : raw;
        return "UNSPECIFIED".equals(name) ? "" : name.toLowerCase(Locale.ROOT);
    }

    private static long integer(Object value) {
        if (!(value instanceof Long)) {
            throw new IllegalArgumentException("capture count or index is not an integer");
        }
        return (Long) value;
    }
}
