package com.paylink.wallet.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "holds", schema = "paylink")
public class HoldEntity {

    @Id
    @Column(name = "hold_id", nullable = false)
    private UUID holdId;

    @Column(name = "payment_id", nullable = false, unique = true)
    private UUID paymentId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    @Column(name = "captured_at")
    private Instant capturedAt;

    protected HoldEntity() {
    }

    public HoldEntity(
            final UUID holdId,
            final UUID paymentId,
            final BigDecimal amount,
            final String status,
            final Instant createdAt) {
        this.holdId = holdId;
        this.paymentId = paymentId;
        this.amount = amount;
        this.status = status;
        this.createdAt = createdAt;
    }

    public UUID getHoldId() {
        return holdId;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void markCaptured(final Instant now) {
        this.status = "CAPTURED";
        this.capturedAt = now;
        this.updatedAt = now;
    }

    public void markReleased(final Instant now) {
        this.status = "RELEASED";
        this.releasedAt = now;
        this.updatedAt = now;
    }
}
