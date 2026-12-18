package com.paylink.payment;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/payments")
@Tag(name = "Payments", description = "Customer and agent payment history queries")
public class PaymentQueryController {

    private final PaymentActorProvider actors;
    private final JdbcTemplate jdbc;

    public PaymentQueryController(final PaymentActorProvider actors, final JdbcTemplate jdbc) {
        this.actors = actors;
        this.jdbc = jdbc;
    }

    @GetMapping
    @Operation(summary = "List payments visible to the authenticated user")
    public List<PaymentListItem> listPayments() {
        final PaymentActor actor = actors.currentActor();
        final String baseSql = """
                SELECT TOP (100) p.payment_id, p.payment_reference, p.customer_id, p.agent_id,
                       b.biller_code, p.service_code, p.bill_reference, p.bill_amount,
                       p.fee_amount, p.total_amount, p.status, p.failure_reason,
                       p.waiting_for_reconciliation, p.created_at, p.updated_at
                FROM paylink.payments p
                JOIN paylink.services s ON s.service_id = p.service_id
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                """;
        return switch (actor.role()) {
            case CUSTOMER -> jdbc.query(
                    baseSql + " WHERE p.customer_id = ? ORDER BY p.created_at DESC",
                    this::mapRow, actor.id());
            case AGENT -> jdbc.query(
                    baseSql + " WHERE p.agent_id = ? ORDER BY p.created_at DESC",
                    this::mapRow, actor.id());
            case SUPPORT, ADMIN -> jdbc.query(
                    baseSql + " ORDER BY p.created_at DESC",
                    this::mapRow);
        };
    }

    @GetMapping("/{paymentReference}")
    @Operation(summary = "Get a single payment by reference for owner, agent, or support/admin")
    public PaymentListItem getByReference(@PathVariable final String paymentReference) {
        final PaymentActor actor = actors.currentActor();
        final List<PaymentListItem> items = jdbc.query("""
                SELECT p.payment_id, p.payment_reference, p.customer_id, p.agent_id,
                       b.biller_code, p.service_code, p.bill_reference, p.bill_amount,
                       p.fee_amount, p.total_amount, p.status, p.failure_reason,
                       p.waiting_for_reconciliation, p.created_at, p.updated_at
                FROM paylink.payments p
                JOIN paylink.services s ON s.service_id = p.service_id
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE p.payment_reference = ?
                """, this::mapRow, paymentReference);
        if (items.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment was not found");
        }
        final PaymentListItem item = items.get(0);
        if (actor.role() == PaymentActor.Role.CUSTOMER && !actor.id().equals(item.customerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot access another customer's payment");
        }
        if (actor.role() == PaymentActor.Role.AGENT && !actor.id().equals(item.agentId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot access another agent's payment");
        }
        return item;
    }

    private PaymentListItem mapRow(final ResultSet rs, final int rowNum) throws SQLException {
        return new PaymentListItem(
                rs.getObject("payment_id", UUID.class),
                rs.getString("payment_reference"),
                rs.getObject("customer_id", UUID.class),
                rs.getObject("agent_id", UUID.class),
                rs.getString("biller_code"),
                rs.getString("service_code"),
                rs.getString("bill_reference"),
                rs.getBigDecimal("bill_amount"),
                rs.getBigDecimal("fee_amount"),
                rs.getBigDecimal("total_amount"),
                PaymentStatus.valueOf(rs.getString("status").trim().toUpperCase(Locale.ROOT)),
                rs.getString("failure_reason"),
                rs.getBoolean("waiting_for_reconciliation"),
                timestampInstant(rs.getTimestamp("created_at")),
                timestampInstant(rs.getTimestamp("updated_at")));
    }

    private static Instant timestampInstant(final Timestamp ts) {
        if (ts == null) {
            return null;
        }
        return ts.toInstant();
    }

    public record PaymentListItem(
            UUID paymentId,
            String paymentReference,
            UUID customerId,
            UUID agentId,
            String billerCode,
            String serviceCode,
            String billReference,
            java.math.BigDecimal billAmount,
            java.math.BigDecimal feeAmount,
            java.math.BigDecimal totalAmount,
            PaymentStatus status,
            String failureReason,
            boolean waitingForReconciliation,
            Instant createdAt,
            Instant updatedAt) {
    }
}
