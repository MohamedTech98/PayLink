package com.paylink.refunds;

import java.math.BigDecimal;
import java.util.UUID;

public record RefundDecisionEvent(
        UUID refundId,
        UUID paymentId,
        String paymentReference,
        UUID customerId,
        BigDecimal amount,
        boolean approved,
        String reason) {
}
