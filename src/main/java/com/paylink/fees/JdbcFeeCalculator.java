package com.paylink.fees;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production fee calculator backed by the biller/service/fee-policy tables.
 * The in-memory FeeCalculator remains useful for pure unit tests; Spring uses this adapter.
 */
@Component
public class JdbcFeeCalculator extends FeeCalculator {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private final JdbcTemplate jdbc;

    public JdbcFeeCalculator(final JdbcTemplate jdbc) {
        super(new FeeConfig(new BigDecimal("2.50"), new BigDecimal("0.015"), new BigDecimal("1.00"),
                new BigDecimal("200.00"), new BigDecimal("2.00"), new BigDecimal("4.00"), null));
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal feeFor(
            final ServiceType serviceType,
            final String billerCode,
            final BigDecimal amount,
            final LocalDate date) {
        if (serviceType == null || billerCode == null || billerCode.isBlank()
                || amount == null || amount.signum() <= 0 || date == null) {
            throw new IllegalArgumentException("Service, biller, positive amount and date are required");
        }
        final BigDecimal normalizedAmount = amount.setScale(2, RoundingMode.HALF_UP);
        final Policy policy = findActivePolicy(billerCode, serviceType);
        if (hasActivePromotion(billerCode, date)) {
            return ZERO;
        }
        return switch (policy.type().toUpperCase(Locale.ROOT)) {
            case "FIXED" -> requireAmount(policy.fixedAmount(), "fixed_amount");
            case "PERCENTAGE" -> percentageFee(normalizedAmount, policy);
            case "TIERED" -> tieredFee(policy.policyId(), normalizedAmount);
            default -> throw new IllegalStateException("Unsupported fee policy type: " + policy.type());
        };
    }

    private Policy findActivePolicy(final String billerCode, final ServiceType serviceType) {
        final List<Policy> policies = jdbc.query("""
                SELECT TOP (1) fp.fee_policy_id, fp.fee_type, fp.fixed_amount,
                       fp.percentage_rate, fp.minimum_fee, fp.maximum_fee
                FROM paylink.services s
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                JOIN paylink.fee_policies fp ON fp.fee_policy_id = s.fee_policy_id
                WHERE UPPER(b.biller_code) = UPPER(?)
                  AND UPPER(b.status) = 'ACTIVE'
                  AND UPPER(s.status) = 'ACTIVE'
                  AND UPPER(s.service_type) = UPPER(?)
                """, (rs, rowNum) -> mapPolicy(rs), billerCode.trim(), serviceType.name());
        if (policies.isEmpty()) {
            throw new IllegalStateException("No active fee policy for " + billerCode + "/" + serviceType);
        }
        return policies.get(0);
    }

    private boolean hasActivePromotion(final String billerCode, final LocalDate date) {
        final Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM paylink.promotions p
                JOIN paylink.billers b ON b.biller_id = p.biller_id
                WHERE UPPER(b.biller_code) = UPPER(?)
                  AND UPPER(p.status) = 'ACTIVE'
                  AND CONVERT(date, p.start_at) <= ?
                  AND CONVERT(date, p.end_at) >= ?
                """, Integer.class, billerCode.trim(), java.sql.Date.valueOf(date), java.sql.Date.valueOf(date));
        return count != null && count > 0;
    }

    private BigDecimal percentageFee(final BigDecimal amount, final Policy policy) {
        final BigDecimal rate = policy.percentageRate();
        if (rate == null || rate.signum() < 0) {
            throw new IllegalStateException("Fee policy has invalid percentage_rate");
        }
        BigDecimal fee = amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        if (policy.minimumFee() != null && fee.compareTo(policy.minimumFee()) < 0) {
            fee = policy.minimumFee();
        }
        if (policy.maximumFee() != null && fee.compareTo(policy.maximumFee()) > 0) {
            fee = policy.maximumFee();
        }
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal tieredFee(final java.util.UUID policyId, final BigDecimal amount) {
        final List<BigDecimal> values = jdbc.query("""
                SELECT TOP (1) fee_amount
                FROM paylink.fee_policy_tiers
                WHERE fee_policy_id = ? AND lower_amount <= ?
                  AND (upper_amount IS NULL OR upper_amount >= ?)
                ORDER BY lower_amount DESC
                """, (rs, rowNum) -> rs.getBigDecimal(1), policyId, amount, amount);
        if (values.isEmpty()) {
            throw new IllegalStateException("No fee tier covers amount " + amount);
        }
        return values.get(0).setScale(2, RoundingMode.HALF_UP);
    }

    private static Policy mapPolicy(final ResultSet rs) throws SQLException {
        return new Policy(rs.getObject("fee_policy_id", java.util.UUID.class), rs.getString("fee_type"),
                rs.getBigDecimal("fixed_amount"), rs.getBigDecimal("percentage_rate"),
                rs.getBigDecimal("minimum_fee"), rs.getBigDecimal("maximum_fee"));
    }

    private static BigDecimal requireAmount(final BigDecimal value, final String column) {
        if (value == null || value.signum() < 0) {
            throw new IllegalStateException("Fee policy has invalid " + column);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private record Policy(java.util.UUID policyId, String type, BigDecimal fixedAmount,
                          BigDecimal percentageRate, BigDecimal minimumFee, BigDecimal maximumFee) {
    }
}