package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import com.paylink.catalog.BillerServiceDefinition;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Everything the fraud handlers need to know about one payment attempt.
 *
 * <p>{@code blockedUntil} may be null when the account has no temporary block.
 * {@code now} is a UTC instant. The amount already paid today is not part of the context:
 * {@link DailyLimitCheckHandler} reads it from {@link PaidAmountProvider}.
 * A null service configuration preserves the global-only behaviour for non-catalogued flows.
 */
public record FraudCheckContext(
        String accountId,
        VerificationLevel verificationLevel,
        BigDecimal billAmount,
        boolean accountBlocked,
        Instant blockedUntil,
        Instant now,
        BillerServiceDefinition serviceConfiguration) {

    /** Backwards-compatible constructor for existing fraud checks without a catalog service. */
    public FraudCheckContext(final String accountId, final VerificationLevel verificationLevel,
            final BigDecimal billAmount, final boolean accountBlocked, final Instant blockedUntil,
            final Instant now) {
        this(accountId, verificationLevel, billAmount, accountBlocked, blockedUntil, now, null);
    }
}
