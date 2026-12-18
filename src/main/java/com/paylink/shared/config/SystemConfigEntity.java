package com.paylink.shared.config;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "system_configs", schema = "paylink")
public class SystemConfigEntity {

    @Id
    @Column(name = "config_key", nullable = false, length = 100)
    private String configKey;

    @Column(name = "config_value", nullable = false, length = 255)
    private String configValue;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    protected SystemConfigEntity() {
    }

    public SystemConfigEntity(
            final String configKey,
            final String configValue,
            final Instant updatedAt,
            final UUID updatedBy) {
        this.configKey = configKey;
        this.configValue = configValue;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    public String getConfigKey() {
        return configKey;
    }

    public String getConfigValue() {
        return configValue;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public void updateValue(final String newValue, final Instant timestamp, final UUID actorId) {
        this.configValue = newValue;
        this.updatedAt = timestamp;
        this.updatedBy = actorId;
    }
}
