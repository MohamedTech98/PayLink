package com.paylink.payment;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Input to the Payment Processing bill-inquiry use case. */
public record BillInquiryCommand(
        UUID customerId,
        String billerCode,
        String serviceCode,
        String customerReference,
        Map<String, String> inputs,
        BigDecimal requestedAmount) {

    public BillInquiryCommand {
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(billerCode, "billerCode");
        Objects.requireNonNull(serviceCode, "serviceCode");
        Objects.requireNonNull(customerReference, "customerReference");
        inputs = Map.copyOf(Objects.requireNonNull(inputs, "inputs"));
        if (requestedAmount != null && requestedAmount.signum() <= 0) {
            throw new IllegalArgumentException("requestedAmount must be positive");
        }
    }
}
