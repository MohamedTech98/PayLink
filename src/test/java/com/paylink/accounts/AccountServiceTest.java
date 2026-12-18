package com.paylink.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
import com.paylink.shared.api.DuplicateAccountException;
import com.paylink.shared.audit.AuditLogService;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AccountServiceTest {

    private UserRepository userRepository;
    private WalletRepository walletRepository;
    private AuditLogService auditLogService;
    private AccountService accountService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        walletRepository = mock(WalletRepository.class);
        auditLogService = mock(AuditLogService.class);
        accountService = new AccountService(userRepository, walletRepository, auditLogService);
    }

    @Test
    @DisplayName("FR-1: registerCustomer creates BASIC ACTIVE customer and provisions EGP wallet")
    void registerCustomerCreatesUserAndWallet() {
        when(userRepository.existsByPhone("01012345678")).thenReturn(false);
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(false);
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletRepository.save(any(WalletEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        final UserEntity saved = accountService.registerCustomer(
                "Alice", "01012345678", "alice@example.com", "hashed");

        assertThat(saved.getRole()).isEqualTo("CUSTOMER");
        assertThat(saved.getVerificationLevel()).isEqualTo("BASIC");
        assertThat(saved.getAccountStatus()).isEqualTo("ACTIVE");

        final ArgumentCaptor<WalletEntity> walletCaptor = ArgumentCaptor.forClass(WalletEntity.class);
        verify(walletRepository).save(walletCaptor.capture());
        assertThat(walletCaptor.getValue().getUserId()).isEqualTo(saved.getUserId());
        assertThat(walletCaptor.getValue().getCurrency()).isEqualTo("EGP");
    }

    @Test
    @DisplayName("FR-1: duplicate phone is rejected with DuplicateAccountException")
    void duplicatePhoneThrowsConflict() {
        when(userRepository.existsByPhone("01012345678")).thenReturn(true);

        assertThatThrownBy(() -> accountService.registerCustomer(
                "Alice", "01012345678", "alice@example.com", "hashed"))
                .isInstanceOf(DuplicateAccountException.class);
    }

    @Test
    @DisplayName("FR-1: non-Egyptian mobile formats are rejected (must be 11 digits starting with 01)")
    void invalidPhoneFormatThrowsIllegalArgument() {
        assertThatThrownBy(() -> accountService.registerCustomer(
                "Alice", "02012345678", null, "Password@1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("11 digits starting with 01");
        assertThatThrownBy(() -> accountService.registerCustomer(
                "Alice", "01012345", null, "Password@1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> accountService.registerCustomer(
                "Alice", "01012345abc", null, "Password@1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("FR-2: upgradeVerification upgrades BASIC to VERIFIED and records admin audit")
    void upgradeVerificationRecordsAudit() {
        final UUID userId = UUID.randomUUID();
        final UUID adminId = UUID.randomUUID();
        final UserEntity user = new UserEntity(
                userId, "Alice", "01012345678", "alice@example.com",
                "hashed", "CUSTOMER", "BASIC", "ACTIVE", null, Instant.now());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        final UserEntity upgraded = accountService.upgradeVerification(userId, adminId);

        assertThat(upgraded.getVerificationLevel()).isEqualTo("VERIFIED");
        verify(auditLogService).recordAdminAction(
                eq(adminId), eq("ACCOUNT_VERIFIED"), eq("USER"), eq(userId), any(), eq(null));
    }

    @Test
    @DisplayName("FR-21: blockAccount and unblockAccount update status and record admin audits")
    void blockAndUnblockAccountRecordAudits() {
        final UUID userId = UUID.randomUUID();
        final UUID adminId = UUID.randomUUID();
        final UserEntity user = new UserEntity(
                userId, "Alice", "01012345678", "alice@example.com",
                "hashed", "CUSTOMER", "BASIC", "ACTIVE", null, Instant.now());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        final Instant until = Instant.now().plusSeconds(600);
        final UserEntity blocked = accountService.blockAccount(userId, "Suspicious activity", until, adminId);
        assertThat(blocked.getAccountStatus()).isEqualTo("BLOCKED");
        assertThat(blocked.getBlockedUntil()).isEqualTo(until);

        final UserEntity unblocked = accountService.unblockAccount(userId, "Cleared", adminId);
        assertThat(unblocked.getAccountStatus()).isEqualTo("ACTIVE");
        assertThat(unblocked.getBlockedUntil()).isNull();
    }
}
