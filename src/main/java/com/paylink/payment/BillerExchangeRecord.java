package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

/** Sanitised request/response audit record for a biller inquiry or payment call. */
public record BillerExchangeRecord(
        @JsonProperty("payment_id") UUID paymentId,
        @JsonProperty("inquiry_id") UUID inquiryId,
        String operation,
        @JsonProperty("request_summary") String requestSummary,
        @JsonProperty("response_summary") String responseSummary,
        String outcome,
        @JsonProperty("provider_error_code") String providerErrorCode,
        @JsonProperty("occurred_at") Instant occurredAt) {
}
