package com.paylink.payment;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Payment confirmation command. customerId and agentId must come from the authenticated actor. */
public record PayBillCommand(
        UUID customerId,
        UUID agentId,
        UUID inquiryId,
        BigDecimal expectedTotal,
        String idempotencyKey) {

    public PayBillCommand {
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(inquiryId, "inquiryId");
        Objects.requireNonNull(expectedTotal, "expectedTotal");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        if (expectedTotal.signum() <= 0 || expectedTotal.scale() > 2) {
            throw new IllegalArgumentException("expectedTotal must be positive with at most two decimals");
        }
        if (idempotencyKey.isBlank() || idempotencyKey.length() > 64) {
            throw new IllegalArgumentException("Idempotency-Key must contain 1 to 64 characters");
        }
    }
}
