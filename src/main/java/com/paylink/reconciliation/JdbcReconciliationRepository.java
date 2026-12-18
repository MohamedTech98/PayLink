package com.paylink.reconciliation;

import com.paylink.fraud.DayWindow;
import com.paylink.payment.PaymentStatus;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcReconciliationRepository implements ReconciliationRepository {

    private final JdbcTemplate jdbc;

    public JdbcReconciliationRepository(final JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findBillerIdByCode(final String billerCode) {
        final List<UUID> ids = jdbc.query(
                "SELECT biller_id FROM paylink.billers WHERE UPPER(biller_code) = UPPER(?)",
                (rs, rowNum) -> rs.getObject(1, UUID.class), billerCode.trim());
        return ids.stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentSnapshot> findPaymentsForBillerAndWindow(
            final String billerCode, final DayWindow window) {
        return jdbc.query("""
                SELECT p.payment_id, p.payment_reference, b.biller_code, p.status, p.bill_amount, p.created_at
                FROM paylink.payments p
                JOIN paylink.services s ON s.service_id = p.service_id
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE UPPER(b.biller_code) = UPPER(?)
                  AND p.created_at >= ? AND p.created_at < ?
                ORDER BY p.created_at ASC
                """, (rs, rowNum) -> new PaymentSnapshot(
                rs.getObject("payment_id", UUID.class),
                rs.getString("payment_reference"),
                rs.getString("biller_code"),
                PaymentStatus.valueOf(rs.getString("status").trim().toUpperCase(Locale.ROOT)),
                rs.getBigDecimal("bill_amount"),
                instant(rs, "created_at")),
                billerCode.trim(), Timestamp.from(window.startInclusive()), Timestamp.from(window.endExclusive()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UnresolvedPaymentView> findUnresolvedUnknowns(final Instant now) {
        return jdbc.query("""
                SELECT p.payment_id, p.payment_reference, b.biller_code, p.bill_amount,
                       p.total_amount, p.created_at
                FROM paylink.payments p
                JOIN paylink.services s ON s.service_id = p.service_id
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE p.status = 'UNKNOWN'
                  AND p.waiting_for_reconciliation = 1
                ORDER BY p.created_at ASC
                """, (rs, rowNum) -> {
            final Instant created = instant(rs, "created_at");
            final long ageMinutes = Math.max(0L, Duration.between(created, now).toMinutes());
            return new UnresolvedPaymentView(
                    rs.getObject("payment_id", UUID.class),
                    rs.getString("payment_reference"),
                    rs.getString("biller_code"),
                    rs.getBigDecimal("bill_amount"),
                    rs.getBigDecimal("total_amount"),
                    created,
                    ageMinutes);
        });
    }

    @Override
    @Transactional
    public void saveReport(
            final SettlementReportRecord report, final List<DifferenceRecord> differences) {
        jdbc.update("""
                INSERT INTO paylink.settlement_files
                    (settlement_file_id, biller_id, file_date, received_at, file_name,
                     status, matched_count, resolved_count, flagged_count, unresolved_count)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, report.settlementFileId(), report.billerId(), Date.valueOf(report.fileDate()),
                Timestamp.from(report.receivedAt()), report.fileName(), report.status(),
                report.matchedCount(), report.resolvedCount(), report.flaggedCount(),
                report.unresolvedCount());

        for (final DifferenceRecord diff : differences) {
            jdbc.update("""
                    INSERT INTO paylink.reconciliation_differences
                        (difference_id, settlement_file_id, payment_id, difference_type, reviewed,
                         created_at, payment_reference, paylink_status, file_status,
                         paylink_amount, file_amount, details)
                    VALUES (?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?, ?)
                    """, diff.differenceId(), diff.settlementFileId(), diff.paymentId(),
                    diff.differenceType(), Timestamp.from(diff.createdAt()), diff.paymentReference(),
                    diff.paylinkStatus(), diff.fileStatus(), diff.paylinkAmount(),
                    diff.fileAmount(), diff.details());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<SettlementReportView> listReports() {
        return jdbc.query("""
                SELECT TOP (50) sf.settlement_file_id, b.biller_code, sf.file_date, sf.file_name,
                       sf.status, sf.matched_count, sf.resolved_count, sf.flagged_count,
                       sf.unresolved_count, sf.received_at
                FROM paylink.settlement_files sf
                JOIN paylink.billers b ON b.biller_id = sf.biller_id
                ORDER BY sf.received_at DESC
                """, (rs, rowNum) -> new SettlementReportView(
                rs.getObject("settlement_file_id", UUID.class),
                rs.getString("biller_code"),
                rs.getDate("file_date").toLocalDate(),
                rs.getString("file_name"),
                rs.getString("status"),
                rs.getInt("matched_count"),
                rs.getInt("resolved_count"),
                rs.getInt("flagged_count"),
                rs.getInt("unresolved_count"),
                instant(rs, "received_at")));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DifferenceView> listDifferences(final Boolean reviewed) {
        final String where;
        if (reviewed == null) {
            where = "";
        } else if (reviewed) {
            where = " WHERE reviewed = 1 ";
        } else {
            where = " WHERE reviewed = 0 ";
        }
        return jdbc.query(
                "SELECT TOP (100) difference_id, settlement_file_id, payment_id, payment_reference, "
                        + "difference_type, paylink_status, file_status, paylink_amount, file_amount, "
                        + "details, reviewed, reviewed_by, reviewed_at, review_note, created_at "
                        + "FROM paylink.reconciliation_differences " + where
                        + "ORDER BY created_at DESC",
                this::mapDifference);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DifferenceView> findDifferenceById(final UUID differenceId) {
        final List<DifferenceView> list = jdbc.query(
                "SELECT difference_id, settlement_file_id, payment_id, payment_reference, "
                        + "difference_type, paylink_status, file_status, paylink_amount, file_amount, "
                        + "details, reviewed, reviewed_by, reviewed_at, review_note, created_at "
                        + "FROM paylink.reconciliation_differences WHERE difference_id = ?",
                this::mapDifference, differenceId);
        return list.stream().findFirst();
    }

    @Override
    @Transactional
    public void markDifferenceReviewed(
            final UUID differenceId, final UUID reviewerId, final String note, final Instant reviewedAt) {
        jdbc.update("""
                UPDATE paylink.reconciliation_differences
                SET reviewed = 1, reviewed_by = ?, reviewed_at = ?, review_note = ?
                WHERE difference_id = ?
                """, reviewerId, Timestamp.from(reviewedAt), note, differenceId);
    }

    private DifferenceView mapDifference(final ResultSet rs, final int rowNum) throws SQLException {
        return new DifferenceView(
                rs.getObject("difference_id", UUID.class),
                rs.getObject("settlement_file_id", UUID.class),
                rs.getObject("payment_id", UUID.class),
                rs.getString("payment_reference"),
                rs.getString("difference_type"),
                rs.getString("paylink_status"),
                rs.getString("file_status"),
                rs.getBigDecimal("paylink_amount"),
                rs.getBigDecimal("file_amount"),
                rs.getString("details"),
                rs.getBoolean("reviewed"),
                rs.getObject("reviewed_by", UUID.class),
                instant(rs, "reviewed_at"),
                rs.getString("review_note"),
                instant(rs, "created_at"));
    }

    private static Instant instant(final ResultSet rs, final String column) throws SQLException {
        final Timestamp ts = rs.getTimestamp(column);
        if (ts == null) {
            return null;
        }
        return ts.toInstant();
    }
}
