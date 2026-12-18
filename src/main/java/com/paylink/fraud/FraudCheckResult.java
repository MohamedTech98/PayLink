package com.paylink.fraud;

import java.util.Objects;

/**
 * Outcome of a fraud check: either passed (no reason) or rejected (always with a reason).
 */
public record FraudCheckResult(boolean passed, RejectReason reason) {

    private static final FraudCheckResult PASSED = new FraudCheckResult(true, null);

    /**
     * Valid states only: a passed result has no reason, a rejected result has one.
     */
    public FraudCheckResult {
        if (passed && reason != null) {
            throw new IllegalArgumentException("A passed result must not have a reason");
        }
        if (!passed && reason == null) {
            throw new IllegalArgumentException("A rejected result needs a reason");
        }
    }

    public static FraudCheckResult pass() {
        return PASSED;
    }

    public static FraudCheckResult reject(final RejectReason reason) {
        Objects.requireNonNull(reason, "A rejection needs a reason");
        return new FraudCheckResult(false, reason);
    }
}
