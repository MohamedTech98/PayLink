package com.paylink.payment;

import com.paylink.fraud.VelocityAttemptProvider;
import java.time.Instant;

/** Adapter from the Fraud Checks velocity contract to persisted payment attempts. */
public class PaymentVelocityAttemptProvider implements VelocityAttemptProvider {
    private final PaymentRepository payments;

    public PaymentVelocityAttemptProvider(final PaymentRepository payments) {
        this.payments = payments;
    }

    @Override
    public int countAttempts(
            final String accountId, final Instant sinceInclusive, final Instant throughInclusive) {
        return payments.countRecentAttempts(accountId, sinceInclusive, throughInclusive, "ACCOUNT_BLOCKED");
    }
}
