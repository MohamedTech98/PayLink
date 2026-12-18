package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.fraud.CairoDay;
import com.paylink.integration.ElectroCoAdapter;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Section 12 of docs/testing/PayLink_Test_Cases.md (Nightly Reconciliation).
 */
class ReconciliationPendingTest {

    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    @Test
    @DisplayName("TC-97 | HC-7, FR-26 | settlement CSV listing a PayLink-Failed payment flags discrepancy without changing state")
    void tc97_settlementListsAPaymentPaylinkHas() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.aquaMode.set("reject");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "AQUACO", "WATER", "WTR-97",
                    Map.of("accountNumber", "WTR-97"), null));
            final PaymentResult failed = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc97-pay"));
            assertThat(failed.status()).isEqualTo(PaymentStatus.REFUNDED);

            final LocalDate date = LocalDate.ofInstant(h.clock.instant(), CAIRO);
            final String csv = "payment_reference,biller_reference,amount,timestamp,status\n"
                    + failed.paymentReference() + ",A-W-1001,120.00,2026-12-18T10:00:00Z,PAID\n";
            final var report = h.reconciliationService.reconcile("AQUACO", date, null, csv, null);

            assertThat(report.flaggedCount()).isEqualTo(1);
            assertThat(report.differences()).singleElement().satisfies(diff -> {
                assertThat(diff.paymentReference()).isEqualTo(failed.paymentReference());
                assertThat(diff.differenceType()).isEqualTo("PAID_AT_BILLER_FAILED_IN_PAYLINK");
            });
            assertThat(h.paymentRepository.findById(failed.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.REFUNDED);
        }
    }

    @Test
    @DisplayName("TC-98 | FR-26 | Completed payment missing from settlement CSV is flagged")
    void tc98_completedPaymentMissingFromTheFile() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-98",
                    Map.of("meterNumber", "MTR-98"), null));
            final PaymentResult completed = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc98-pay"));

            final LocalDate date = LocalDate.ofInstant(h.clock.instant(), CAIRO);
            final String emptyCsv = "payment_reference,biller_reference,amount,timestamp,status\n";
            final var report = h.reconciliationService.reconcile("ELECTROCO", date, null, emptyCsv, null);

            assertThat(report.flaggedCount()).isEqualTo(1);
            assertThat(report.differences()).singleElement().satisfies(diff -> {
                assertThat(diff.paymentReference()).isEqualTo(completed.paymentReference());
                assertThat(diff.differenceType()).isEqualTo("MISSING_FROM_SETTLEMENT");
            });
        }
    }

    @Test
    @DisplayName("TC-99 | FR-26 | matching settlement CSV produces zero differences")
    void tc99_fileAndPaylinkAgree() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-99",
                    Map.of("meterNumber", "MTR-99"), null));
            final PaymentResult completed = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc99-pay"));

            final LocalDate date = LocalDate.ofInstant(h.clock.instant(), CAIRO);
            final String csv = "payment_reference,biller_reference,amount,timestamp,status\n"
                    + completed.paymentReference() + ",E-INV-1001,350.00,2026-12-18T10:00:00Z,PAID\n";
            final var report = h.reconciliationService.reconcile("ELECTROCO", date, null, csv, null);

            assertThat(report.matchedCount()).isEqualTo(1);
            assertThat(report.flaggedCount()).isZero();
            assertThat(report.differences()).isEmpty();
        }
    }

    @Test
    @DisplayName("TC-100 | SM-7, SM-8, FR-26 | Unknown listed in CSV becomes Completed; Unknown missing becomes Failed->Refunded")
    void tc100_unknownPaymentsResolvedByTheFile() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                    URI.create(h.electroUrl), Duration.ofMillis(120), PayLinkTestHarness.ELECTRO_SECRET));
            h.electroDelayMs.set(350L);
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "2000.00");

            final UUID q1 = UUID.randomUUID();
            final UUID q2 = UUID.randomUUID();
            for (final UUID qid : new UUID[]{q1, q2}) {
                h.inquiryRepository.save(new com.paylink.payment.PaymentInquiry(
                        qid, customer.getUserId(), "ELECTROCO", "ELECTRICITY",
                        com.paylink.fees.ServiceType.ELECTRICITY, "E-INV-1001", "MTR-100",
                        Map.of("meterNumber", "MTR-100"), new BigDecimal("350.00"),
                        new BigDecimal("2.50"), new BigDecimal("352.50"), "EGP", "Electricity", h.clock.instant()));
            }
            final PaymentResult u1 = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, q1, new BigDecimal("352.50"), "tc100-u1"));
            final PaymentResult u2 = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, q2, new BigDecimal("352.50"), "tc100-u2"));
            assertThat(u1.status()).isEqualTo(PaymentStatus.UNKNOWN);
            assertThat(u2.status()).isEqualTo(PaymentStatus.UNKNOWN);

            final LocalDate date = LocalDate.ofInstant(h.clock.instant(), CAIRO);
            final String csv = "payment_reference,biller_reference,amount,timestamp,status\n"
                    + u1.paymentReference() + ",E-INV-1001,350.00,2026-12-18T10:00:00Z,PAID\n";
            final var report = h.reconciliationService.reconcile("ELECTROCO", date, null, csv, null);

            assertThat(report.resolvedCount()).isEqualTo(2);
            assertThat(h.paymentRepository.findById(u1.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.COMPLETED);
            assertThat(h.paymentRepository.findById(u2.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.REFUNDED);
        }
    }
}
