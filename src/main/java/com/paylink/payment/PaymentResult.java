package com.paylink.payment;

import java.math.BigDecimal;
import java.time.Instant;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;

/** Stable result contract for the payment API and idempotent replay. */
public record PaymentResult(
        @JsonProperty("payment_id") UUID paymentId,
        @JsonProperty("payment_reference") String paymentReference,
        PaymentStatus status,
        @JsonProperty("bill_amount") BigDecimal billAmount,
        @JsonProperty("fee_amount") BigDecimal feeAmount,
        @JsonProperty("total_amount") BigDecimal totalAmount,
        @JsonProperty("reason_code") String failureReason,
        @JsonProperty("idempotent_replay") boolean idempotentReplay,
        @JsonProperty("created_at") Instant createdAt,
        @JsonProperty("updated_at") Instant updatedAt) {

    public static PaymentResult from(final Payment payment, final boolean replay) {
        return new PaymentResult(payment.id(), payment.paymentReference(), payment.status(),
                payment.billAmount(), payment.feeAmount(), payment.totalAmount(),
                payment.failureReason(), replay, payment.createdAt(), payment.updatedAt());
    }
}
