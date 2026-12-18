package com.paylink.payment.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.fees.ServiceType;
import com.paylink.fraud.DayWindow;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRegistration;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStateHistoryEntry;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** SQL Server implementation of the Member 2 payment persistence port. */
@Repository
public class JdbcPaymentRepositoryAdapter implements PaymentRepository {

    private static final TypeReference<Map<String, String>> INPUTS_TYPE = new TypeReference<>() { };

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public JdbcPaymentRepositoryAdapter(
            final JdbcTemplate jdbc,
            final NamedParameterJdbcTemplate namedJdbc,
            final ObjectMapper objectMapper,
            final Clock clock) {
        this.jdbc = jdbc;
        this.namedJdbc = namedJdbc;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public PaymentRegistration createIdempotently(
            final Payment payment, final String requestHash, final Instant expiresAt) {
        requireHash(requestHash);
        final Instant now = clock.instant();
        final Optional<IdempotencyRow> existing = findIdempotencyForUpdate(payment.customerId(),
                payment.idempotencyKey());
        if (existing.isPresent() && existing.get().expiresAt().isAfter(now)) {
            final IdempotencyRow row = existing.get();
            final Payment storedPayment = findById(row.paymentId())
                    .orElseThrow(() -> new IllegalStateException("Idempotency row points to a missing payment"));
            if (row.requestHash().equalsIgnoreCase(requestHash)) {
                return new PaymentRegistration(PaymentRegistration.Outcome.REPLAY, storedPayment,
                        row.requestHash(), readStoredResponse(row.storedResponseJson()));
            }
            return new PaymentRegistration(PaymentRegistration.Outcome.CONFLICT, storedPayment, row.requestHash());
        }

        insertPayment(payment);
        insertMissingStateHistory(payment);
        if (existing.isPresent()) {
            jdbc.update("""
                    UPDATE paylink.idempotency_keys
                    SET request_hash = ?, payment_id = ?, stored_response_json = NULL,
                        created_at = ?, expires_at = ?
                    WHERE idempotency_id = ?
                    """, requestHash, payment.id(), timestamp(now), timestamp(expiresAt),
                    existing.get().idempotencyId());
        } else {
            jdbc.update("""
                    INSERT INTO paylink.idempotency_keys
                        (idempotency_id, customer_id, idempotency_key, request_hash, payment_id,
                         stored_response_json, created_at, expires_at)
                    VALUES (?, ?, ?, ?, ?, NULL, ?, ?)
                    """, UUID.randomUUID(), payment.customerId(), payment.idempotencyKey(), requestHash,
                    payment.id(), timestamp(now), timestamp(expiresAt));
        }
        return new PaymentRegistration(PaymentRegistration.Outcome.CREATED, payment, requestHash);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentRegistration> findIdempotent(
            final UUID customerId, final String key, final String requestHash, final Instant now) {
        final List<IdempotencyRow> rows = jdbc.query("""
                SELECT idempotency_id, request_hash, payment_id, stored_response_json, expires_at
                FROM paylink.idempotency_keys
                WHERE customer_id = ? AND idempotency_key = ? AND expires_at > ?
                """, (rs, rowNum) -> new IdempotencyRow(
                rs.getObject("idempotency_id", UUID.class), rs.getString("request_hash"),
                rs.getObject("payment_id", UUID.class), rs.getString("stored_response_json"),
                instant(rs, "expires_at")), customerId, key, timestamp(now));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        final IdempotencyRow row = rows.get(0);
        final Payment payment = findById(row.paymentId())
                .orElseThrow(() -> new IllegalStateException("Idempotency row points to a missing payment"));
        final PaymentRegistration.Outcome outcome;
        if (row.requestHash().equalsIgnoreCase(requestHash)) {
            outcome = PaymentRegistration.Outcome.REPLAY;
        } else {
            outcome = PaymentRegistration.Outcome.CONFLICT;
        }
        final PaymentResult storedResponse;
        if (outcome == PaymentRegistration.Outcome.REPLAY) {
            storedResponse = readStoredResponse(row.storedResponseJson());
        } else {
            storedResponse = null;
        }
        return Optional.of(new PaymentRegistration(outcome, payment, row.requestHash(), storedResponse));
    }

    @Override
    @Transactional
    public void storeIdempotentResponse(final UUID paymentId, final PaymentResult originalResponse) {
        final String json = writeJson(originalResponse);
        final int changed = jdbc.update("""
                UPDATE paylink.idempotency_keys
                SET stored_response_json = ?
                WHERE payment_id = ?
                """, json, paymentId);
        if (changed != 1) {
            throw new IllegalStateException("No idempotency row exists for payment " + paymentId);
        }
    }

    @Override
    @Transactional
    public Optional<Payment> findByReferenceForUpdate(final String paymentReference) {
        return findPayment("""
                SELECT p.payment_id
                FROM paylink.payments p WITH (UPDLOCK, HOLDLOCK)
                WHERE p.payment_reference = ?
                """, paymentReference);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Payment> findById(final UUID paymentId) {
        return findPayment("SELECT p.payment_id FROM paylink.payments p WHERE p.payment_id = ?", paymentId);
    }

    @Override
    @Transactional
    public Optional<Payment> findByIdForUpdate(final UUID paymentId) {
        return findPayment("""
                SELECT p.payment_id
                FROM paylink.payments p WITH (UPDLOCK, HOLDLOCK)
                WHERE p.payment_id = ?
                """, paymentId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Payment> findByReference(final String paymentReference) {
        return findPayment("SELECT p.payment_id FROM paylink.payments p WHERE p.payment_reference = ?",
                paymentReference);
    }

    @Override
    @Transactional
    public Payment save(final Payment payment) {
        final UUID serviceId = requireServiceId(payment.billerCode(), payment.serviceType().name());
        final int changed = jdbc.update("""
                UPDATE paylink.payments
                SET service_id = ?, service_code = ?, bill_reference = ?, customer_reference = ?,
                    biller_inputs_json = ?, bill_amount = ?, fee_amount = ?, total_amount = ?,
                    status = ?, failure_reason = ?, biller_error_code = ?, updated_at = ?,
                    callback_deadline = ?, unknown_at = ?, waiting_for_reconciliation = ?
                WHERE payment_id = ?
                """, serviceId, payment.serviceCode(), payment.billerReference(), payment.customerReference(),
                writeJson(payment.billerInputs()), payment.billAmount(), payment.feeAmount(), payment.totalAmount(),
                payment.status().name(), payment.failureReason(), payment.billerErrorCode(), timestamp(payment.updatedAt()),
                timestamp(payment.callbackDeadline()), timestamp(payment.unknownAt()),
                payment.waitingForReconciliation(), payment.id());
        if (changed != 1) {
            throw new IllegalStateException("Cannot update unknown payment " + payment.id());
        }
        insertMissingStateHistory(payment);
        return payment;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal sumBillAmounts(
            final UUID customerId, final DayWindow window, final Set<PaymentStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return BigDecimal.ZERO.setScale(2);
        }
        final List<String> statusNames = statuses.stream().map(Enum::name).toList();
        final MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("customerId", customerId)
                .addValue("startAt", timestamp(window.startInclusive()))
                .addValue("endAt", timestamp(window.endExclusive()))
                .addValue("statuses", statusNames);
        final BigDecimal total = namedJdbc.queryForObject("""
                SELECT COALESCE(SUM(bill_amount), 0)
                FROM paylink.payments
                WHERE customer_id = :customerId
                  AND created_at >= :startAt AND created_at < :endAt
                  AND status IN (:statuses)
                """, parameters, BigDecimal.class);
        if (total == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        return total;
    }

    @Override
    @Transactional(readOnly = true)
    public int countRecentAttempts(
            final String accountId,
            final Instant sinceInclusive,
            final Instant throughInclusive,
            final String excludedFailureReason) {
        return jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM paylink.payments
                WHERE customer_id = ?
                  AND created_at >= ? AND created_at <= ?
                  AND (failure_reason IS NULL OR failure_reason <> ?)
                """, Integer.class, UUID.fromString(accountId), timestamp(sinceInclusive),
                timestamp(throughInclusive), excludedFailureReason);
    }

    private Optional<IdempotencyRow> findIdempotencyForUpdate(final UUID customerId, final String key) {
        final List<IdempotencyRow> rows = jdbc.query("""
                SELECT idempotency_id, request_hash, payment_id, stored_response_json, expires_at
                FROM paylink.idempotency_keys WITH (UPDLOCK, HOLDLOCK)
                WHERE customer_id = ? AND idempotency_key = ?
                """, (rs, rowNum) -> new IdempotencyRow(
                rs.getObject("idempotency_id", UUID.class), rs.getString("request_hash"),
                rs.getObject("payment_id", UUID.class), rs.getString("stored_response_json"),
                instant(rs, "expires_at")), customerId, key);
        return rows.stream().findFirst();
    }

    private Optional<Payment> findPayment(final String sql, final Object argument) {
        final List<UUID> ids = jdbc.query(sql, (rs, rowNum) -> rs.getObject(1, UUID.class), argument);
        return ids.stream().findFirst().flatMap(this::loadPayment);
    }

    private Optional<Payment> loadPayment(final UUID id) {
        final List<PaymentRow> rows = jdbc.query("""
                SELECT p.payment_id, p.payment_reference, p.customer_id, p.agent_id, p.inquiry_id,
                       b.biller_code, s.service_type, p.service_code, p.bill_reference,
                       p.customer_reference, p.biller_inputs_json, p.bill_amount, p.fee_amount,
                       p.total_amount, p.idempotency_key, p.status, p.failure_reason,
                       p.biller_error_code, p.created_at, p.updated_at, p.callback_deadline,
                       p.unknown_at, p.waiting_for_reconciliation
                FROM paylink.payments p
                JOIN paylink.services s ON s.service_id = p.service_id
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE p.payment_id = ?
                """, paymentRowMapper(), id);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        final PaymentRow row = rows.get(0);
        final List<PaymentStateHistoryEntry> states = jdbc.query("""
                SELECT from_status, to_status, reason, occurred_at
                FROM paylink.payment_state_history
                WHERE payment_id = ?
                ORDER BY sequence_no ASC
                """, (rs, rowNum) -> new PaymentStateHistoryEntry(
                enumValue(PaymentStatus.class, rs.getString("from_status")),
                enumValue(PaymentStatus.class, rs.getString("to_status")),
                rs.getString("reason"), instant(rs, "occurred_at")), id);
        return Optional.of(Payment.restore(row.id(), row.paymentReference(), row.customerId(), row.agentId(),
                row.inquiryId(), row.billerCode(), row.serviceCode(), enumValue(ServiceType.class, row.serviceType()),
                row.billReference(), row.customerReference(), readInputs(row.billerInputsJson()), row.billAmount(),
                row.feeAmount(), row.totalAmount(), row.idempotencyKey(), row.createdAt(),
                enumValue(PaymentStatus.class, row.status()), row.failureReason(), row.billerErrorCode(),
                row.updatedAt(), row.callbackDeadline(), row.waitingForReconciliation(), states));
    }

    private RowMapper<PaymentRow> paymentRowMapper() {
        return (rs, rowNum) -> new PaymentRow(
                rs.getObject("payment_id", UUID.class), rs.getString("payment_reference"),
                rs.getObject("customer_id", UUID.class), rs.getObject("agent_id", UUID.class),
                rs.getObject("inquiry_id", UUID.class), rs.getString("biller_code"),
                rs.getString("service_type"), rs.getString("service_code"), rs.getString("bill_reference"),
                nullableOrFallback(rs.getString("customer_reference"), rs.getString("bill_reference")),
                rs.getString("biller_inputs_json"),
                rs.getBigDecimal("bill_amount"), rs.getBigDecimal("fee_amount"),
                rs.getBigDecimal("total_amount"), rs.getString("idempotency_key"), rs.getString("status"),
                rs.getString("failure_reason"), rs.getString("biller_error_code"), instant(rs, "created_at"),
                firstInstant(rs, "updated_at", "created_at"), instant(rs, "callback_deadline"),
                instant(rs, "unknown_at"), rs.getBoolean("waiting_for_reconciliation"));
    }

    private void insertPayment(final Payment payment) {
        final UUID serviceId = requireServiceId(payment.billerCode(), payment.serviceType().name());
        jdbc.update("""
                INSERT INTO paylink.payments
                    (payment_id, payment_reference, biller_transaction_reference, customer_id, agent_id,
                     service_id, inquiry_id, promotion_id, bill_reference, bill_amount, fee_amount,
                     total_amount, idempotency_key, status, retry_count, next_retry_at, failure_reason,
                     created_at, updated_at, service_code, customer_reference, biller_inputs_json,
                     biller_error_code, callback_deadline, unknown_at, waiting_for_reconciliation)
                VALUES (?, ?, NULL, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, 0, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, payment.id(), payment.paymentReference(), payment.customerId(), payment.agentId(), serviceId,
                payment.inquiryId(), payment.billerReference(), payment.billAmount(), payment.feeAmount(),
                payment.totalAmount(), payment.idempotencyKey(), payment.status().name(), payment.failureReason(),
                timestamp(payment.createdAt()), timestamp(payment.updatedAt()), payment.serviceCode(),
                payment.customerReference(), writeJson(payment.billerInputs()), payment.billerErrorCode(),
                timestamp(payment.callbackDeadline()), timestamp(payment.unknownAt()),
                payment.waitingForReconciliation());
    }

    private void insertMissingStateHistory(final Payment payment) {
        final List<PaymentStateHistoryEntry> history = payment.stateHistory();
        for (int index = 0; index < history.size(); index++) {
            final PaymentStateHistoryEntry entry = history.get(index);
            jdbc.update("""
                    IF NOT EXISTS (
                        SELECT 1 FROM paylink.payment_state_history
                        WHERE payment_id = ? AND sequence_no = ?
                    )
                    INSERT INTO paylink.payment_state_history
                        (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, payment.id(), index + 1, UUID.randomUUID(), payment.id(), index + 1,
                    fromStatus(entry), entry.toStatus().name(), entry.reason(), timestamp(entry.occurredAt()));
        }
    }

    private UUID requireServiceId(final String billerCode, final String serviceType) {
        try {
            return jdbc.queryForObject("""
                    SELECT s.service_id
                    FROM paylink.services s
                    JOIN paylink.billers b ON b.biller_id = s.biller_id
                    WHERE UPPER(b.biller_code) = UPPER(?)
                      AND UPPER(s.service_type) = UPPER(?)
                    """, UUID.class, billerCode, serviceType);
        } catch (EmptyResultDataAccessException exception) {
            throw new IllegalStateException("No database service matches " + billerCode + "/" + serviceType,
                    exception);
        }
    }

    private PaymentResult readStoredResponse(final String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PaymentResult.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored idempotency response is not valid JSON", exception);
        }
    }

    private String writeJson(final Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize payment persistence JSON", exception);
        }
    }

    private Map<String, String> readInputs(final String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, INPUTS_TYPE);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Persisted biller inputs are not valid JSON", exception);
        }
    }

    private static Instant firstInstant(final ResultSet rs, final String preferred, final String fallback)
            throws SQLException {
        final Timestamp preferredValue = rs.getTimestamp(preferred);
        if (preferredValue != null) {
            return preferredValue.toInstant();
        }
        final Timestamp fallbackValue = rs.getTimestamp(fallback);
        if (fallbackValue == null) {
            return null;
        }
        return fallbackValue.toInstant();
    }

    private static String nullableOrFallback(final String preferred, final String fallback) {
        if (preferred == null || preferred.isBlank()) {
            return fallback;
        }
        return preferred;
    }

    private static String fromStatus(final com.paylink.payment.PaymentStateHistoryEntry entry) {
        if (entry.fromStatus() == null) {
            return null;
        }
        return entry.fromStatus().name();
    }

    private static void requireHash(final String hash) {
        if (hash == null || !hash.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("requestHash must be a 64-character SHA-256 hex digest");
        }
    }

    private static Timestamp timestamp(final Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.from(instant);
    }

    private static Instant instant(final ResultSet rs, final String column) throws SQLException {
        final Timestamp value = rs.getTimestamp(column);
        if (value == null) {
            return null;
        }
        return value.toInstant();
    }

    private static <T extends Enum<T>> T enumValue(final Class<T> type, final String value) {
        if (value == null) {
            return null;
        }
        return Enum.valueOf(type, value.trim().toUpperCase(java.util.Locale.ROOT));
    }

    private record IdempotencyRow(
            UUID idempotencyId, String requestHash, UUID paymentId, String storedResponseJson, Instant expiresAt) {
    }

    private record PaymentRow(
            UUID id, String paymentReference, UUID customerId, UUID agentId, UUID inquiryId,
            String billerCode, String serviceType, String serviceCode, String billReference,
            String customerReference, String billerInputsJson, BigDecimal billAmount, BigDecimal feeAmount,
            BigDecimal totalAmount, String idempotencyKey, String status, String failureReason,
            String billerErrorCode, Instant createdAt, Instant updatedAt, Instant callbackDeadline,
            Instant unknownAt, boolean waitingForReconciliation) {
    }
}
