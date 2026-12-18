package com.paylink.payment;

import com.paylink.fees.AgentCommissionService;
import com.paylink.integration.BillerStatusResponse;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional state/ledger coordinator. External biller HTTP calls must be made outside this
 * service so database locks are not held while waiting on a third party.
 */
public class PaymentTransactionService {
    private final PaymentRepository payments;
    private final WalletHoldPort wallet;
    private final PaymentHistoryRepository history;
    private final AgentCommissionService commissions;
    private final ApplicationEventPublisher events;

    public PaymentTransactionService(
            final PaymentRepository payments,
            final WalletHoldPort wallet,
            final PaymentHistoryRepository history,
            final AgentCommissionService commissions,
            final ApplicationEventPublisher events) {
        this.payments = payments;
        this.wallet = wallet;
        this.history = history;
        this.commissions = commissions;
        this.events = events;
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public PaymentRegistration createIdempotently(
            final Payment candidate, final String requestHash, final Instant expiresAt) {
        return payments.createIdempotently(candidate, requestHash, expiresAt);
    }

    @Transactional
    public void storeIdempotentResponse(final UUID paymentId, final PaymentResult response) {
        payments.storeIdempotentResponse(paymentId, response);
    }

    /**
     * Persists the response for the latest locked aggregate state. This avoids a race where a
     * fast asynchronous callback could complete a payment after the caller read it but before
     * the initial SENT_TO_BILLER response was written to the idempotency row.
     */
    @Transactional
    public PaymentResult storeCurrentIdempotentResponse(final UUID paymentId) {
        final Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new PaymentRequestException("PAYMENT_NOT_FOUND", 404,
                        "Payment was not found"));
        final PaymentResult response = PaymentResult.from(payment, false);
        payments.storeIdempotentResponse(paymentId, response);
        return response;
    }

    /**
     * Prevents an agent-assisted payment from reaching the biller unless the commission ledger
     * and agent-wallet credit adapter are available. This check must run before a hold is placed.
     */
    public void requireCommissionSupport(final UUID agentId) {
        if (agentId != null && commissions == null) {
            throw new PaymentRequestException("PAYMENT_INTEGRATION_NOT_READY", 503,
                    "Agent commission processing is not configured yet");
        }
    }

    @Transactional
    public Payment reject(final UUID paymentId, final String reason, final Instant now) {
        final Payment payment = requireForUpdate(paymentId);
        if (payment.status() == PaymentStatus.REJECTED) {
            return payment;
        }
        payment.markFailureDetails(reason, null);
        payment.transition(PaymentStatus.REJECTED, reason, now);
        return payments.save(payment);
    }

    @Transactional
    public Payment placeHold(final UUID paymentId, final Instant now) {
        final Payment payment = requireForUpdate(paymentId);
        if (payment.status() != PaymentStatus.INITIATED) {
            return payment;
        }
        wallet.placeHold(payment.customerId(), payment.id(), payment.totalAmount());
        payment.transition(PaymentStatus.FUNDS_HELD, "FUNDS_RESERVED", now);
        return payments.save(payment);
    }

    @Transactional
    public Payment markSentToBiller(final UUID paymentId, final Instant now) {
        final Payment payment = requireForUpdate(paymentId);
        if (payment.status() == PaymentStatus.SENT_TO_BILLER) {
            return payment;
        }
        payment.transition(PaymentStatus.SENT_TO_BILLER, "BILLER_REQUEST_SENT", now);
        return payments.save(payment);
    }

    @Transactional
    public Payment markAccepted(final UUID paymentId, final Instant callbackDeadline, final Instant now) {
        final Payment payment = requireForUpdate(paymentId);
        if (payment.status() == PaymentStatus.SENT_TO_BILLER) {
            payment.setCallbackDeadline(callbackDeadline, now);
            return payments.save(payment);
        }
        return payment;
    }

