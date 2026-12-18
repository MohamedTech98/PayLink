package com.paylink.integration;

/** Typed integration failure. Only CONFIRMED_REJECTION proves that the biller refused a payment. */
public class BillerIntegrationException extends RuntimeException {
    public enum FailureType {
        CONFIRMED_REJECTION,
        TIMEOUT,
        TRANSPORT_ERROR,
        UNKNOWN_OUTCOME,
        INVALID_REQUEST
    }

    private final FailureType failureType;
    private final String providerErrorCode;

    /** Backwards-compatible constructor; an unclassified failure is always outcome-uncertain. */
    public BillerIntegrationException(final String message) {
        this(FailureType.UNKNOWN_OUTCOME, null, message, null);
    }

    /** Backwards-compatible constructor; an unclassified failure is always outcome-uncertain. */
    public BillerIntegrationException(final String message, final Throwable cause) {
        this(FailureType.UNKNOWN_OUTCOME, null, message, cause);
    }

    public BillerIntegrationException(final FailureType failureType, final String message) {
        this(failureType, null, message, null);
    }

    public BillerIntegrationException(final FailureType failureType, final String providerErrorCode,
            final String message) {
        this(failureType, providerErrorCode, message, null);
    }

    public BillerIntegrationException(final FailureType failureType, final String providerErrorCode,
            final String message, final Throwable cause) {
        super(message, cause);
        this.failureType = java.util.Objects.requireNonNull(failureType, "failureType");
        this.providerErrorCode = providerErrorCode;
    }

    public FailureType failureType() {
        return failureType;
    }

    public String providerErrorCode() {
        return providerErrorCode;
    }

    public boolean isConfirmedRejection() {
        return failureType == FailureType.CONFIRMED_REJECTION;
    }
}
