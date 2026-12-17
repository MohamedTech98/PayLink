package com.paylink.wallet.api;

import com.paylink.wallet.persistence.LedgerEntryEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LedgerEntryResponse(
        UUID entryId,
        UUID walletId,
        UUID holdId,
        UUID topupId,
        UUID commissionId,
        UUID refundId,
        String movementType,
        BigDecimal amount,
        String direction,
        String bucket,
        Instant createdAt) {

    public static LedgerEntryResponse from(final LedgerEntryEntity entity) {
        return new LedgerEntryResponse(
                entity.getEntryId(),
                entity.getWalletId(),
                entity.getHoldId(),
                entity.getTopupId(),
                entity.getCommissionId(),
                entity.getRefundId(),
                entity.getMovementType(),
                entity.getAmount(),
                entity.getDirection(),
                entity.getBucket(),
                entity.getCreatedAt());
    }
}
