package com.paylink.payment;

import java.math.BigDecimal;
import java.util.UUID;

/** In-process domain event. Member 4 should bridge it to RabbitMQ after transaction commit. */
public record PaymentFailedEvent(
        UUID paymentId,
        String paymentReference,
        UUID customerId,
        BigDecimal billAmount,
        BigDecimal feeAmount,
        BigDecimal totalAmount,
        String failureReason) {
}
