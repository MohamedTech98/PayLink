package com.paylink.shared.config;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SystemConfigService {

    private final SystemConfigRepository repository;
    private final PayLinkProperties defaults;

    public SystemConfigService(
            final SystemConfigRepository repository,
            final PayLinkProperties defaults) {
        this.repository = repository;
        this.defaults = defaults;
    }

    @Transactional(readOnly = true)
    public BigDecimal getDecimal(final String configKey, final BigDecimal defaultValue) {
        final Optional<SystemConfigEntity> stored = repository.findById(configKey);
        if (stored.isPresent()) {
            return new BigDecimal(stored.get().getConfigValue());
        }
        return defaultValue;
    }

    @Transactional(readOnly = true)
    public int getInt(final String configKey, final int defaultValue) {
        final Optional<SystemConfigEntity> stored = repository.findById(configKey);
        if (stored.isPresent()) {
            return Integer.parseInt(stored.get().getConfigValue());
        }
        return defaultValue;
    }

    @Transactional(readOnly = true)
    public String getString(final String configKey, final String defaultValue) {
        final Optional<SystemConfigEntity> stored = repository.findById(configKey);
        if (stored.isPresent()) {
            return stored.get().getConfigValue();
        }
        return defaultValue;
    }

    @Transactional(readOnly = true)
    public PayLinkProperties getDefaults() {
        return defaults;
    }

    @Transactional
    public SystemConfigEntity upsert(final String configKey, final String configValue, final UUID updatedBy) {
        if (configKey == null || configKey.isBlank()) {
            throw new IllegalArgumentException("configKey must not be blank");
        }
        if (configValue == null || configValue.isBlank()) {
            throw new IllegalArgumentException("configValue must not be blank");
        }
        final Instant now = Instant.now();
        final Optional<SystemConfigEntity> existing = repository.findById(configKey);
        if (existing.isPresent()) {
            final SystemConfigEntity entity = existing.get();
            entity.updateValue(configValue, now, updatedBy);
            return repository.save(entity);
        }
        final SystemConfigEntity created = new SystemConfigEntity(configKey, configValue, now, updatedBy);
        return repository.save(created);
    }
}
