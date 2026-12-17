package com.paylink.shared.audit;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private final AuditLogRepository repository;

    public AuditLogService(final AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AuditLogEntity recordFinancialAudit(
            final UUID ledgerEntryId,
            final UUID actorId,
            final String action,
            final String entityType,
            final UUID entityId,
            final String reason,
            final String details) {
        if (ledgerEntryId == null) {
            throw new IllegalArgumentException("ledgerEntryId must not be null for financial audit entries");
        }
        return saveEntry(ledgerEntryId, actorId, action, entityType, entityId, reason, details);
    }

    @Transactional
    public AuditLogEntity recordAdminAction(
            final UUID actorId,
            final String action,
            final String entityType,
            final UUID entityId,
            final String reason,
            final String details) {
        return saveEntry(null, actorId, action, entityType, entityId, reason, details);
    }

    private AuditLogEntity saveEntry(
            final UUID ledgerEntryId,
            final UUID actorId,
            final String action,
            final String entityType,
            final UUID entityId,
            final String reason,
            final String details) {
        if (action == null || action.isBlank()) {
            throw new IllegalArgumentException("action must not be blank");
        }
        if (entityType == null || entityType.isBlank()) {
            throw new IllegalArgumentException("entityType must not be blank");
        }
        if (entityId == null) {
            throw new IllegalArgumentException("entityId must not be null");
        }
        final AuditLogEntity entry = new AuditLogEntity(
                UUID.randomUUID(),
                ledgerEntryId,
                actorId,
                action,
                entityType,
                entityId,
                reason,
                details,
                Instant.now());
        return repository.save(entry);
    }
}
