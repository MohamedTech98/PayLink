package com.paylink.fees.persistence;

import com.paylink.fees.AgentWalletCreditPort;
import com.paylink.shared.api.ResourceNotFoundException;
import com.paylink.shared.audit.AuditLogService;
import com.paylink.wallet.persistence.LedgerEntryEntity;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Credits agent commissions directly to the shared wallet ledger inside the payment transaction. */
@Component
public class JpaAgentWalletCreditAdapter implements AgentWalletCreditPort {
    private static final String REFERENCE_PREFIX = "PAYMENT-COMMISSION-";

    private final CommissionJpaRepository commissions;
    private final CommissionLedgerEntryRepository ledgerEntries;
    private final WalletRepository wallets;
    private final AuditLogService auditLog;

    public JpaAgentWalletCreditAdapter(
            final CommissionJpaRepository commissions,
            final CommissionLedgerEntryRepository ledgerEntries,
            final WalletRepository wallets,
            final AuditLogService auditLog) {
        this.commissions = commissions;
        this.ledgerEntries = ledgerEntries;
        this.wallets = wallets;
        this.auditLog = auditLog;
    }

    @Override
    @Transactional
    public void creditAvailable(final UUID agentId, final BigDecimal amount, final String reference) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Commission amount must be greater than zero");
        }
        if (reference == null || !reference.startsWith(REFERENCE_PREFIX)) {
            throw new IllegalArgumentException("Invalid commission reference");
        }
        final UUID paymentId;
        try {
            paymentId = UUID.fromString(reference.substring(REFERENCE_PREFIX.length()));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Commission reference contains an invalid payment id", exception);
        }

        final CommissionEntity commission = commissions.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Commission not found for payment: " + paymentId));
        if (!commission.getAgentId().equals(agentId)
                || commission.getAmount().compareTo(amount) != 0) {
            throw new IllegalStateException("Commission credit does not match the persisted commission");
        }
        if (ledgerEntries.existsByCommissionId(commission.getCommissionId())) {
            return;
        }

        final WalletEntity wallet = wallets.findByUserIdWithOptimisticLock(agentId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for agent: " + agentId));
        final Instant now = Instant.now();
        final UUID entryId = UUID.randomUUID();
        ledgerEntries.save(new LedgerEntryEntity(
                entryId,
                wallet.getWalletId(),
                null,
                null,
                commission.getCommissionId(),
                null,
                "COMMISSION",
                amount,
                "CREDIT",
                "AVAILABLE",
                now));
        auditLog.recordFinancialAudit(
                entryId,
                agentId,
                "AGENT_COMMISSION_CREDITED",
                "COMMISSION",
                commission.getCommissionId(),
                "Agent commission for payment " + paymentId,
                reference);
        wallet.touch(now);
        wallets.save(wallet);
    }
}