    @Transactional
    public boolean complete(final String paymentReference, final String cause, final Instant now) {
        final Optional<Payment> found = payments.findByReferenceForUpdate(paymentReference);
        if (found.isEmpty()) {
            return false;
        }
        final Payment payment = found.get();
        if (payment.status() != PaymentStatus.SENT_TO_BILLER
                && payment.status() != PaymentStatus.UNKNOWN) {
            return false;
        }
        if (payment.agentId() != null && commissions == null) {
            throw new IllegalStateException("Agent commission integration is not configured");
        }
        wallet.captureHold(payment.customerId(), payment.id());
        payment.transition(PaymentStatus.COMPLETED, cause, now);
        payments.save(payment);
        storeCurrentIdempotentResponse(payment);
        if (commissions != null && payment.agentId() != null) {
            commissions.onPaymentCompleted(payment.id(), payment.agentId(), payment.feeAmount());
        }
        events.publishEvent(new PaymentCompletedEvent(payment.id(), payment.paymentReference(),
                payment.customerId(), payment.billAmount(), payment.feeAmount(), payment.totalAmount()));
        return true;
    }

    @Transactional
    public boolean fail(
            final String paymentReference,
            final String reason,
            final String providerErrorCode,
            final String cause,
            final Instant now) {
        final Optional<Payment> found = payments.findByReferenceForUpdate(paymentReference);
        if (found.isEmpty()) {
            return false;
        }
        final Payment payment = found.get();
        if (payment.status() != PaymentStatus.SENT_TO_BILLER
                && payment.status() != PaymentStatus.UNKNOWN) {
            return false;
        }
        payment.markFailureDetails(reason, providerErrorCode);
        payment.transition(PaymentStatus.FAILED, cause, now);
        wallet.releaseHold(payment.customerId(), payment.id());
        payment.transition(PaymentStatus.REFUNDED, "HOLD_RELEASED", now);
        payments.save(payment);
        storeCurrentIdempotentResponse(payment);
        events.publishEvent(new PaymentFailedEvent(payment.id(), payment.paymentReference(),
                payment.customerId(), payment.billAmount(), payment.feeAmount(), payment.totalAmount(), reason));
        return true;
    }

    @Transactional
    public boolean markUnknown(final String paymentReference, final String cause, final Instant now) {
        final Optional<Payment> found = payments.findByReferenceForUpdate(paymentReference);
        if (found.isEmpty() || found.get().status() != PaymentStatus.SENT_TO_BILLER) {
            return false;
        }
        final Payment payment = found.get();
        payment.transition(PaymentStatus.UNKNOWN, cause, now);
        payments.save(payment);
        storeCurrentIdempotentResponse(payment);
        return true;
    }

    @Transactional
    public boolean expireAcceptedPayment(final String paymentReference, final Instant now) {
        final Optional<Payment> found = payments.findByReferenceForUpdate(paymentReference);
        if (found.isEmpty()) {
            return false;
        }
        final Payment payment = found.get();
        if (payment.status() != PaymentStatus.SENT_TO_BILLER
                || payment.callbackDeadline() == null
                || now.isBefore(payment.callbackDeadline())) {
            return false;
        }
        payment.transition(PaymentStatus.UNKNOWN, "TOPUPNET_CALLBACK_TIMEOUT", now);
        payments.save(payment);
        storeCurrentIdempotentResponse(payment);
        return true;
    }

    @Transactional
    public void markWaitingForReconciliation(final String paymentReference, final Instant now) {
        payments.findByReferenceForUpdate(paymentReference).ifPresent(payment -> {
            if (payment.status() == PaymentStatus.UNKNOWN && !payment.waitingForReconciliation()) {
                payment.markWaitingForReconciliation(now);
                payments.save(payment);
            }
        });
    }

    @Transactional
    public void recordRequery(final RequeryAttemptRecord record) {
        history.recordRequery(record);
    }

