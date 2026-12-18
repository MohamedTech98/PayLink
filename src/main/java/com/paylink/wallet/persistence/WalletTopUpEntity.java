package com.paylink.wallet.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_topups", schema = "paylink")
public class WalletTopUpEntity {

    @Id
    @Column(name = "topup_id", nullable = false)
    private UUID topupId;

    @Column(name = "wallet_id", nullable = false)
    private UUID walletId;

    @Column(name = "processed_by_agent_id")
    private UUID processedByAgentId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "source", nullable = false, length = 30)
    private String source;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "external_reference", length = 100)
    private String externalReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected WalletTopUpEntity() {
    }

    public WalletTopUpEntity(
            final UUID topupId,
            final UUID walletId,
            final UUID processedByAgentId,
            final BigDecimal amount,
            final String source,
            final String status,
            final String externalReference,
            final Instant createdAt) {
        this.topupId = topupId;
        this.walletId = walletId;
        this.processedByAgentId = processedByAgentId;
        this.amount = amount;
        this.source = source;
        this.status = status;
        this.externalReference = externalReference;
        this.createdAt = createdAt;
    }

    public UUID getTopupId() {
        return topupId;
    }

    public UUID getWalletId() {
        return walletId;
    }

    public UUID getProcessedByAgentId() {
        return processedByAgentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getSource() {
        return source;
    }

    public String getStatus() {
        return status;
    }

    public String getExternalReference() {
        return externalReference;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
