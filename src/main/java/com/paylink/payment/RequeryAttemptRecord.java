package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

/** One scheduled biller status-query attempt and its outcome. */
public record RequeryAttemptRecord(
        @JsonProperty("payment_id") UUID paymentId,
        @JsonProperty("attempt_number") int attemptNumber,
        String result,
        @JsonProperty("provider_message") String providerMessage,
        @JsonProperty("occurred_at") Instant occurredAt) {
}
