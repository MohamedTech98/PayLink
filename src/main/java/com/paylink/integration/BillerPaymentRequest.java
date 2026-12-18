package com.paylink.integration;

import java.math.BigDecimal;
import java.util.Objects;

/** Normalised payment request. billAmount is the quoted debt; paymentAmount is what is sent. */
public record BillerPaymentRequest(String paymentReference, String customerReference,
        BigDecimal billAmount, BigDecimal paymentAmount, String currency, String callbackUrl) {

    /** Backwards-compatible constructor: pay the exact quoted bill amount. */
    public BillerPaymentRequest(final String paymentReference, final String customerReference,
            final BigDecimal billAmount, final String currency, final String callbackUrl) {
        this(paymentReference, customerReference, billAmount, billAmount, currency, callbackUrl);
    }

    /** Backwards-compatible constructor: pay the exact quoted bill amount. */
    public BillerPaymentRequest(final String paymentReference, final String customerReference,
            final BigDecimal billAmount, final String currency) {
        this(paymentReference, customerReference, billAmount, billAmount, currency, null);
    }

    public BillerPaymentRequest {
        if (paymentReference == null || paymentReference.isBlank()) {
            throw new IllegalArgumentException("paymentReference is required");
        }
        if (customerReference == null || customerReference.isBlank()) {
            throw new IllegalArgumentException("customerReference is required");
        }
        Objects.requireNonNull(billAmount, "billAmount");
        Objects.requireNonNull(paymentAmount, "paymentAmount");
        if (billAmount.signum() <= 0 || paymentAmount.signum() <= 0) {
            throw new IllegalArgumentException("billAmount and paymentAmount must be positive");
        }
        if (billAmount.scale() > 2 || paymentAmount.scale() > 2) {
            throw new IllegalArgumentException("EGP amounts must have at most two decimal places");
        }
        if (currency == null || !"EGP".equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("Only EGP payments are supported");
        }
    }
}
