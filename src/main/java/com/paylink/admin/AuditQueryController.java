package com.paylink.admin;

import com.paylink.shared.audit.AuditLogEntity;
import com.paylink.shared.audit.AuditLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@Tag(name = "Audit Logs", description = "Immutable financial and administrative audit trail")
public class AuditQueryController {

    private final AuditLogRepository repository;

    public AuditQueryController(final AuditLogRepository repository) {
        this.repository = repository;
    }

    @GetMapping({"/admin/audit-logs", "/support/audit-logs"})
    @Operation(summary = "View recent immutable audit log entries")
    public List<AuditLogView> listAuditLogs(
            @RequestParam(required = false) final String entityType,
            @RequestParam(required = false) final UUID entityId,
            @RequestParam(required = false) final String action,
            final HttpServletRequest request) {
        if (request == null || request.getUserPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        if (!request.isUserInRole("ADMIN") && !request.isUserInRole("ROLE_ADMIN")
                && !request.isUserInRole("SUPPORT") && !request.isUserInRole("ROLE_SUPPORT")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin or Support role is required");
        }
        final List<AuditLogEntity> entries;
        if (entityId != null) {
            entries = repository.findByEntityIdOrderByCreatedAtAsc(entityId);
        } else if (entityType != null && !entityType.isBlank()) {
            entries = repository.findTop100ByEntityTypeOrderByCreatedAtDesc(
                    entityType.trim().toUpperCase(Locale.ROOT));
        } else {
            entries = repository.findTop100ByOrderByCreatedAtDesc();
        }
        if (action == null || action.isBlank()) {
            return entries.stream().map(AuditLogView::from).toList();
        }
        final String actionFilter = action.trim().toUpperCase(Locale.ROOT);
        return entries.stream()
                .filter(entry -> actionFilter.equalsIgnoreCase(entry.getAction()))
                .map(AuditLogView::from)
                .toList();
    }

    public record AuditLogView(
            UUID auditId,
            UUID ledgerEntryId,
            UUID actorId,
            String action,
            String entityType,
            UUID entityId,
            String reason,
            String details,
            Instant createdAt) {

        public static AuditLogView from(final AuditLogEntity entity) {
            return new AuditLogView(
                    entity.getAuditId(),
                    entity.getLedgerEntryId(),
                    entity.getActorId(),
                    entity.getAction(),
                    entity.getEntityType(),
                    entity.getEntityId(),
                    entity.getReason(),
                    entity.getDetails(),
                    entity.getCreatedAt());
        }
    }
}
