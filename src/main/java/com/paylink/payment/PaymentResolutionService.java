package com.paylink.payment;

import com.paylink.integration.BillerAdapterFactory;
import com.paylink.integration.BillerPort;
import com.paylink.integration.BillerStatusResponse;
import com.paylink.integration.UnknownPaymentRetryScheduler;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;

/** Handles Unknown payments and the AMB-16/AMB-17 callback and re-query timers. */
public class PaymentResolutionService {
    private final PaymentTransactionService transactions;
    private final PaymentRepository payments;
    private final BillerAdapterFactory adapters;
    private final UnknownPaymentRetryScheduler retryScheduler;
    private final PaymentHistoryRepository history;
    private final Clock clock;
    private final JdbcTemplate jdbc;
    private final ScheduledExecutorService callbackDeadlineExecutor;

    public PaymentResolutionService(
            final PaymentTransactionService transactions,
            final PaymentRepository payments,
            final BillerAdapterFactory adapters,
            final UnknownPaymentRetryScheduler retryScheduler,
            final PaymentHistoryRepository history,
            final Clock clock) {
        this(transactions, payments, adapters, retryScheduler, history, clock, null, null);
    }

    public PaymentResolutionService(
            final PaymentTransactionService transactions,
            final PaymentRepository payments,
            final BillerAdapterFactory adapters,
            final UnknownPaymentRetryScheduler retryScheduler,
            final PaymentHistoryRepository history,
            final Clock clock,
            final JdbcTemplate jdbc) {
        this(transactions, payments, adapters, retryScheduler, history, clock, jdbc, null);
    }

    public PaymentResolutionService(
            final PaymentTransactionService transactions,
            final PaymentRepository payments,
            final BillerAdapterFactory adapters,
            final UnknownPaymentRetryScheduler retryScheduler,
            final PaymentHistoryRepository history,
            final Clock clock,
            final JdbcTemplate jdbc,
            final ScheduledExecutorService callbackDeadlineExecutor) {
        this.transactions = transactions;
        this.payments = payments;
        this.adapters = adapters;
        this.retryScheduler = retryScheduler;
        this.history = history;
        this.clock = clock;
        this.jdbc = jdbc;
        this.callbackDeadlineExecutor = callbackDeadlineExecutor;
    }

    /** Restores outstanding callback deadlines and re-query schedules after an application restart. */
    @EventListener(ApplicationReadyEvent.class)
    public void resumePendingPaymentsAfterRestart() {
        if (jdbc == null) {
            return;
        }
        final List<RecoveryPayment> pending = jdbc.query("""
                SELECT payment_reference, status, callback_deadline
                FROM paylink.payments
                WHERE (status = 'UNKNOWN' AND waiting_for_reconciliation = 0)
                   OR (status = 'SENT_TO_BILLER' AND callback_deadline IS NOT NULL)
                ORDER BY created_at
                """, (rs, rowNum) -> new RecoveryPayment(
                rs.getString("payment_reference"), rs.getString("status"),
                timestampInstant(rs.getTimestamp("callback_deadline"))));

        for (RecoveryPayment payment : pending) {
            if (PaymentStatus.UNKNOWN.name().equalsIgnoreCase(payment.status())) {
                scheduleIfUnknown(payment.paymentReference());
            } else if (PaymentStatus.SENT_TO_BILLER.name().equalsIgnoreCase(payment.status())
                    && payment.callbackDeadline() != null) {
                scheduleCallbackDeadline(payment.paymentReference(), payment.callbackDeadline());
            }
        }
    }

    public void markUnknown(final String paymentReference, final String cause) {
        if (transactions.markUnknown(paymentReference, cause, clock.instant())) {
            scheduleRequeries(paymentReference);
        }
    }

    public void expireAcceptedPayment(final String paymentReference) {
        if (transactions.expireAcceptedPayment(paymentReference, clock.instant())) {
            scheduleRequeries(paymentReference);
        }
    }

    /** Starts the three status checks after a callback raced with the deadline transition. */
    public void scheduleIfUnknown(final String paymentReference) {
        final Optional<Payment> found = payments.findByReference(paymentReference);
        if (found.isPresent() && found.get().status() == PaymentStatus.UNKNOWN
                && !found.get().waitingForReconciliation()) {
            scheduleRequeries(paymentReference);
        }
    }

    private void scheduleCallbackDeadline(final String paymentReference, final Instant deadline) {
        if (callbackDeadlineExecutor == null) {
            throw new IllegalStateException("Callback deadline executor is required for restart recovery");
        }
        final long delayMillis = Math.max(0L, Duration.between(clock.instant(), deadline).toMillis());
        callbackDeadlineExecutor.schedule(() -> expireAcceptedPayment(paymentReference),
                delayMillis, TimeUnit.MILLISECONDS);
    }

    private void scheduleRequeries(final String paymentReference) {
        final Optional<Payment> found = payments.findByReference(paymentReference);
        if (found.isEmpty() || found.get().status() != PaymentStatus.UNKNOWN) {
            return;
        }
        final Payment payment = found.get();
        final BillerPort biller = adapters.getAdapter(payment.billerCode());
        retryScheduler.scheduleWithAttempts(biller, paymentReference,
                (attemptNumber, result) -> handleRequery(payment, result, attemptNumber));
    }

    private void handleRequery(
            final Payment payment, final BillerStatusResponse result, final int attemptNumber) {
        history.recordRequery(new RequeryAttemptRecord(payment.id(), attemptNumber,
                result.status().name(), result.providerMessage(), clock.instant()));
        switch (result.status()) {
            case SUCCESS -> transactions.complete(payment.paymentReference(),
                    "BILLER_STATUS_CONFIRMED_SUCCESS", clock.instant());
            case FAILED -> transactions.fail(payment.paymentReference(), "BILLER_REFUSED", null,
                    "BILLER_STATUS_CONFIRMED_FAILURE", clock.instant());
            case PENDING, UNKNOWN -> {
                if (attemptNumber >= 3) {
                    transactions.markWaitingForReconciliation(payment.paymentReference(), clock.instant());
                }
            }
        }
    }

    private static Instant timestampInstant(final Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        return timestamp.toInstant();
    }

    private record RecoveryPayment(String paymentReference, String status, Instant callbackDeadline) {
    }
}
