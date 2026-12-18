package com.paylink.reconciliation;

import com.paylink.fraud.DayWindow;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReconciliationRepository {

    Optional<UUID> findBillerIdByCode(String billerCode);

    List<PaymentSnapshot> findPaymentsForBillerAndWindow(String billerCode, DayWindow window);

    List<UnresolvedPaymentView> findUnresolvedUnknowns(Instant now);

    void saveReport(SettlementReportRecord report, List<DifferenceRecord> differences);

    List<SettlementReportView> listReports();

    List<DifferenceView> listDifferences(Boolean reviewed);

    Optional<DifferenceView> findDifferenceById(UUID differenceId);

    void markDifferenceReviewed(UUID differenceId, UUID reviewerId, String note, Instant reviewedAt);

    record PaymentSnapshot(
            UUID paymentId,
            String paymentReference,
            String billerCode,
            PaymentStatus status,
            BigDecimal billAmount,
            Instant createdAt) {
    }

    record UnresolvedPaymentView(
            UUID paymentId,
            String paymentReference,
            String billerCode,
            BigDecimal billAmount,
            BigDecimal totalAmount,
            Instant createdAt,
            long ageMinutes) {
    }

    record SettlementReportRecord(
            UUID settlementFileId,
            UUID billerId,
            String billerCode,
            LocalDate fileDate,
            String fileName,
            String status,
            int matchedCount,
            int resolvedCount,
            int flaggedCount,
            int unresolvedCount,
            Instant receivedAt) {
    }

    record DifferenceRecord(
            UUID differenceId,
            UUID settlementFileId,
            UUID paymentId,
            String paymentReference,
            String differenceType,
            String paylinkStatus,
            String fileStatus,
            BigDecimal paylinkAmount,
            BigDecimal fileAmount,
            String details,
            Instant createdAt) {
    }

    record SettlementReportView(
            UUID settlementFileId,
            String billerCode,
            LocalDate fileDate,
            String fileName,
            String status,
            int matchedCount,
            int resolvedCount,
            int flaggedCount,
            int unresolvedCount,
            Instant receivedAt) {
    }

    record DifferenceView(
            UUID differenceId,
            UUID settlementFileId,
            UUID paymentId,
            String paymentReference,
            String differenceType,
            String paylinkStatus,
            String fileStatus,
            BigDecimal paylinkAmount,
            BigDecimal fileAmount,
            String details,
            boolean reviewed,
            UUID reviewedBy,
            Instant reviewedAt,
            String reviewNote,
            Instant createdAt) {
    }
}
