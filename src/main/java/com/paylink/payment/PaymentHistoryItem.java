package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.Objects;

/** One typed event in the combined, chronological payment support timeline. */
public record PaymentHistoryItem(
        @JsonProperty("occurred_at") Instant occurredAt,
        @JsonProperty("event_type") Type type,
        Object details) {
    public enum Type {
        STATE_CHANGE,
        LEDGER_ENTRY,
        BILLER_EXCHANGE,
        CALLBACK,
        REQUERY,
        NOTIFICATION_ATTEMPT
    }

    public PaymentHistoryItem {
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(details, "details");
    }
}
