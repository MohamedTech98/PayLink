package com.paylink.fees.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** JPA mapping for Member 1's paylink.commissions table. */
@Entity
@Table(name = "commissions", schema = "paylink")
public class CommissionEntity {

    @Id
    @Column(name = "commission_id", nullable = false)
    private UUID commissionId;

    @Column(name = "payment_id", nullable = false, unique = true)
    private UUID paymentId;

    @Column(name = "agent_id", nullable = false)
    private UUID agentId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "credited_at")
    private Instant creditedAt;

    protected CommissionEntity() {
    }

    public CommissionEntity(
            final UUID commissionId,
            final UUID paymentId,
            final UUID agentId,
            final BigDecimal amount,
            final Instant createdAt) {
        this.commissionId = commissionId;
        this.paymentId = paymentId;
        this.agentId = agentId;
        this.amount = amount;
        this.status = "CREDITED";
        this.createdAt = createdAt;
        this.creditedAt = createdAt;
    }

    public UUID getCommissionId() {
        return commissionId;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public UUID getAgentId() {
        return agentId;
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

    public Instant getCreditedAt() {
        return creditedAt;
    }
}
