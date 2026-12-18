package com.paylink.payment;

import java.util.Objects;

/** Result of the atomic payment + idempotency registration operation. */
public record PaymentRegistration(
        Outcome outcome, Payment payment, String requestHash, PaymentResult storedResponse) {
    public enum Outcome {
        CREATED,
        REPLAY,
        CONFLICT
    }

    public PaymentRegistration(final Outcome outcome, final Payment payment, final String requestHash) {
        this(outcome, payment, requestHash, null);
    }

    public PaymentRegistration {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(payment, "payment");
        Objects.requireNonNull(requestHash, "requestHash");
    }
}
