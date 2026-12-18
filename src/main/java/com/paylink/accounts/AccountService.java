package com.paylink.accounts;

import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
import com.paylink.shared.api.DuplicateAccountException;
import com.paylink.shared.api.ResourceNotFoundException;
import com.paylink.shared.audit.AuditLogService;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {

    public static final String EGYPT_PHONE_REGEX = "^01\\d{9}$";
    public static final String PHONE_VALIDATION_MESSAGE =
            "Phone number must be 11 digits starting with 01 (e.g. 01012345678)";

    private static final String DEFAULT_CURRENCY = "EGP";
    private static final Set<String> ALLOWED_STAFF_ROLES = Set.of("AGENT", "SUPPORT", "ADMIN");
    private static final Pattern EGYPT_PHONE_PATTERN = Pattern.compile(EGYPT_PHONE_REGEX);

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final AuditLogService auditLogService;
    private final PasswordEncoder passwordEncoder;

    public AccountService(
            final UserRepository userRepository,
            final WalletRepository walletRepository,
            final AuditLogService auditLogService) {
        this(userRepository, walletRepository, auditLogService, new BCryptPasswordEncoder());
    }

    @Autowired
    public AccountService(
            final UserRepository userRepository,
            final WalletRepository walletRepository,
            final AuditLogService auditLogService,
            final PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.auditLogService = auditLogService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UserEntity registerCustomer(
            final String fullName,
            final String phone,
            final String email,
            final String passwordOrHash) {
        return createUserWithWallet(
                fullName, phone, email, passwordOrHash, "CUSTOMER", VerificationLevel.BASIC.name());
    }

    @Transactional
    public UserEntity createStaffOrAgentAccount(
            final String fullName,
            final String phone,
            final String email,
            final String rawPassword,
            final String role,
            final UUID actorId) {
        if (role == null || !ALLOWED_STAFF_ROLES.contains(role.trim().toUpperCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Role must be AGENT, SUPPORT, or ADMIN");
        }
        if (rawPassword == null || rawPassword.length() < 6) {
            throw new IllegalArgumentException("Password must be at least 6 characters");
        }
        final String normalizedRole = role.trim().toUpperCase(Locale.ROOT);
        final UserEntity saved = createUserWithWallet(
                fullName, phone, email, rawPassword, normalizedRole, VerificationLevel.VERIFIED.name());
        auditLogService.recordAdminAction(
                actorId,
                "STAFF_ACCOUNT_CREATED",
                "USER",
                saved.getUserId(),
                "Provisioned " + normalizedRole + " account",
                "phone=" + saved.getPhone());
        return saved;
    }

    @Transactional(readOnly = true)
    public UserEntity authenticate(final String phone, final String rawPassword) {
        if (phone == null || phone.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid phone or password");
        }
        final UserEntity user = userRepository.findByPhone(phone.trim())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Invalid phone or password"));
        final String storedHash = user.getPasswordHash();
        if (storedHash == null || !passwordEncoder.matches(rawPassword, storedHash)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid phone or password");
        }
        return user;
    }

    @Transactional(readOnly = true)
    public UserEntity getUser(final UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

    @Transactional(readOnly = true)
    public UserEntity getByPhone(final String phone) {
        return userRepository.findByPhone(phone.trim())
                .orElseThrow(() -> new ResourceNotFoundException("User not found for phone: " + phone));
    }

    @Transactional(readOnly = true)
    public List<UserEntity> listUsers(final String role) {
        if (role != null && !role.isBlank()) {
            return userRepository.findByRoleOrderByCreatedAtDesc(role.trim().toUpperCase(Locale.ROOT));
        }
        return userRepository.findAllByOrderByCreatedAtDesc();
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

    private UserEntity createUserWithWallet(
            final String fullName,
            final String phone,
            final String email,
            final String passwordOrHash,
            final String role,
            final String verificationLevel) {
        final String cleanPhone;
        if (phone == null) {
            cleanPhone = "";
        } else {
            cleanPhone = phone.trim();
        }
        if (!EGYPT_PHONE_PATTERN.matcher(cleanPhone).matches()) {
            throw new IllegalArgumentException(PHONE_VALIDATION_MESSAGE);
        }
        if (userRepository.existsByPhone(cleanPhone)) {
            throw new DuplicateAccountException("An account with this phone number already exists");
        }
        final String cleanEmail;
        if (email != null && !email.isBlank()) {
            cleanEmail = email.trim();
            if (userRepository.existsByEmail(cleanEmail)) {
                throw new DuplicateAccountException("An account with this email already exists");
            }
        } else {
            cleanEmail = null;
        }
        final Instant now = Instant.now();
        final UUID userId = UUID.randomUUID();
        final String effectivePasswordHash = encodeIfRaw(passwordOrHash);
        final UserEntity user = new UserEntity(
                userId,
                fullName.trim(),
                cleanPhone,
                cleanEmail,
                effectivePasswordHash,
                role,
                verificationLevel,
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

    private String encodeIfRaw(final String passwordOrHash) {
        if (passwordOrHash == null || passwordOrHash.isBlank()) {
            return "PENDING_PASSWORD_HASH";
        }
        if (passwordOrHash.startsWith("$2a$")
                || passwordOrHash.startsWith("$2b$")
                || passwordOrHash.startsWith("$2y$")) {
            return passwordOrHash;
        }
        return passwordEncoder.encode(passwordOrHash);
    }
}
