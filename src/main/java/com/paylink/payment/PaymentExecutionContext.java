package com.paylink.payment;

import com.paylink.accounts.VerificationLevel;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Trusted account information loaded from Member 1's account module, never from the request body. */
public record PaymentExecutionContext(
        UUID customerId,
        VerificationLevel verificationLevel,
        boolean accountBlocked,
        Instant blockedUntil) {

    public PaymentExecutionContext {
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(verificationLevel, "verificationLevel");
    }
}
