package com.anectico;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class EventOutcome {
    private final String messageId;
    private final String event;
    private final EventOutcomeKind outcome;
    private final String reason;
    private final int status;
    private final String field;
    private final String rule;

    EventOutcome(String messageId, String event, EventOutcomeKind outcome, String reason, int status, String field,
                 String rule) {
        this.messageId = messageId;
        this.event = event;
        this.outcome = outcome;
        this.reason = reason;
        this.status = status;
        this.field = field;
        this.rule = rule;
    }

    EventOutcome(String messageId, String event, EventOutcomeKind outcome, String reason, int status) {
        this(messageId, event, outcome, reason, status, "", "");
    }

    public String messageId() {
        return messageId;
    }

    public String event() {
        return event;
    }

    public EventOutcomeKind outcome() {
        return outcome;
    }

    public String reason() {
        return reason;
    }

    public int status() {
        return status;
    }

    public String field() {
        return field;
    }

    public String rule() {
        return rule;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof EventOutcome)) {
            return false;
        }
        EventOutcome that = (EventOutcome) other;
        return status == that.status && Objects.equals(messageId, that.messageId) && Objects.equals(event, that.event)
            && outcome == that.outcome && Objects.equals(reason, that.reason) && Objects.equals(field, that.field)
            && Objects.equals(rule, that.rule);
    }

    @Override
    public int hashCode() {
        return Objects.hash(messageId, event, outcome, reason, status, field, rule);
    }

    @Override
    public String toString() {
        return "EventOutcome[messageId=" + messageId + ", event=" + event + ", outcome=" + outcome + ", reason="
            + reason + ", status=" + status + ", field=" + field + ", rule=" + rule + "]";
    }
}
