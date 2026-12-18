package com.paylink.accounts.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users", schema = "paylink")
public class UserEntity {

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "phone", nullable = false, length = 30, unique = true)
    private String phone;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "role", nullable = false, length = 30)
    private String role;

    @Column(name = "verification_level", length = 30)
    private String verificationLevel;

    @Column(name = "account_status", nullable = false, length = 30)
    private String accountStatus;

    @Column(name = "blocked_until")
    private Instant blockedUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected UserEntity() {
    }

    public UserEntity(
            final UUID userId,
            final String fullName,
            final String phone,
            final String email,
            final String passwordHash,
            final String role,
            final String verificationLevel,
            final String accountStatus,
            final Instant blockedUntil,
            final Instant createdAt) {
        this.userId = userId;
        this.fullName = fullName;
        this.phone = phone;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.verificationLevel = verificationLevel;
        this.accountStatus = accountStatus;
        this.blockedUntil = blockedUntil;
        this.createdAt = createdAt;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhone() {
        return phone;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRole() {
        return role;
    }

    public String getVerificationLevel() {
        return verificationLevel;
    }

    public String getAccountStatus() {
        return accountStatus;
    }

    public Instant getBlockedUntil() {
        return blockedUntil;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void upgradeVerification(final String newLevel, final Instant now) {
        this.verificationLevel = newLevel;
        this.updatedAt = now;
    }

    public void block(final Instant until, final Instant now) {
        this.accountStatus = "BLOCKED";
        this.blockedUntil = until;
        this.updatedAt = now;
    }

    public void unblock(final Instant now) {
        this.accountStatus = "ACTIVE";
        this.blockedUntil = null;
        this.updatedAt = now;
    }
}
