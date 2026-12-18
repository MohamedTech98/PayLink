package com.paylink.reconciliation;

import com.paylink.messaging.RabbitMqTopologyConfig;
import com.paylink.messaging.ReconciliationRequestPayload;
import com.paylink.payment.PaymentActor;
import com.paylink.payment.PaymentActorProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support/reconciliation")
@ConditionalOnBean({ReconciliationService.class, PaymentActorProvider.class})
@Tag(name = "Reconciliation", description = "Settlement CSV reconciliation, discrepancy review, and unresolved unknowns")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;
    private final PaymentActorProvider actors;
    private final ObjectProvider<RabbitTemplate> rabbitTemplateProvider;

    public ReconciliationController(
            final ReconciliationService reconciliationService,
            final PaymentActorProvider actors,
            final ObjectProvider<RabbitTemplate> rabbitTemplateProvider) {
        this.reconciliationService = reconciliationService;
        this.actors = actors;
        this.rabbitTemplateProvider = rabbitTemplateProvider;
    }

    @PostMapping("/run")
    @Operation(summary = "Run settlement CSV reconciliation for a biller and date")
    public ReconciliationService.ReconciliationRunResult run(
            @Valid @RequestBody final ReconciliationRunRequest body) {
        final PaymentActor actor = requireSupportOrAdmin();
        return reconciliationService.reconcile(
                body.billerCode(), body.fileDate(), body.fileName(), body.csvContent(), actor.id());
    }

    @PostMapping("/dispatch")
    @Operation(summary = "Dispatch settlement reconciliation asynchronously over RabbitMQ")
    public ResponseEntity<Map<String, String>> dispatch(
            @Valid @RequestBody final ReconciliationRunRequest body) {
        final PaymentActor actor = requireSupportOrAdmin();
        final RabbitTemplate rabbit = rabbitTemplateProvider.getIfAvailable();
        if (rabbit != null) {
            rabbit.convertAndSend(
                    RabbitMqTopologyConfig.EVENTS_EXCHANGE,
                    RabbitMqTopologyConfig.RK_RECONCILIATION_REQUESTED,
                    new ReconciliationRequestPayload(
                            body.billerCode(), body.fileDate(), body.fileName(), body.csvContent(), actor.id()));
            return ResponseEntity.accepted().body(Map.of(
                    "status", "QUEUED",
                    "message", "Reconciliation job queued on RabbitMQ"));
        }
        reconciliationService.reconcile(
                body.billerCode(), body.fileDate(), body.fileName(), body.csvContent(), actor.id());
        return ResponseEntity.ok(Map.of(
                "status", "COMPLETED",
                "message", "Reconciliation completed synchronously"));
    }

    @GetMapping("/reports")
    @Operation(summary = "List settlement reconciliation run reports")
    public List<ReconciliationRepository.SettlementReportView> listReports() {
        requireSupportOrAdmin();
        return reconciliationService.listReports();
    }

    @GetMapping("/differences")
    @Operation(summary = "List flagged reconciliation discrepancies")
    public List<ReconciliationRepository.DifferenceView> listDifferences(
            @RequestParam(required = false) final Boolean reviewed) {
        requireSupportOrAdmin();
        return reconciliationService.listDifferences(reviewed);
    }

    @PatchMapping("/differences/{differenceId}/review")
    @Operation(summary = "Mark a flagged reconciliation discrepancy as reviewed")
    public ReconciliationRepository.DifferenceView reviewDifference(
            @PathVariable final UUID differenceId,
            @Valid @RequestBody final ReviewDifferenceRequest body) {
        final PaymentActor actor = requireSupportOrAdmin();
        return reconciliationService.reviewDifference(differenceId, actor.id(), body.note());
    }

    @GetMapping("/unresolved")
    @Operation(summary = "List Unknown payments waiting for reconciliation")
    public List<ReconciliationRepository.UnresolvedPaymentView> listUnresolved() {
        requireSupportOrAdmin();
        return reconciliationService.listUnresolvedUnknowns();
    }

    private PaymentActor requireSupportOrAdmin() {
        final PaymentActor actor = actors.currentActor();
        if (actor.role() != PaymentActor.Role.SUPPORT && actor.role() != PaymentActor.Role.ADMIN) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Support or Admin role required");
        }
        return actor;
    }

    public record ReconciliationRunRequest(
            @NotBlank String billerCode,
            LocalDate fileDate,
            String fileName,
            @NotBlank String csvContent) {
    }

    public record ReviewDifferenceRequest(@NotBlank String note) {
    }
}
