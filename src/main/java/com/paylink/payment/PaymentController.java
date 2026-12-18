package com.paylink.payment;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Payment API. The actor provider must authenticate the caller; missing authentication fails closed. */
@RestController
@RequestMapping("/api")
public class PaymentController {
    private final PaymentActorProvider actors;
    private final BillInquiryService inquiries;
    private final PaymentProcessingService payments;
    private final PaymentSupportService support;

    public PaymentController(
            final PaymentActorProvider actors,
            final BillInquiryService inquiries,
            final PaymentProcessingService payments,
            final PaymentSupportService support) {
        this.actors = actors;
        this.inquiries = inquiries;
        this.payments = payments;
        this.support = support;
    }

    @PostMapping("/payments/inquiries")
    public ResponseEntity<BillInquiryResult> inquire(@Valid @RequestBody final InquiryRequestBody body) {
        final PaymentActor actor = actors.currentActor();
        final UUIDHolder holder = resolveCustomer(actor, body.customerId(), body.customerConsent());
        final BillInquiryCommand command = new BillInquiryCommand(holder.customerId(), body.billerCode(),
                body.serviceCode(), body.customerReference(), body.inputs(), body.requestedAmount());
        return ResponseEntity.status(HttpStatus.CREATED).body(inquiries.inquire(command));
    }

    @PostMapping("/payments")
    public ResponseEntity<PaymentResult> pay(
            @RequestHeader("Idempotency-Key") final String idempotencyKey,
            @Valid @RequestBody final PayBillRequestBody body) {
        final PaymentActor actor = actors.currentActor();
        final UUIDHolder holder = resolveCustomer(actor, body.customerId(), body.customerConsent());
        final PaymentResult result = payments.pay(new PayBillCommand(holder.customerId(), holder.agentId(),
                body.inquiryId(), body.expectedTotal(), idempotencyKey));
        final HttpStatus status;
        if (result.idempotentReplay()) {
            status = HttpStatus.OK;
        } else {
            status = HttpStatus.CREATED;
        }
        return ResponseEntity.status(status)
                .header("Idempotent-Replay", Boolean.toString(result.idempotentReplay()))
                .body(result);
    }

    @GetMapping("/support/payments/{paymentReference}")
    public ResponseEntity<PaymentHistoryView> findPayment(@PathVariable final String paymentReference) {
        final PaymentActor actor = actors.currentActor();
        if (actor.role() != PaymentActor.Role.SUPPORT && actor.role() != PaymentActor.Role.ADMIN) {
            throw new PaymentRequestException("FORBIDDEN", 403,
                    "Only Support employees may search payment history");
        }
        return ResponseEntity.ok(support.findByPaymentReference(paymentReference));
    }

    private static UUIDHolder resolveCustomer(
            final PaymentActor actor, final java.util.UUID requestedCustomerId, final Boolean consent) {
        return switch (actor.role()) {
            case CUSTOMER -> {
                if (requestedCustomerId != null && !requestedCustomerId.equals(actor.id())) {
                    throw new PaymentRequestException("FORBIDDEN", 403,
                            "A customer cannot pay from another customer's wallet");
                }
                yield new UUIDHolder(actor.id(), null);
            }
            case AGENT -> {
                if (requestedCustomerId == null || !Boolean.TRUE.equals(consent)) {
                    throw new PaymentRequestException("VALIDATION_ERROR", 422,
                            "Agent payments require customerId and customerConsent=true");
                }
                yield new UUIDHolder(requestedCustomerId, actor.id());
            }
            default -> throw new PaymentRequestException("FORBIDDEN", 403,
                    "This role cannot initiate customer payments");
        };
    }

    private record UUIDHolder(java.util.UUID customerId, java.util.UUID agentId) {
    }
}
