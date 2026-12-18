package com.paylink.reconciliation;

import com.paylink.fraud.CairoDay;
import com.paylink.fraud.DayWindow;
import com.paylink.payment.PaymentStatus;
import com.paylink.payment.PaymentTransactionService;
import com.paylink.shared.api.ResourceNotFoundException;
import com.paylink.shared.audit.AuditLogService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Daily reconciliation against biller settlement CSV files (FR-26, HC-7, SM-7, SM-8).
 */
@Service
public class ReconciliationService {

    private static final Logger LOG = LoggerFactory.getLogger(ReconciliationService.class);
    private static final ZoneId CAIRO_ZONE = ZoneId.of("Africa/Cairo");

    private final ReconciliationRepository repository;
    private final SettlementCsvParser parser;
    private final PaymentTransactionService transactions;
    private final AuditLogService auditLog;
    private final Clock clock;
    private final Path settlementDirectory;

    @Autowired
    public ReconciliationService(
            final ReconciliationRepository repository,
            final SettlementCsvParser parser,
            final PaymentTransactionService transactions,
            final AuditLogService auditLog,
            final Clock clock,
            @Value("${paylink.reconciliation.folder:/data/settlements}") final String folder) {
        this.repository = repository;
        this.parser = parser;
        this.transactions = transactions;
        this.auditLog = auditLog;
        this.clock = clock;
        this.settlementDirectory = Path.of(folder);
    }

    public ReconciliationService(
            final ReconciliationRepository repository,
            final SettlementCsvParser parser,
            final PaymentTransactionService transactions,
            final AuditLogService auditLog,
            final Clock clock) {
        this(repository, parser, transactions, auditLog, clock, "/data/settlements");
    }

    public ReconciliationRunResult reconcile(
            final String billerCode,
            final LocalDate fileDate,
            final String fileName,
            final String csvContent,
            final UUID actorId) {
        final String normalizedBiller = billerCode.trim().toUpperCase(Locale.ROOT);
        final LocalDate targetDate = resolveDate(fileDate);
        final UUID billerId = repository.findBillerIdByCode(normalizedBiller)
                .orElseThrow(() -> new ResourceNotFoundException("Unknown biller: " + billerCode));
        final Instant now = clock.instant();
        final UUID settlementFileId = UUID.randomUUID();

        final List<SettlementCsvParser.SettlementCsvRow> csvRows = parser.parse(csvContent);
        final Map<String, SettlementCsvParser.SettlementCsvRow> csvByRef = new LinkedHashMap<>();
        for (final SettlementCsvParser.SettlementCsvRow row : csvRows) {
            csvByRef.put(row.paymentReference(), row);
        }

        final DayWindow window = CairoDay.windowContaining(
                targetDate.atStartOfDay(CAIRO_ZONE).toInstant());
        final List<ReconciliationRepository.PaymentSnapshot> dbPayments =
                repository.findPaymentsForBillerAndWindow(normalizedBiller, window);
        final List<ReconciliationRepository.DifferenceRecord> differences = new ArrayList<>();
        final Counters counters = processPayments(
                settlementFileId, dbPayments, csvByRef, differences, now);
        flagOrphanCsvRows(settlementFileId, csvByRef, differences, counters, now);

        final List<ReconciliationRepository.UnresolvedPaymentView> unresolved =
                repository.findUnresolvedUnknowns(now);
        final String effectiveName = effectiveFileName(fileName, normalizedBiller, targetDate);
        final ReconciliationRepository.SettlementReportRecord reportRecord =
                new ReconciliationRepository.SettlementReportRecord(
                        settlementFileId, billerId, normalizedBiller, targetDate, effectiveName,
                        "COMPLETED", counters.matched, counters.resolved,
                        differences.size(), unresolved.size(), now);
        repository.saveReport(reportRecord, differences);
        if (auditLog != null) {
            auditLog.recordAdminAction(actorId, "RECONCILIATION_RUN", "SETTLEMENT_FILE",
                    settlementFileId, "Reconciled " + normalizedBiller + " for " + targetDate,
                    "matched=" + counters.matched + ", resolved=" + counters.resolved
                            + ", flagged=" + differences.size());
        }
        return new ReconciliationRunResult(
                settlementFileId, normalizedBiller, targetDate, effectiveName,
                counters.matched, counters.resolved, differences.size(),
                unresolved.size(), differences, unresolved);
    }

