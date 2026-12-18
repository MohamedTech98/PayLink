package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.Objects;

/** One immutable, chronological entry in a payment's lifecycle history. */
public record PaymentStateHistoryEntry(
        @JsonProperty("from_status") PaymentStatus fromStatus,
        @JsonProperty("to_status") PaymentStatus toStatus,
        String reason,
        @JsonProperty("occurred_at") Instant occurredAt) {

    public PaymentStateHistoryEntry {
        Objects.requireNonNull(toStatus, "toStatus");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (reason.isBlank()) {
            throw new IllegalArgumentException("A state-history reason is required");
        }
    }
}
