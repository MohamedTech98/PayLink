package com.paylink.accounts;

import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
import com.paylink.shared.api.DuplicateAccountException;
import com.paylink.shared.api.ResourceNotFoundException;
import com.paylink.shared.audit.AuditLogService;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final String DEFAULT_CURRENCY = "EGP";

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final AuditLogService auditLogService;

    public AccountService(
            final UserRepository userRepository,
            final WalletRepository walletRepository,
            final AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public UserEntity registerCustomer(
            final String fullName,
            final String phone,
            final String email,
            final String passwordHash) {
        if (userRepository.existsByPhone(phone)) {
            throw new DuplicateAccountException("An account with this phone number already exists");
        }
        if (email != null && !email.isBlank() && userRepository.existsByEmail(email)) {
            throw new DuplicateAccountException("An account with this email already exists");
        }
        final Instant now = Instant.now();
        final UUID userId = UUID.randomUUID();
        final String effectivePasswordHash;
        if (passwordHash == null || passwordHash.isBlank()) {
            effectivePasswordHash = "PENDING_PASSWORD_HASH";
        } else {
            effectivePasswordHash = passwordHash;
        }
        final UserEntity user = new UserEntity(
                userId,
                fullName,
                phone,
                email,
                effectivePasswordHash,
                "CUSTOMER",
                VerificationLevel.BASIC.name(),
                "ACTIVE",
                null,
                now);
        final UserEntity savedUser = userRepository.save(user);

        final WalletEntity wallet = new WalletEntity(
                UUID.randomUUID(),
                userId,
                DEFAULT_CURRENCY,
                "ACTIVE",
                now);
        walletRepository.save(wallet);

        return savedUser;
    }

    @Transactional(readOnly = true)
    public UserEntity getUser(final UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

    @Transactional
    public UserEntity upgradeVerification(final UUID userId, final UUID actorId) {
        final UserEntity user = getUser(userId);
        if (VerificationLevel.VERIFIED.name().equals(user.getVerificationLevel())) {
            return user;
        }
        user.upgradeVerification(VerificationLevel.VERIFIED.name(), Instant.now());
        final UserEntity saved = userRepository.save(user);
        auditLogService.recordAdminAction(
                actorId,
                "ACCOUNT_VERIFIED",
                "USER",
                userId,
                "Upgraded verification level from BASIC to VERIFIED",
                null);
        return saved;
    }

    @Transactional
    public UserEntity blockAccount(
            final UUID userId,
            final String reason,
            final Instant blockedUntil,
            final UUID actorId) {
        final UserEntity user = getUser(userId);
        user.block(blockedUntil, Instant.now());
        final UserEntity saved = userRepository.save(user);
        auditLogService.recordAdminAction(
                actorId,
                "ACCOUNT_BLOCKED",
                "USER",
                userId,
                reason,
                null);
        return saved;
    }

    @Transactional
    public UserEntity unblockAccount(final UUID userId, final String reason, final UUID actorId) {
        final UserEntity user = getUser(userId);
        user.unblock(Instant.now());
        final UserEntity saved = userRepository.save(user);
        auditLogService.recordAdminAction(
                actorId,
                "ACCOUNT_UNBLOCKED",
                "USER",
                userId,
                reason,
                null);
        return saved;
    }
}
