package com.paylink.wallet.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries", schema = "paylink")
public class LedgerEntryEntity {

    @Id
    @Column(name = "entry_id", nullable = false)
    private UUID entryId;

    @Column(name = "wallet_id", nullable = false)
    private UUID walletId;

    @Column(name = "hold_id")
    private UUID holdId;

    @Column(name = "topup_id")
    private UUID topupId;

    @Column(name = "commission_id")
    private UUID commissionId;

    @Column(name = "refund_id")
    private UUID refundId;

    @Column(name = "movement_type", nullable = false, length = 50)
    private String movementType;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "direction", nullable = false, length = 20)
    private String direction;

    @Column(name = "bucket", nullable = false, length = 20)
    private String bucket;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntryEntity() {
    }

    public LedgerEntryEntity(
            final UUID entryId,
            final UUID walletId,
            final UUID holdId,
            final UUID topupId,
            final UUID commissionId,
            final UUID refundId,
            final String movementType,
            final BigDecimal amount,
            final String direction,
            final String bucket,
            final Instant createdAt) {
        this.entryId = entryId;
        this.walletId = walletId;
        this.holdId = holdId;
        this.topupId = topupId;
        this.commissionId = commissionId;
        this.refundId = refundId;
        this.movementType = movementType;
        this.amount = amount;
        this.direction = direction;
        this.bucket = bucket;
        this.createdAt = createdAt;
    }

    public UUID getEntryId() {
        return entryId;
    }

    public UUID getWalletId() {
        return walletId;
    }

    public UUID getHoldId() {
        return holdId;
    }

    public UUID getTopupId() {
        return topupId;
    }

    public UUID getCommissionId() {
        return commissionId;
    }

    public UUID getRefundId() {
        return refundId;
    }

    public String getMovementType() {
        return movementType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getDirection() {
        return direction;
    }

    public String getBucket() {
        return bucket;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
