package com.paylink.messaging;

import java.math.BigDecimal;
import java.util.UUID;

public record NotificationEventPayload(
        UUID paymentId,
        String paymentReference,
        UUID customerId,
        String billerCode,
        BigDecimal billAmount,
        BigDecimal feeAmount,
        BigDecimal totalAmount,
        String eventType,
        String channel,
        String failureReason,
        int attempt) {

    public NotificationEventPayload nextAttempt() {
        return new NotificationEventPayload(
                paymentId, paymentReference, customerId, billerCode,
                billAmount, feeAmount, totalAmount, eventType, channel,
                failureReason, attempt + 1);
    }
}
