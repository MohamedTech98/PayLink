package com.paylink.catalog;

import com.paylink.shared.audit.AuditLogService;
import java.security.Principal;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Admin-only catalog mutations. It fails closed until Member 1 supplies authenticated ADMIN roles. */
@RestController
@RequestMapping("/api/admin/catalog/billers")
public class BillerCatalogAdminController {

    private final BillerCatalogService catalog;
    private final AuditLogService audit;
    private final HttpServletRequest request;

    public BillerCatalogAdminController(
            final BillerCatalogService catalog,
            final AuditLogService audit,
            final HttpServletRequest request) {
        this.catalog = catalog;
        this.audit = audit;
        this.request = request;
    }

    /** Lists all billers including disabled ones for administration. */
    @GetMapping
    public java.util.List<BillerDefinition> listAllBillers() {
        requireAdmin();
        return catalog.listAllBillers();
    }

    /** Adds or replaces a biller and its services (PUT is idempotent). */
    @PutMapping("/{billerCode}")
    public BillerDefinition putBiller(
            @PathVariable final String billerCode, @RequestBody final BillerDefinition definition) {
        final UUID actorId = requireAdmin();
        if (!billerCode.equalsIgnoreCase(definition.code())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Path billerCode must match the body code");
        }
        final boolean existed = catalog.find(billerCode).isPresent();
        final BillerDefinition saved = catalog.addOrReplace(definition);
        final UUID billerId = catalog.requirePersistentBillerId(billerCode);
        final String action;
        if (existed) {
            action = "BILLER_UPDATED";
        } else {
            action = "BILLER_CREATED";
        }
        audit.recordAdminAction(actorId, action, "BILLER", billerId, "Admin catalog change", null);
        return saved;
    }

    @PatchMapping("/{billerCode}/status")
    public BillerDefinition setBillerStatus(
            @PathVariable final String billerCode, @RequestParam final boolean active) {
        final UUID actorId = requireAdmin();
        final BillerDefinition updated = catalog.setBillerActive(billerCode, active);
        final String action;
        if (active) {
            action = "BILLER_ENABLED";
        } else {
            action = "BILLER_DISABLED";
        }
        audit.recordAdminAction(actorId, action, "BILLER", catalog.requirePersistentBillerId(billerCode),
                "Admin catalog status change", null);
        return updated;
    }

    @PatchMapping("/{billerCode}/services/{serviceCode}/status")
    public BillerDefinition setServiceStatus(
            @PathVariable final String billerCode,
            @PathVariable final String serviceCode,
            @RequestParam final boolean active) {
        final UUID actorId = requireAdmin();
        final BillerDefinition updated = catalog.setServiceActive(billerCode, serviceCode, active);
        final String action;
        if (active) {
            action = "SERVICE_ENABLED";
        } else {
            action = "SERVICE_DISABLED";
        }
        audit.recordAdminAction(actorId, action, "SERVICE",
                catalog.requirePersistentServiceId(billerCode, serviceCode), "Admin catalog status change", null);
        return updated;
    }

    private UUID requireAdmin() {
        final Principal principal = request.getUserPrincipal();
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        final UUID actorId;
        try {
            actorId = UUID.fromString(principal.getName());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Authenticated principal name must be the user's UUID", exception);
        }
        if (!request.isUserInRole("ADMIN") && !request.isUserInRole("ROLE_ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator role is required");
        }
        return actorId;
    }
}
