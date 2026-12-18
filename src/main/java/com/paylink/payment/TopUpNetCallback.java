package com.paylink.payment;

import java.util.Objects;

/** Normalised callback payload; the HTTP controller should validate it before calling the service. */
public record TopUpNetCallback(String paymentReference, String status, String providerMessage) {
    public TopUpNetCallback {
        Objects.requireNonNull(paymentReference, "paymentReference");
        Objects.requireNonNull(status, "status");
        if (paymentReference.isBlank() || status.isBlank()) {
            throw new IllegalArgumentException("paymentReference and status are required");
        }
    }
}
