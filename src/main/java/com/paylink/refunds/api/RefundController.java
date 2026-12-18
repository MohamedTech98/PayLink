package com.paylink.refunds.api;

import com.paylink.payment.PaymentActor;
import com.paylink.payment.PaymentActorProvider;
import com.paylink.refunds.RefundService;
import com.paylink.refunds.persistence.RefundEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@ConditionalOnBean({RefundService.class, PaymentActorProvider.class})
@Tag(name = "Refunds", description = "Post-completion customer refund requests and support approval")
public class RefundController {

    private final RefundService refundService;
    private final PaymentActorProvider actors;

    public RefundController(final RefundService refundService, final PaymentActorProvider actors) {
        this.refundService = refundService;
        this.actors = actors;
    }

    @PostMapping("/payments/{paymentId}/refund-requests")
    @Operation(summary = "Customer requests a refund for a completed payment")
    public ResponseEntity<RefundResponse> requestRefund(
            @PathVariable final UUID paymentId,
            @Valid @RequestBody final RefundRequestBody body) {
        final PaymentActor actor = actors.currentActor();
        if (actor.role() != PaymentActor.Role.CUSTOMER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only customers may request a refund");
        }
        final RefundEntity entity = refundService.requestRefund(paymentId, actor.id(), body.reason());
        return ResponseEntity.status(HttpStatus.CREATED).body(RefundResponse.from(entity));
    }

    @GetMapping("/payments/refund-requests")
    @Operation(summary = "List refund requests (own requests for customers; all for support/admin)")
    public ResponseEntity<List<RefundResponse>> listRefunds() {
        final PaymentActor actor = actors.currentActor();
        final List<RefundEntity> list;
        if (actor.role() == PaymentActor.Role.SUPPORT || actor.role() == PaymentActor.Role.ADMIN) {
            list = refundService.listAll();
        } else {
            list = refundService.listForCustomer(actor.id());
        }
        return ResponseEntity.ok(list.stream().map(RefundResponse::from).toList());
    }

    @PostMapping("/support/refund-requests/{refundId}/approve")
    @Operation(summary = "Support employee approves a pending refund and credits customer wallet")
    public ResponseEntity<RefundResponse> approve(
            @PathVariable final UUID refundId,
            @RequestBody(required = false) final RefundDecisionBody body) {
        final PaymentActor actor = requireSupportOrAdmin();
        final String note;
        if (body == null) {
            note = null;
        } else {
            note = body.reason();
        }
        return ResponseEntity.ok(RefundResponse.from(
                refundService.approveRefund(refundId, actor.id(), note)));
    }

    @PostMapping("/support/refund-requests/{refundId}/reject")
    @Operation(summary = "Support employee rejects a pending refund with a mandatory reason")
    public ResponseEntity<RefundResponse> reject(
            @PathVariable final UUID refundId,
            @Valid @RequestBody final RefundRejectBody body) {
        final PaymentActor actor = requireSupportOrAdmin();
        return ResponseEntity.ok(RefundResponse.from(
                refundService.rejectRefund(refundId, actor.id(), body.reason())));
    }

    private PaymentActor requireSupportOrAdmin() {
        final PaymentActor actor = actors.currentActor();
        if (actor.role() != PaymentActor.Role.SUPPORT && actor.role() != PaymentActor.Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Support or Admin role is required");
        }
        return actor;
    }

    public record RefundRequestBody(@NotBlank String reason) {
    }

    public record RefundDecisionBody(String reason) {
    }

    public record RefundRejectBody(@NotBlank String reason) {
    }

    public record RefundResponse(
            UUID refundId,
            UUID paymentId,
            UUID requestedBy,
            UUID approvedBy,
            BigDecimal amount,
            String reason,
            String status,
            Instant createdAt,
            Instant approvedAt) {

        public static RefundResponse from(final RefundEntity entity) {
            return new RefundResponse(
                    entity.getRefundId(),
                    entity.getPaymentId(),
                    entity.getRequestedBy(),
                    entity.getApprovedBy(),
                    entity.getAmount(),
                    entity.getReason(),
                    entity.getStatus(),
                    entity.getCreatedAt(),
                    entity.getApprovedAt());
        }
    }
}
