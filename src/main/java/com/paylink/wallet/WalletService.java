package com.paylink.wallet;

import com.paylink.shared.api.ResourceNotFoundException;
import com.paylink.shared.audit.AuditLogService;
import com.paylink.wallet.persistence.HoldEntity;
import com.paylink.wallet.persistence.HoldRepository;
import com.paylink.wallet.persistence.LedgerEntryEntity;
import com.paylink.wallet.persistence.LedgerEntryRepository;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import com.paylink.wallet.persistence.WalletTopUpEntity;
import com.paylink.wallet.persistence.WalletTopUpRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletService {

    private final WalletRepository walletRepository;
    private final WalletTopUpRepository topUpRepository;
    private final HoldRepository holdRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditLogService auditLogService;
    private final Map<String, TopUpMethodStrategy> topUpStrategies;

    public WalletService(
            final WalletRepository walletRepository,
            final WalletTopUpRepository topUpRepository,
            final HoldRepository holdRepository,
            final LedgerEntryRepository ledgerEntryRepository,
            final AuditLogService auditLogService,
            final List<TopUpMethodStrategy> strategies) {
        this.walletRepository = walletRepository;
        this.topUpRepository = topUpRepository;
        this.holdRepository = holdRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.auditLogService = auditLogService;
        this.topUpStrategies = new HashMap<>();
        for (final TopUpMethodStrategy strategy : strategies) {
            this.topUpStrategies.put(strategy.methodCode().toUpperCase(Locale.ROOT), strategy);
        }
    }

    @Transactional(readOnly = true)
    public WalletBalanceSnapshot getWalletBalance(final UUID userId) {
        final WalletEntity wallet = findWalletByUserId(userId);
        final BigDecimal available = scale(ledgerEntryRepository.sumAvailableBalance(wallet.getWalletId()));
        final BigDecimal held = scale(ledgerEntryRepository.sumHeldBalance(wallet.getWalletId()));
        return new WalletBalanceSnapshot(wallet.getWalletId(), userId, wallet.getCurrency(), available, held);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntryEntity> getLedger(final UUID userId) {
        final WalletEntity wallet = findWalletByUserId(userId);
        return ledgerEntryRepository.findByWalletIdOrderByCreatedAtAsc(wallet.getWalletId());
    }

    @Transactional
    public WalletBalanceSnapshot topUp(
            final UUID userId,
            final BigDecimal amount,
            final String source,
            final String externalReference,
            final UUID processedByAgentId) {
        final TopUpMethodStrategy strategy = resolveStrategy(source);
        strategy.validate(amount, externalReference, processedByAgentId);

        final WalletEntity wallet = findWalletWithLock(userId);
        final Instant now = Instant.now();
        final BigDecimal scaledAmount = scale(amount);
        final UUID topUpId = UUID.randomUUID();

        final WalletTopUpEntity topUp = new WalletTopUpEntity(
                topUpId,
                wallet.getWalletId(),
                processedByAgentId,
                scaledAmount,
                strategy.methodCode(),
                "COMPLETED",
                externalReference,
                now);
        topUpRepository.save(topUp);

        final UUID entryId = UUID.randomUUID();
        final LedgerEntryEntity entry = new LedgerEntryEntity(
                entryId,
                wallet.getWalletId(),
                null,
                topUpId,
                null,
                null,
                LedgerEntryType.TOP_UP.name(),
                scaledAmount,
                "CREDIT",
                "AVAILABLE",
                now);
        ledgerEntryRepository.save(entry);

        final UUID actorId;
        if (processedByAgentId != null) {
            actorId = processedByAgentId;
        } else {
            actorId = userId;
        }
        auditLogService.recordFinancialAudit(
                entryId,
                actorId,
                "WALLET_TOP_UP",
                "WALLET",
                wallet.getWalletId(),
                "Top-up via " + strategy.methodCode(),
                null);

        wallet.touch(now);
        walletRepository.save(wallet);

        final BigDecimal available = scale(ledgerEntryRepository.sumAvailableBalance(wallet.getWalletId()));
        final BigDecimal held = scale(ledgerEntryRepository.sumHeldBalance(wallet.getWalletId()));
        return new WalletBalanceSnapshot(wallet.getWalletId(), userId, wallet.getCurrency(), available, held);
    }

    @Transactional
    public HoldEntity placeHold(final UUID userId, final UUID paymentId, final BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Hold amount must be greater than zero");
        }
        final WalletEntity wallet = findWalletWithLock(userId);
        final BigDecimal scaledAmount = scale(amount);
        final BigDecimal available = scale(ledgerEntryRepository.sumAvailableBalance(wallet.getWalletId()));
        if (available.compareTo(scaledAmount) < 0) {
            throw new InsufficientFundsException("Insufficient available balance for payment: " + paymentId);
        }

        final Instant now = Instant.now();
        final UUID holdId = UUID.randomUUID();
        final HoldEntity hold = new HoldEntity(holdId, paymentId, scaledAmount, "ACTIVE", now);
        holdRepository.save(hold);

        final UUID entryId = UUID.randomUUID();
        final LedgerEntryEntity entry = new LedgerEntryEntity(
                entryId,
                wallet.getWalletId(),
                holdId,
                null,
                null,
                null,
                LedgerEntryType.HOLD.name(),
                scaledAmount,
                "DEBIT",
                "AVAILABLE",
                now);
        ledgerEntryRepository.save(entry);

        auditLogService.recordFinancialAudit(
                entryId,
                userId,
                "WALLET_HOLD_PLACED",
                "HOLD",
                holdId,
                "Funds held for payment " + paymentId,
                null);

        wallet.touch(now);
        walletRepository.save(wallet);
        return hold;
    }

    @Transactional
    public HoldEntity captureHold(final UUID userId, final UUID paymentId) {
        final WalletEntity wallet = findWalletWithLock(userId);
        final HoldEntity hold = holdRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Hold not found for payment: " + paymentId));
        if (!"ACTIVE".equals(hold.getStatus())) {
            throw new IllegalStateException("Hold is not ACTIVE for payment: " + paymentId);
        }

        final Instant now = Instant.now();
        hold.markCaptured(now);
        holdRepository.save(hold);

        final UUID entryId = UUID.randomUUID();
        final LedgerEntryEntity entry = new LedgerEntryEntity(
                entryId,
                wallet.getWalletId(),
                hold.getHoldId(),
                null,
                null,
                null,
                LedgerEntryType.CAPTURE.name(),
                hold.getAmount(),
                "DEBIT",
                "HELD",
                now);
        ledgerEntryRepository.save(entry);

        auditLogService.recordFinancialAudit(
                entryId,
                userId,
                "WALLET_HOLD_CAPTURED",
                "HOLD",
                hold.getHoldId(),
                "Funds captured for payment " + paymentId,
                null);

        wallet.touch(now);
        walletRepository.save(wallet);
        return hold;
    }

    @Transactional
    public HoldEntity releaseHold(final UUID userId, final UUID paymentId) {
        final WalletEntity wallet = findWalletWithLock(userId);
        final HoldEntity hold = holdRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Hold not found for payment: " + paymentId));
        if ("RELEASED".equals(hold.getStatus())) {
            return hold;
        }
        if (!"ACTIVE".equals(hold.getStatus())) {
            throw new IllegalStateException("Cannot release hold in status " + hold.getStatus());
        }

        final Instant now = Instant.now();
        hold.markReleased(now);
        holdRepository.save(hold);

        final UUID entryId = UUID.randomUUID();
        final LedgerEntryEntity entry = new LedgerEntryEntity(
                entryId,
                wallet.getWalletId(),
                hold.getHoldId(),
                null,
                null,
                null,
                LedgerEntryType.RELEASE.name(),
                hold.getAmount(),
                "CREDIT",
                "AVAILABLE",
                now);
        ledgerEntryRepository.save(entry);

        auditLogService.recordFinancialAudit(
                entryId,
                userId,
                "WALLET_HOLD_RELEASED",
                "HOLD",
                hold.getHoldId(),
                "Funds released for payment " + paymentId,
                null);

        wallet.touch(now);
        walletRepository.save(wallet);
        return hold;
    }

    private TopUpMethodStrategy resolveStrategy(final String source) {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("Top-up source must not be blank");
        }
        final TopUpMethodStrategy strategy = topUpStrategies.get(source.toUpperCase(Locale.ROOT));
        if (strategy == null) {
            throw new IllegalArgumentException("Unsupported top-up source: " + source);
        }
        return strategy;
    }

    private WalletEntity findWalletByUserId(final UUID userId) {
        return walletRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user: " + userId));
    }

    private WalletEntity findWalletWithLock(final UUID userId) {
        return walletRepository.findByUserIdWithOptimisticLock(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user: " + userId));
    }

    private static BigDecimal scale(final BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
