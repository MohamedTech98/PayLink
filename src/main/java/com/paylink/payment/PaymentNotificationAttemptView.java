package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

/** Read-only projection of a Member 4 notification delivery attempt. */
public record PaymentNotificationAttemptView(
        String channel,
        String status,
        @JsonProperty("attempt_number") int attemptNumber,
        @JsonProperty("provider_error") String providerError,
        @JsonProperty("occurred_at") Instant occurredAt) {
}
