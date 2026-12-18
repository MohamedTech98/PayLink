package com.paylink.shared.audit;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, UUID> {

    List<AuditLogEntity> findTop100ByOrderByCreatedAtDesc();

    List<AuditLogEntity> findTop100ByEntityTypeOrderByCreatedAtDesc(String entityType);

    List<AuditLogEntity> findByEntityIdOrderByCreatedAtAsc(UUID entityId);

    boolean existsByLedgerEntryId(UUID ledgerEntryId);
}
