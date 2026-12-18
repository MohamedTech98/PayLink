package com.paylink.fraud;

import java.time.Instant;

/** Persistent count of new payment attempts for one account within a sliding time window. */
@FunctionalInterface
public interface VelocityAttemptProvider {
    /**
     * Counts attempts created in [sinceInclusive, throughInclusive], excluding attempts rejected
     * with ACCOUNT_BLOCKED. The current request must already be registered before this query runs.
     */
    int countAttempts(String accountId, Instant sinceInclusive, Instant throughInclusive);
}
