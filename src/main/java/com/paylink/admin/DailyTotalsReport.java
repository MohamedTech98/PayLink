package com.paylink.admin;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record DailyTotalsReport(
        LocalDate date,
        long totalPayments,
        BigDecimal totalAmount,
        BigDecimal totalFeesEarned,
        BigDecimal totalCommissionsPaid,
        long totalFailed,
        long totalRejected,
        List<BillerDailyTotals> byBiller) {

    public record BillerDailyTotals(
            String billerCode,
            String billerName,
            long completedPayments,
            BigDecimal totalAmount,
            BigDecimal feesEarned,
            BigDecimal commissionsPaid,
            long failedPayments,
            long rejectedPayments) {
    }
}
