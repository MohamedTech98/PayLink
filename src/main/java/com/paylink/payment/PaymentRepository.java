package com.paylink.payment;

import com.paylink.fraud.DayWindow;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistence port for Payment Processing. The database adapter is expected to use the shared
 * Member 1 schema and to implement the locking/atomicity contracts documented below.
 */
public interface PaymentRepository {

    /**
     * Atomically inserts the payment and its idempotency record in one database transaction.
     * The final implementation must store the SHA-256 body hash, the original API response and
     * created_at in idempotency_keys, enforce UNIQUE(customer_id, key), and resolve a concurrent
     * insert to REPLAY or CONFLICT without creating a second payment. Expired keys are replaceable.
     */
    PaymentRegistration createIdempotently(Payment payment, String requestHash, Instant expiresAt);

    /**
     * Returns an active idempotency match, including its original request hash and payment.
     * Return REPLAY for the same hash, CONFLICT for a different hash, and empty for expired keys.
     * A REPLAY must return the stored original response, not re-run fraud, hold or biller work.
     */
    Optional<PaymentRegistration> findIdempotent(
            UUID customerId, String key, String requestHash, Instant now);

    /** Stores the first HTTP result against the idempotency row after the initial request finishes. */
    void storeIdempotentResponse(UUID paymentId, PaymentResult originalResponse);

    /** Fetches the payment under a write lock; call inside a transaction before state changes. */
    Optional<Payment> findByReferenceForUpdate(String paymentReference);

    Optional<Payment> findById(UUID paymentId);

    /** Fetches a payment under a write lock; call inside a transaction before state changes. */
    Optional<Payment> findByIdForUpdate(UUID paymentId);

    Optional<Payment> findByReference(String paymentReference);

    /** Saves payment columns and all new state-history rows atomically. */
    Payment save(Payment payment);

    /** Sums billAmount, not totalAmount, for the specified Cairo-day window and states. */
    BigDecimal sumBillAmounts(UUID customerId, DayWindow window, Set<PaymentStatus> statuses);

    /**
     * Counts payment rows created in the inclusive time window, excluding ACCOUNT_BLOCKED
     * rejections. The row for the current new request is already inserted before this query.
     */
    int countRecentAttempts(
            String accountId, Instant sinceInclusive, Instant throughInclusive, String excludedFailureReason);
}
