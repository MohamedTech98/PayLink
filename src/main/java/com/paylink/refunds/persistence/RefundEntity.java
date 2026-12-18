package com.paylink.refunds.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refunds", schema = "paylink")
public class RefundEntity {

    @Id
    @Column(name = "refund_id", nullable = false)
    private UUID refundId;

    @Column(name = "payment_id", nullable = false)
    private UUID paymentId;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    protected RefundEntity() {
    }

    public RefundEntity(
            final UUID refundId,
            final UUID paymentId,
            final UUID requestedBy,
            final BigDecimal amount,
            final String reason,
            final String status,
            final Instant createdAt) {
        this.refundId = refundId;
        this.paymentId = paymentId;
        this.requestedBy = requestedBy;
        this.amount = amount;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
    }

    public UUID getRefundId() {
        return refundId;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getReason() {
        return reason;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public void approve(final UUID supportUserId, final Instant now) {
        this.status = "APPROVED";
        this.approvedBy = supportUserId;
        this.approvedAt = now;
    }

    public void reject(final UUID supportUserId, final Instant now) {
        this.status = "REJECTED";
        this.approvedBy = supportUserId;
        this.approvedAt = now;
    }
}