    @Transactional
    public CallbackHandlingResult applyCallback(final TopUpNetCallback callback, final Instant now) {
        final Optional<Payment> found = payments.findByReferenceForUpdate(callback.paymentReference());
        if (found.isEmpty()) {
            history.recordCallback(new CallbackLogRecord(null, callback.paymentReference(), "TOPUPNET",
                    callback.status(), callback.providerMessage(), "UNKNOWN_REFERENCE", now));
            return CallbackHandlingResult.UNKNOWN_REFERENCE;
        }

        final Payment payment = found.get();
        final BillerStatusResponse.Status callbackStatus = parseCallbackStatus(callback.status());
        if (!"TOPUPNET".equals(payment.billerCode()) || callbackStatus == BillerStatusResponse.Status.UNKNOWN) {
            history.recordCallback(callbackRecord(payment, callback, "INVALID_CALLBACK", now));
            return CallbackHandlingResult.INVALID_CALLBACK;
        }

        final PaymentStatus current = payment.status();
        if (current == PaymentStatus.SENT_TO_BILLER && payment.callbackDeadline() != null
                && !now.isBefore(payment.callbackDeadline())) {
            payment.transition(PaymentStatus.UNKNOWN, "TOPUPNET_CALLBACK_TIMEOUT", now);
            payments.save(payment);
            storeCurrentIdempotentResponse(payment);
            history.recordCallback(callbackRecord(payment, callback, "LATE_AFTER_DEADLINE", now));
            return CallbackHandlingResult.LATE_CALLBACK_IGNORED;
        }
        if (current == PaymentStatus.COMPLETED && callbackStatus == BillerStatusResponse.Status.SUCCESS
                || current == PaymentStatus.REFUNDED && callbackStatus == BillerStatusResponse.Status.FAILED) {
            history.recordCallback(callbackRecord(payment, callback, "DUPLICATE_IGNORED", now));
            return CallbackHandlingResult.DUPLICATE_IGNORED;
        }
        // Once the payment is Unknown, late callbacks are audit-only. AMB-17 requires the
        // scheduled status query (not the original callback) to resolve uncertain outcomes.
        if (current != PaymentStatus.SENT_TO_BILLER) {
            history.recordCallback(callbackRecord(payment, callback, "CONFLICT_IGNORED", now));
            return CallbackHandlingResult.CONFLICT_IGNORED;
        }

        if (callbackStatus == BillerStatusResponse.Status.SUCCESS) {
            requireCommissionSupport(payment.agentId());
            wallet.captureHold(payment.customerId(), payment.id());
            payment.transition(PaymentStatus.COMPLETED, "TOPUPNET_CALLBACK_SUCCESS", now);
            payments.save(payment);
            storeCurrentIdempotentResponse(payment);
            if (commissions != null && payment.agentId() != null) {
                commissions.onPaymentCompleted(payment.id(), payment.agentId(), payment.feeAmount());
            }
            events.publishEvent(new PaymentCompletedEvent(payment.id(), payment.paymentReference(),
                    payment.customerId(), payment.billAmount(), payment.feeAmount(), payment.totalAmount()));
        } else {
            payment.markFailureDetails("BILLER_REFUSED", null);
            payment.transition(PaymentStatus.FAILED, "TOPUPNET_CALLBACK_FAILED", now);
            wallet.releaseHold(payment.customerId(), payment.id());
            payment.transition(PaymentStatus.REFUNDED, "HOLD_RELEASED", now);
            payments.save(payment);
            storeCurrentIdempotentResponse(payment);
            events.publishEvent(new PaymentFailedEvent(payment.id(), payment.paymentReference(),
                    payment.customerId(), payment.billAmount(), payment.feeAmount(), payment.totalAmount(),
                    "BILLER_REFUSED"));
        }
        history.recordCallback(callbackRecord(payment, callback, "PROCESSED", now));
        return CallbackHandlingResult.PROCESSED;
    }

    @Transactional
    public Payment findByReference(final String paymentReference) {
        return payments.findByReference(paymentReference)
                .orElseThrow(() -> new PaymentRequestException(
                        "PAYMENT_NOT_FOUND", 404, "Payment reference was not found"));
    }

    @Transactional
    public Payment findById(final UUID paymentId) {
        return payments.findById(paymentId)
                .orElseThrow(() -> new PaymentRequestException("PAYMENT_NOT_FOUND", 404,
                        "Payment was not found"));
    }

    private void storeCurrentIdempotentResponse(final Payment payment) {
        payments.storeIdempotentResponse(payment.id(), PaymentResult.from(payment, false));
    }

    private Payment requireForUpdate(final UUID paymentId) {
        return payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new PaymentRequestException("PAYMENT_NOT_FOUND", 404,
                        "Payment was not found"));
    }

    private static CallbackLogRecord callbackRecord(
            final Payment payment, final TopUpNetCallback callback, final String result, final Instant now) {
        return new CallbackLogRecord(payment.id(), callback.paymentReference(), payment.billerCode(),
                callback.status(), callback.providerMessage(), result, now);
    }

    private static BillerStatusResponse.Status parseCallbackStatus(final String status) {
        return switch (status.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "success", "paid" -> BillerStatusResponse.Status.SUCCESS;
            case "failed", "rejected", "refused" -> BillerStatusResponse.Status.FAILED;
            default -> BillerStatusResponse.Status.UNKNOWN;
        };
    }
}
