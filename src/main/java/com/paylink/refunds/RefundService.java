package com.paylink.refunds;

import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.refunds.persistence.RefundEntity;
import com.paylink.refunds.persistence.RefundRepository;
import com.paylink.shared.api.ResourceNotFoundException;
import com.paylink.shared.audit.AuditLogService;
import com.paylink.wallet.persistence.LedgerEntryEntity;
import com.paylink.wallet.persistence.LedgerEntryRepository;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RefundService {

    private final RefundRepository refunds;
    private final PaymentRepository payments;
    private final WalletRepository wallets;
    private final LedgerEntryRepository ledgerEntries;
    private final AuditLogService auditLog;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public RefundService(
            final RefundRepository refunds,
            final PaymentRepository payments,
            final WalletRepository wallets,
            final LedgerEntryRepository ledgerEntries,
            final AuditLogService auditLog,
            final ApplicationEventPublisher events,
            final Clock clock) {
        this.refunds = refunds;
        this.payments = payments;
        this.wallets = wallets;
        this.ledgerEntries = ledgerEntries;
        this.auditLog = auditLog;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public RefundEntity requestRefund(final UUID paymentId, final UUID customerId, final String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Refund reason is required");
        }
        final Payment payment = payments.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        if (!payment.customerId().equals(customerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You can only request refunds for your own payments");
        }
        if (payment.status() != PaymentStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only COMPLETED payments can be requested for refund");
        }
        if (refunds.existsByPaymentIdAndStatusIn(paymentId, List.of("PENDING", "APPROVED"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A pending or approved refund already exists for this payment");
        }
        final Instant now = clock.instant();
        final RefundEntity entity = new RefundEntity(
                UUID.randomUUID(),
                paymentId,
                customerId,
                payment.totalAmount(),
                reason.trim(),
                "PENDING",
                now);
        final RefundEntity saved = refunds.save(entity);
        auditLog.recordAdminAction(customerId, "REFUND_REQUESTED", "REFUND", saved.getRefundId(),
                reason.trim(), "paymentReference=" + payment.paymentReference());
        return saved;
    }

    @Transactional
    public RefundEntity approveRefund(final UUID refundId, final UUID supportUserId, final String note) {
        final RefundEntity refund = refunds.findById(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found: " + refundId));
        if (!"PENDING".equalsIgnoreCase(refund.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Refund request has already been processed");
        }
        final Payment payment = payments.findById(refund.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + refund.getPaymentId()));
        final Instant now = clock.instant();
        refund.approve(supportUserId, now);
        refunds.save(refund);

        final WalletEntity wallet = wallets.findByUserIdWithOptimisticLock(refund.getRequestedBy())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Wallet not found for customer: " + refund.getRequestedBy()));
        final UUID entryId = UUID.randomUUID();
        ledgerEntries.save(new LedgerEntryEntity(
                entryId,
                wallet.getWalletId(),
                null,
                null,
                null,
                refund.getRefundId(),
                "REFUND",
                refund.getAmount(),
                "CREDIT",
                "AVAILABLE",
                now));
        final String effectiveNote;
        if (note == null || note.isBlank()) {
            effectiveNote = "Approved refund for payment " + payment.paymentReference();
        } else {
            effectiveNote = note.trim();
        }
        auditLog.recordFinancialAudit(entryId, supportUserId, "REFUND_APPROVED", "REFUND",
                refund.getRefundId(), effectiveNote, "paymentReference=" + payment.paymentReference());
        wallet.touch(now);
        wallets.save(wallet);

        events.publishEvent(new RefundDecisionEvent(
                refund.getRefundId(), payment.id(), payment.paymentReference(),
                refund.getRequestedBy(), refund.getAmount(), true, effectiveNote));
        return refund;
    }

    @Transactional
    public RefundEntity rejectRefund(final UUID refundId, final UUID supportUserId, final String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Rejection reason is required");
        }
        final RefundEntity refund = refunds.findById(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found: " + refundId));
        if (!"PENDING".equalsIgnoreCase(refund.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Refund request has already been processed");
        }
        final Payment payment = payments.findById(refund.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + refund.getPaymentId()));
        final Instant now = clock.instant();
        refund.reject(supportUserId, now);
        refunds.save(refund);
        auditLog.recordAdminAction(supportUserId, "REFUND_REJECTED", "REFUND", refund.getRefundId(),
                reason.trim(), "paymentReference=" + payment.paymentReference());
        events.publishEvent(new RefundDecisionEvent(
                refund.getRefundId(), payment.id(), payment.paymentReference(),
                refund.getRequestedBy(), refund.getAmount(), false, reason.trim()));
        return refund;
    }

    @Transactional(readOnly = true)
    public List<RefundEntity> listForCustomer(final UUID customerId) {
        return refunds.findByRequestedByOrderByCreatedAtDesc(customerId);
    }

    @Transactional(readOnly = true)
    public List<RefundEntity> listAll() {
        return refunds.findAllByOrderByCreatedAtDesc();
    }
}
