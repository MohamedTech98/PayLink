package com.paylink.accounts.api;

import com.paylink.accounts.persistence.UserEntity;
import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
        UUID userId,
        String fullName,
        String phone,
        String email,
        String role,
        String verificationLevel,
        String accountStatus,
        Instant blockedUntil,
        Instant createdAt) {

    public static AccountResponse from(final UserEntity entity) {
        return new AccountResponse(
                entity.getUserId(),
                entity.getFullName(),
                entity.getPhone(),
                entity.getEmail(),
                entity.getRole(),
                entity.getVerificationLevel(),
                entity.getAccountStatus(),
                entity.getBlockedUntil(),
                entity.getCreatedAt());
    }
}
