package com.anectico;

public final class DeliveryErrorReason {
    public static final String BAD_REQUEST = "bad_request";
    public static final String UNAUTHORIZED = "unauthorized";
    public static final String FORBIDDEN = "forbidden";
    public static final String NOT_FOUND = "not_found";
    public static final String PAYLOAD_TOO_LARGE = "payload_too_large";
    public static final String UNPROCESSABLE = "unprocessable";
    public static final String REJECTED = "rejected";
    public static final String INVALID_EVENT = "invalid_event";
    public static final String QUOTA_EXCEEDED = "quota_exceeded";
    public static final String MIXED_REJECTION = "mixed_rejection";
    public static final String QUEUE_OVERFLOW = "queue_overflow";
    public static final String COLLECTION_DISABLED = "collection_disabled";
    public static final String UNREACHABLE = "unreachable";
    public static final String RETRY_PENDING = "retry_pending";
    public static final String UNCERTAIN = "uncertain";

    private DeliveryErrorReason() {
    }
}