    public List<ReconciliationRepository.SettlementReportView> listReports() {
        return repository.listReports();
    }

    public List<ReconciliationRepository.DifferenceView> listDifferences(final Boolean reviewed) {
        return repository.listDifferences(reviewed);
    }

    public List<ReconciliationRepository.UnresolvedPaymentView> listUnresolvedUnknowns() {
        return repository.findUnresolvedUnknowns(clock.instant());
    }

    public ReconciliationRepository.DifferenceView reviewDifference(
            final UUID differenceId, final UUID reviewerId, final String note) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("Review note is required");
        }
        final ReconciliationRepository.DifferenceView existing = repository.findDifferenceById(differenceId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Reconciliation difference not found: " + differenceId));
        final Instant now = clock.instant();
        repository.markDifferenceReviewed(differenceId, reviewerId, note.trim(), now);
        if (auditLog != null) {
            auditLog.recordAdminAction(reviewerId, "RECONCILIATION_REVIEWED",
                    "RECONCILIATION_DIFFERENCE", differenceId, note.trim(),
                    "paymentReference=" + existing.paymentReference());
        }
        return repository.findDifferenceById(differenceId).orElse(existing);
    }

    @Scheduled(cron = "0 0 1 * * *", zone = "Africa/Cairo")
    public void runNightlyScheduledReconciliation() {
        if (!Files.isDirectory(settlementDirectory)) {
            return;
        }
        final LocalDate yesterday = LocalDate.now(clock.withZone(CAIRO_ZONE)).minusDays(1);
        for (final String biller : List.of("ELECTROCO", "AQUACO", "TOPUPNET")) {
            final String fileName = "settlement_" + biller.toLowerCase(Locale.ROOT) + "_" + yesterday + ".csv";
            final Path filePath = settlementDirectory.resolve(fileName);
            if (!Files.isRegularFile(filePath)) {
                continue;
            }
            try {
                final String content = Files.readString(filePath);
                reconcile(biller, yesterday, fileName, content, null);
            } catch (IOException exception) {
                LOG.error("Failed reading settlement file {}", filePath, exception);
            }
        }
    }

    private Counters processPayments(
            final UUID settlementFileId,
            final List<ReconciliationRepository.PaymentSnapshot> dbPayments,
            final Map<String, SettlementCsvParser.SettlementCsvRow> csvByRef,
            final List<ReconciliationRepository.DifferenceRecord> differences,
            final Instant now) {
        final Counters counters = new Counters();
        for (final ReconciliationRepository.PaymentSnapshot payment : dbPayments) {
            final SettlementCsvParser.SettlementCsvRow csvRow = csvByRef.remove(payment.paymentReference());
            reconcileOne(settlementFileId, payment, csvRow, differences, counters, now);
        }
        return counters;
    }

    private void reconcileOne(
            final UUID settlementFileId,
            final ReconciliationRepository.PaymentSnapshot payment,
            final SettlementCsvParser.SettlementCsvRow csvRow,
            final List<ReconciliationRepository.DifferenceRecord> differences,
            final Counters counters,
            final Instant now) {
        if (payment.status() == PaymentStatus.UNKNOWN) {
            resolveUnknown(settlementFileId, payment, csvRow, differences, counters, now);
            return;
        }
        if (payment.status() == PaymentStatus.COMPLETED) {
            if (csvRow == null) {
                differences.add(difference(settlementFileId, payment, null,
                        "MISSING_FROM_SETTLEMENT", "Completed payment missing from settlement file", now));
            } else if (!csvRow.isPaid()) {
                differences.add(difference(settlementFileId, payment, csvRow,
                        "STATUS_MISMATCH", "Completed in PayLink but not PAID in settlement file", now));
            } else if (payment.billAmount().compareTo(csvRow.amount()) != 0) {
                differences.add(difference(settlementFileId, payment, csvRow,
                        "AMOUNT_MISMATCH", "Payment amount differs between PayLink and settlement file", now));
            } else {
                counters.matched++;
            }
            return;
        }
        if ((payment.status() == PaymentStatus.FAILED || payment.status() == PaymentStatus.REFUNDED)
                && csvRow != null && csvRow.isPaid()) {
            differences.add(difference(settlementFileId, payment, csvRow,
                    "PAID_AT_BILLER_FAILED_IN_PAYLINK",
                    "Settlement file lists a payment as paid while PayLink recorded Failed/Refunded", now));
        }
    }

    private void resolveUnknown(
            final UUID settlementFileId,
            final ReconciliationRepository.PaymentSnapshot payment,
            final SettlementCsvParser.SettlementCsvRow csvRow,
            final List<ReconciliationRepository.DifferenceRecord> differences,
            final Counters counters,
            final Instant now) {
        if (csvRow != null && csvRow.isPaid()) {
            if (payment.billAmount().compareTo(csvRow.amount()) != 0) {
                differences.add(difference(settlementFileId, payment, csvRow,
                        "AMOUNT_MISMATCH", "Unknown payment amount mismatches settlement file", now));
                return;
            }
            if (transactions.complete(payment.paymentReference(), "RECONCILIATION_SETTLEMENT_CONFIRMED", now)) {
                counters.resolved++;
            }
            return;
        }
        if (transactions.fail(payment.paymentReference(), "BILLER_REFUSED", null,
                "RECONCILIATION_NOT_FOUND", now)) {
            counters.resolved++;
        }
    }

    private static void flagOrphanCsvRows(
            final UUID settlementFileId,
            final Map<String, SettlementCsvParser.SettlementCsvRow> remainingCsv,
            final List<ReconciliationRepository.DifferenceRecord> differences,
            final Counters counters,
            final Instant now) {
        for (final SettlementCsvParser.SettlementCsvRow row : remainingCsv.values()) {
            differences.add(new ReconciliationRepository.DifferenceRecord(
                    UUID.randomUUID(),
                    settlementFileId,
                    null,
                    row.paymentReference(),
                    "MISSING_IN_PAYLINK",
                    null,
                    row.status(),
                    null,
                    row.amount(),
                    "Settlement row has no matching PayLink payment",
                    now));
            counters.flagged++;
        }
    }

    private static ReconciliationRepository.DifferenceRecord difference(
            final UUID settlementFileId,
            final ReconciliationRepository.PaymentSnapshot payment,
            final SettlementCsvParser.SettlementCsvRow csvRow,
            final String type,
            final String details,
            final Instant now) {
        final String fileStatus;
        final java.math.BigDecimal fileAmount;
        if (csvRow == null) {
            fileStatus = "MISSING";
            fileAmount = null;
        } else {
            fileStatus = csvRow.status();
            fileAmount = csvRow.amount();
        }
        return new ReconciliationRepository.DifferenceRecord(
                UUID.randomUUID(),
                settlementFileId,
                payment.paymentId(),
                payment.paymentReference(),
                type,
                payment.status().name(),
                fileStatus,
                payment.billAmount(),
                fileAmount,
                details,
                now);
    }

    private LocalDate resolveDate(final LocalDate fileDate) {
        if (fileDate != null) {
            return fileDate;
        }
        return LocalDate.ofInstant(clock.instant(), CAIRO_ZONE);
    }

    private static String effectiveFileName(
            final String fileName, final String billerCode, final LocalDate targetDate) {
        if (fileName != null && !fileName.isBlank()) {
            return fileName.trim();
        }
        return "settlement_" + billerCode.toLowerCase(Locale.ROOT) + "_" + targetDate + ".csv";
    }

    private static final class Counters {
        private int matched;
        private int resolved;
        private int flagged;
    }

    public record ReconciliationRunResult(
            UUID settlementFileId,
            String billerCode,
            LocalDate fileDate,
            String fileName,
            int matchedCount,
            int resolvedCount,
            int flaggedCount,
            int unresolvedCount,
            List<ReconciliationRepository.DifferenceRecord> differences,
            List<ReconciliationRepository.UnresolvedPaymentView> unresolvedUnknowns) {
    }
}
