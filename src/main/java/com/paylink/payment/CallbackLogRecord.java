package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

/** Records accepted, duplicate, unknown-reference and contradictory callback deliveries. */
public record CallbackLogRecord(
        @JsonProperty("payment_id") UUID paymentId,
        @JsonProperty("payment_reference") String paymentReference,
        @JsonProperty("biller_code") String billerCode,
        @JsonProperty("raw_status") String rawStatus,
        @JsonProperty("provider_message") String providerMessage,
        @JsonProperty("handling_result") String handlingResult,
        @JsonProperty("occurred_at") Instant occurredAt) {
}
