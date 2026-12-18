package com.paylink.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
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
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WalletServiceTest {

    private WalletRepository walletRepository;
    private WalletTopUpRepository topUpRepository;
    private HoldRepository holdRepository;
    private LedgerEntryRepository ledgerEntryRepository;
    private AuditLogService auditLogService;
    private UserRepository userRepository;
    private WalletService walletService;

    @BeforeEach
    void setUp() {
        walletRepository = mock(WalletRepository.class);
        topUpRepository = mock(WalletTopUpRepository.class);
        holdRepository = mock(HoldRepository.class);
        ledgerEntryRepository = mock(LedgerEntryRepository.class);
        auditLogService = mock(AuditLogService.class);
        userRepository = mock(UserRepository.class);

        final List<TopUpMethodStrategy> strategies = List.of(
                new SimulatedCardTopUpStrategy(),
                new AgentCashTopUpStrategy(userRepository));
        walletService = new WalletService(
                walletRepository,
                topUpRepository,
                holdRepository,
                ledgerEntryRepository,
                auditLogService,
                strategies);
    }

    @Test
    @DisplayName("FR-4: SIMULATED_CARD top-up saves topUp, appends ledger entry, and records financial audit")
    void simulatedCardTopUpSucceeds() {
        final UUID userId = UUID.randomUUID();
        final UUID walletId = UUID.randomUUID();
        final WalletEntity wallet = new WalletEntity(walletId, userId, "EGP", "ACTIVE", Instant.now());

        when(walletRepository.findByUserIdWithOptimisticLock(userId)).thenReturn(Optional.of(wallet));
        when(ledgerEntryRepository.sumAvailableBalance(walletId)).thenReturn(new BigDecimal("500.00"));
        when(ledgerEntryRepository.sumHeldBalance(walletId)).thenReturn(BigDecimal.ZERO);

        final WalletBalanceSnapshot result = walletService.topUp(
                userId, new BigDecimal("500.00"), "SIMULATED_CARD", "CARD-REF-001", null);

        assertThat(result.availableBalance()).isEqualByComparingTo("500.00");
        verify(topUpRepository).save(any(WalletTopUpEntity.class));

        final ArgumentCaptor<LedgerEntryEntity> entryCaptor = ArgumentCaptor.forClass(LedgerEntryEntity.class);
        verify(ledgerEntryRepository).save(entryCaptor.capture());
        final LedgerEntryEntity savedEntry = entryCaptor.getValue();
        assertThat(savedEntry.getTopupId()).isNotNull();
        assertThat(savedEntry.getHoldId()).isNull();
        assertThat(savedEntry.getCommissionId()).isNull();
        assertThat(savedEntry.getRefundId()).isNull();

        verify(auditLogService).recordFinancialAudit(
                eq(savedEntry.getEntryId()),
                eq(userId),
                eq("WALLET_TOP_UP"),
                eq("WALLET"),
                eq(walletId),
                any(),
                eq(null));
    }

    @Test
    @DisplayName("FR-4: AGENT_CASH top-up verifies actor has AGENT role")
    void agentCashTopUpValidatesAgentRole() {
        final UUID userId = UUID.randomUUID();
        final UUID agentId = UUID.randomUUID();
        final UUID walletId = UUID.randomUUID();
        final WalletEntity wallet = new WalletEntity(walletId, userId, "EGP", "ACTIVE", Instant.now());
        final UserEntity agent = new UserEntity(
                agentId, "Agent Bob", "01099999999", null,
                "hashed", "AGENT", null, "ACTIVE", null, Instant.now());

        when(userRepository.findById(agentId)).thenReturn(Optional.of(agent));
        when(walletRepository.findByUserIdWithOptimisticLock(userId)).thenReturn(Optional.of(wallet));
        when(ledgerEntryRepository.sumAvailableBalance(walletId)).thenReturn(new BigDecimal("250.00"));
        when(ledgerEntryRepository.sumHeldBalance(walletId)).thenReturn(BigDecimal.ZERO);

        final WalletBalanceSnapshot result = walletService.topUp(
                userId, new BigDecimal("250.00"), "AGENT_CASH", null, agentId);

        assertThat(result.availableBalance()).isEqualByComparingTo("250.00");
        verify(auditLogService).recordFinancialAudit(
                any(UUID.class), eq(agentId), eq("WALLET_TOP_UP"), eq("WALLET"), eq(walletId), any(), eq(null));
    }

    @Test
    @DisplayName("FR-4: unsupported top-up source is rejected with IllegalArgumentException")
    void unsupportedTopUpSourceThrows() {
        assertThatThrownBy(() -> walletService.topUp(
                UUID.randomUUID(), new BigDecimal("100.00"), "UNKNOWN_METHOD", "REF", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("FR-12: placeHold rejects when available balance is insufficient")
    void placeHoldRejectsInsufficientFunds() {
        final UUID userId = UUID.randomUUID();
        final UUID walletId = UUID.randomUUID();
        final WalletEntity wallet = new WalletEntity(walletId, userId, "EGP", "ACTIVE", Instant.now());

        when(walletRepository.findByUserIdWithOptimisticLock(userId)).thenReturn(Optional.of(wallet));
        when(ledgerEntryRepository.sumAvailableBalance(walletId)).thenReturn(new BigDecimal("100.00"));

        assertThatThrownBy(() -> walletService.placeHold(userId, UUID.randomUUID(), new BigDecimal("150.00")))
                .isInstanceOf(InsufficientFundsException.class);
    }

    @Test
    @DisplayName("FR-12: placeHold saves HoldEntity, appends HOLD ledger entry, and records financial audit")
    void placeHoldSucceeds() {
        final UUID userId = UUID.randomUUID();
        final UUID walletId = UUID.randomUUID();
        final UUID paymentId = UUID.randomUUID();
        final WalletEntity wallet = new WalletEntity(walletId, userId, "EGP", "ACTIVE", Instant.now());

        when(walletRepository.findByUserIdWithOptimisticLock(userId)).thenReturn(Optional.of(wallet));
        when(ledgerEntryRepository.sumAvailableBalance(walletId)).thenReturn(new BigDecimal("500.00"));

        final HoldEntity hold = walletService.placeHold(userId, paymentId, new BigDecimal("352.50"));

        assertThat(hold.getStatus()).isEqualTo("ACTIVE");
        assertThat(hold.getAmount()).isEqualByComparingTo("352.50");
        verify(holdRepository).save(any(HoldEntity.class));
        verify(ledgerEntryRepository).save(any(LedgerEntryEntity.class));
        verify(auditLogService).recordFinancialAudit(
                any(UUID.class), eq(userId), eq("WALLET_HOLD_PLACED"), eq("HOLD"), eq(hold.getHoldId()), any(), eq(null));
    }
}
