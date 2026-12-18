package com.paylink.admin;

import com.paylink.fraud.CairoDay;
import com.paylink.fraud.DayWindow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyTotalsService {

    private static final ZoneId CAIRO_ZONE = ZoneId.of("Africa/Cairo");

    private final JdbcTemplate jdbc;

    public DailyTotalsService(final JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public DailyTotalsReport generateForDate(final LocalDate date) {
        final LocalDate targetDate;
        if (date == null) {
            targetDate = LocalDate.now(CAIRO_ZONE);
        } else {
            targetDate = date;
        }
        final DayWindow window = CairoDay.windowContaining(
                targetDate.atStartOfDay(CAIRO_ZONE).toInstant());
        final Timestamp start = Timestamp.from(window.startInclusive());
        final Timestamp end = Timestamp.from(window.endExclusive());

        final List<DailyTotalsReport.BillerDailyTotals> billerTotals = jdbc.query("""
                SELECT b.biller_code,
                       b.biller_name,
                       COALESCE(SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed_count,
                       COALESCE(SUM(CASE WHEN p.status = 'COMPLETED' THEN p.bill_amount ELSE 0 END), 0)
                           AS total_amount,
                       COALESCE(SUM(CASE WHEN p.status = 'COMPLETED' THEN p.fee_amount ELSE 0 END), 0)
                           AS fees_earned,
                       COALESCE(comm.commissions_paid, 0) AS commissions_paid,
                       COALESCE(SUM(CASE WHEN fh.payment_id IS NOT NULL THEN 1 ELSE 0 END), 0) AS failed_count,
                       COALESCE(SUM(CASE WHEN p.status = 'REJECTED' THEN 1 ELSE 0 END), 0) AS rejected_count
                FROM paylink.billers b
                LEFT JOIN paylink.services s ON s.biller_id = b.biller_id
                LEFT JOIN paylink.payments p ON p.service_id = s.service_id
                    AND p.created_at >= ? AND p.created_at < ?
                LEFT JOIN (
                    SELECT DISTINCT payment_id
                    FROM paylink.payment_state_history
                    WHERE to_status = 'FAILED'
                ) fh ON fh.payment_id = p.payment_id
                LEFT JOIN (
                    SELECT cs.biller_id, SUM(le.amount) AS commissions_paid
                    FROM paylink.ledger_entries le
                    JOIN paylink.commissions c ON c.commission_id = le.commission_id
                    JOIN paylink.payments cp ON cp.payment_id = c.payment_id
                    JOIN paylink.services cs ON cs.service_id = cp.service_id
                    WHERE le.movement_type = 'COMMISSION'
                      AND le.created_at >= ? AND le.created_at < ?
                    GROUP BY cs.biller_id
                ) comm ON comm.biller_id = b.biller_id
                GROUP BY b.biller_id, b.biller_code, b.biller_name, comm.commissions_paid
                ORDER BY b.biller_code
                """, (rs, rowNum) -> new DailyTotalsReport.BillerDailyTotals(
                rs.getString("biller_code"),
                rs.getString("biller_name"),
                rs.getLong("completed_count"),
                scale(rs.getBigDecimal("total_amount")),
                scale(rs.getBigDecimal("fees_earned")),
                scale(rs.getBigDecimal("commissions_paid")),
                rs.getLong("failed_count"),
                rs.getLong("rejected_count")), start, end, start, end);

        long totalPayments = 0;
        BigDecimal totalAmount = scale(BigDecimal.ZERO);
        BigDecimal totalFees = scale(BigDecimal.ZERO);
        BigDecimal totalCommissions = scale(BigDecimal.ZERO);
        long totalFailed = 0;
        long totalRejected = 0;

        for (final DailyTotalsReport.BillerDailyTotals row : billerTotals) {
            totalPayments += row.completedPayments();
            totalAmount = totalAmount.add(row.totalAmount());
            totalFees = totalFees.add(row.feesEarned());
            totalCommissions = totalCommissions.add(row.commissionsPaid());
            totalFailed += row.failedPayments();
            totalRejected += row.rejectedPayments();
        }

        return new DailyTotalsReport(
                targetDate,
                totalPayments,
                scale(totalAmount),
                scale(totalFees),
                scale(totalCommissions),
                totalFailed,
                totalRejected,
                billerTotals);
    }

    private static BigDecimal scale(final BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
