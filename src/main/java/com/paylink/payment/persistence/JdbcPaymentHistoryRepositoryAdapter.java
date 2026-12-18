package com.paylink.payment.persistence;

import com.paylink.payment.BillerExchangeRecord;
import com.paylink.payment.CallbackLogRecord;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentHistoryData;
import com.paylink.payment.PaymentHistoryRepository;
import com.paylink.payment.PaymentLedgerEntryView;
import com.paylink.payment.PaymentNotificationAttemptView;
import com.paylink.payment.RequeryAttemptRecord;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** SQL Server persistence adapter for payment support history and biller interaction records. */
@Repository
public class JdbcPaymentHistoryRepositoryAdapter implements PaymentHistoryRepository {

    private final JdbcTemplate jdbc;

    public JdbcPaymentHistoryRepositoryAdapter(final JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void recordBillerExchange(final BillerExchangeRecord record) {
        jdbc.update("""
                INSERT INTO paylink.biller_exchanges
                    (exchange_id, payment_id, inquiry_id, operation, request_summary,
                     response_summary, outcome, provider_error_code, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), record.paymentId(), record.inquiryId(), record.operation(),
                record.requestSummary(), record.responseSummary(), record.outcome(),
                record.providerErrorCode(), timestamp(record.occurredAt()));
    }

    @Override
    @Transactional
    public void recordCallback(final CallbackLogRecord record) {
        jdbc.update("""
                INSERT INTO paylink.callback_logs
                    (callback_id, payment_id, payment_reference, biller_code, raw_status,
                     provider_message, handling_result, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), record.paymentId(), record.paymentReference(), record.billerCode(),
                record.rawStatus(), record.providerMessage(), record.handlingResult(),
                timestamp(record.occurredAt()));
    }

    @Override
    @Transactional
    public void recordRequery(final RequeryAttemptRecord record) {
        jdbc.update("""
                INSERT INTO paylink.requery_attempts
                    (requery_attempt_id, payment_id, attempt_number, result, provider_message, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), record.paymentId(), record.attemptNumber(), record.result(),
                record.providerMessage(), timestamp(record.occurredAt()));
        final String taskStatus;
        if ("SUCCESS".equalsIgnoreCase(record.result()) || "FAILED".equalsIgnoreCase(record.result())) {
            taskStatus = "RESOLVED";
        } else {
            taskStatus = "INCONCLUSIVE";
        }
        jdbc.update("""
                UPDATE paylink.requery_tasks
                SET status = ?, updated_at = ?
                WHERE payment_id = ? AND attempt_number = ? AND status = 'SCHEDULED'
                """, taskStatus, timestamp(record.occurredAt()), record.paymentId(), record.attemptNumber());
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentHistoryData loadHistory(final Payment payment) {
        final UUID paymentId = payment.id();
        final List<PaymentLedgerEntryView> ledger = jdbc.query("""
                SELECT le.entry_id, le.movement_type, le.direction, le.bucket, le.amount,
                       w.currency, al.reason, le.created_at
                FROM paylink.ledger_entries le
                JOIN paylink.wallets w ON w.wallet_id = le.wallet_id
                LEFT JOIN paylink.audit_log_entries al ON al.ledger_entry_id = le.entry_id
                LEFT JOIN paylink.holds h ON h.hold_id = le.hold_id
                LEFT JOIN paylink.commissions c ON c.commission_id = le.commission_id
                WHERE h.payment_id = ? OR c.payment_id = ?
                ORDER BY le.created_at ASC, le.entry_id ASC
                """, (rs, rowNum) -> new PaymentLedgerEntryView(
                rs.getObject("entry_id", UUID.class), rs.getString("movement_type"),
                rs.getString("direction"), rs.getString("bucket"), rs.getBigDecimal("amount"),
                rs.getString("currency"), rs.getString("reason"), instant(rs, "created_at")), paymentId, paymentId);

        final List<BillerExchangeRecord> exchanges = jdbc.query("""
                SELECT payment_id, inquiry_id, operation, request_summary, response_summary,
                       outcome, provider_error_code, occurred_at
                FROM paylink.biller_exchanges
                WHERE payment_id = ? OR inquiry_id = ?
                ORDER BY occurred_at ASC, exchange_id ASC
                """, (rs, rowNum) -> new BillerExchangeRecord(
                rs.getObject("payment_id", UUID.class), rs.getObject("inquiry_id", UUID.class),
                rs.getString("operation"), rs.getString("request_summary"), rs.getString("response_summary"),
                rs.getString("outcome"), rs.getString("provider_error_code"), instant(rs, "occurred_at")),
                paymentId, payment.inquiryId());

        final List<CallbackLogRecord> callbacks = jdbc.query("""
                SELECT payment_id, payment_reference, biller_code, raw_status, provider_message,
                       handling_result, occurred_at
                FROM paylink.callback_logs
                WHERE payment_id = ? OR payment_reference = ?
                ORDER BY occurred_at ASC, callback_id ASC
                """, (rs, rowNum) -> new CallbackLogRecord(
                rs.getObject("payment_id", UUID.class), rs.getString("payment_reference"),
                rs.getString("biller_code"), rs.getString("raw_status"), rs.getString("provider_message"),
                rs.getString("handling_result"), instant(rs, "occurred_at")),
                paymentId, payment.paymentReference());

        final List<RequeryAttemptRecord> requeries = jdbc.query("""
                SELECT payment_id, attempt_number, result, provider_message, occurred_at
                FROM paylink.requery_attempts
                WHERE payment_id = ?
                ORDER BY attempt_number ASC
                """, (rs, rowNum) -> new RequeryAttemptRecord(
                rs.getObject("payment_id", UUID.class), rs.getInt("attempt_number"),
                rs.getString("result"), rs.getString("provider_message"), instant(rs, "occurred_at")), paymentId);

        // V2 stores notification retry_count as the number of retries attempted. The support view
        // reports the current attempt number as retry_count + 1. Member 4 may later add provider_error.
        final List<PaymentNotificationAttemptView> notifications = jdbc.query("""
                SELECT channel, status, retry_count, sent_at, updated_at, created_at
                FROM paylink.notifications
                WHERE payment_id = ?
                ORDER BY created_at ASC, notification_id ASC
                """, (rs, rowNum) -> new PaymentNotificationAttemptView(
                rs.getString("channel"), rs.getString("status"), rs.getInt("retry_count") + 1,
                null, firstInstant(rs, "sent_at", "updated_at", "created_at")), paymentId);

        return new PaymentHistoryData(payment.stateHistory(), ledger, exchanges, callbacks, requeries, notifications);
    }

    private static Instant firstInstant(final ResultSet rs, final String... columns) throws SQLException {
        for (String column : columns) {
            final Timestamp value = rs.getTimestamp(column);
            if (value != null) {
                return value.toInstant();
            }
        }
        throw new SQLException("Notification history row has no timestamp");
    }

    private static Instant instant(final ResultSet rs, final String column) throws SQLException {
        final Timestamp value = rs.getTimestamp(column);
        if (value == null) {
            return null;
        }
        return value.toInstant();
    }

    private static Timestamp timestamp(final Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.from(instant);
    }
}
