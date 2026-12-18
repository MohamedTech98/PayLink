package com.paylink.payment;

import com.paylink.fees.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Persistable quote returned by a successful bill inquiry. */
public record PaymentInquiry(
        UUID id,
        UUID customerId,
        String billerCode,
        String serviceCode,
        ServiceType serviceType,
        String billerReference,
        String customerReference,
        Map<String, String> billerInputs,
        BigDecimal billAmount,
        BigDecimal feeAmount,
        BigDecimal totalAmount,
        String currency,
        String description,
        Instant createdAt) {

    public PaymentInquiry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(customerId, "customerId");
        billerCode = requireText(billerCode, "billerCode").trim().toUpperCase(java.util.Locale.ROOT);
        serviceCode = requireText(serviceCode, "serviceCode");
        Objects.requireNonNull(serviceType, "serviceType");
        billerReference = requireText(billerReference, "billerReference");
        customerReference = requireText(customerReference, "customerReference");
        Objects.requireNonNull(billerInputs, "billerInputs");
        billerInputs = Map.copyOf(billerInputs);
        Objects.requireNonNull(billAmount, "billAmount");
        Objects.requireNonNull(feeAmount, "feeAmount");
        Objects.requireNonNull(totalAmount, "totalAmount");
        Objects.requireNonNull(currency, "currency");
        if (!"EGP".equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("Only EGP inquiries are supported");
        }
        Objects.requireNonNull(createdAt, "createdAt");
        if (billAmount.signum() <= 0 || feeAmount.signum() < 0 || billAmount.scale() > 2
                || feeAmount.scale() > 2 || totalAmount.scale() > 2) {
            throw new IllegalArgumentException("Inquiry amounts must be valid EGP amounts with at most 2 decimals");
        }
        if (totalAmount.compareTo(billAmount.add(feeAmount)) != 0) {
            throw new IllegalArgumentException("totalAmount must equal billAmount + feeAmount");
        }
    }

    private static String requireText(final String value, final String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
