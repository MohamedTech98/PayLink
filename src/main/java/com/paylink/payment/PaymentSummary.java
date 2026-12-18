package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.paylink.fees.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Safe, serializable payment projection for the support API (does not expose the idempotency key or inputs). */
public record PaymentSummary(
        @JsonProperty("payment_id") UUID id,
        @JsonProperty("payment_reference") String paymentReference,
        @JsonProperty("customer_id") UUID customerId,
        @JsonProperty("agent_id") UUID agentId,
        @JsonProperty("biller_code") String billerCode,
        @JsonProperty("service_code") String serviceCode,
        @JsonProperty("service_type") ServiceType serviceType,
        @JsonProperty("biller_reference") String billerReference,
        @JsonProperty("bill_amount") BigDecimal billAmount,
        @JsonProperty("fee_amount") BigDecimal feeAmount,
        @JsonProperty("total_amount") BigDecimal totalAmount,
        String currency,
        PaymentStatus status,
        @JsonProperty("failure_reason") String failureReason,
        @JsonProperty("biller_error_code") String billerErrorCode,
        @JsonProperty("created_at") Instant createdAt,
        @JsonProperty("updated_at") Instant updatedAt,
        @JsonProperty("callback_deadline") Instant callbackDeadline,
        @JsonProperty("waiting_for_reconciliation") boolean waitingForReconciliation) {

    public static PaymentSummary from(final Payment payment) {
        return new PaymentSummary(payment.id(), payment.paymentReference(), payment.customerId(),
                payment.agentId(), payment.billerCode(), payment.serviceCode(), payment.serviceType(),
                payment.billerReference(), payment.billAmount(), payment.feeAmount(), payment.totalAmount(),
                "EGP", payment.status(), payment.failureReason(), payment.billerErrorCode(),
                payment.createdAt(), payment.updatedAt(), payment.callbackDeadline(),
                payment.waitingForReconciliation());
    }
}
