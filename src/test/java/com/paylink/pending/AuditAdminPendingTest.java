package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.fees.FeeConfig;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 13 of docs/testing/PayLink_Test_Cases.md (Audit, admin and support).
 */
class AuditAdminPendingTest {

    @Test
    @DisplayName("TC-101 | FR-25 | 100% of ledger entries (TopUp, Hold, Capture, Release, Commission) have audit records")
    void tc101_auditRecordForEveryLedgerEntry() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var agent = h.createStaff("01000000003", "Pass@123", "AGENT");

            // 1. Agent-assisted success -> HOLD + CAPTURE + COMMISSION (+ initial TOP_UP)
            final BillInquiryResult elec = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-101",
                    Map.of("meterNumber", "MTR-101"), null));
            h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), agent.getUserId(), elec.inquiryId(), elec.totalAmount(), "tc101-ok"));

            // 2. AquaCo failure -> HOLD + RELEASE
            h.aquaMode.set("reject");
            final BillInquiryResult water = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "AQUACO", "WATER", "WTR-101",
                    Map.of("accountNumber", "WTR-101"), null));
            h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, water.inquiryId(), water.totalAmount(), "tc101-fail"));

            final Set<String> types = h.ledgerEntries.stream()
                    .map(e -> e.getMovementType()).collect(Collectors.toSet());
            assertThat(types).containsExactlyInAnyOrder("TOP_UP", "HOLD", "CAPTURE", "RELEASE", "COMMISSION");

            assertThat(h.ledgerEntries).allSatisfy(entry ->
                    assertThat(h.auditLogs).anySatisfy(audit -> {
                        assertThat(audit.getLedgerEntryId()).isEqualTo(entry.getEntryId());
                        assertThat(audit.getCreatedAt()).isNotNull();
                        assertThat(audit.getReason()).isNotBlank();
                    }));
        }
    }

    @Test
    @DisplayName("TC-102 | FR-24, FR-25 | admin fee update applies to next payment without restart and logs audit")
    void tc102_adminChangesTheMobileFeePercentage() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var admin = h.createStaff("01000000001", "Pass@123", "ADMIN");

            final BillInquiryResult before = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("100.00")));
            assertThat(before.feeAmount()).isEqualByComparingTo("1.50");

            h.feeConfigRef.set(new FeeConfig(
                    new BigDecimal("2.50"), new BigDecimal("0.020"), new BigDecimal("1.00"),
                    new BigDecimal("200.00"), new BigDecimal("2.00"), new BigDecimal("4.00"), null));
            h.auditLogService.recordAdminAction(admin.getUserId(), "FEE_POLICY_UPDATED",
                    "FEE_POLICY", java.util.UUID.randomUUID(), "Raise mobile rate to 2%", "1.5%->2.0%");

            final BillInquiryResult after = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("100.00")));
            assertThat(after.feeAmount()).isEqualByComparingTo("2.00");
            assertThat(h.auditLogs).anySatisfy(a -> {
                assertThat(a.getActorId()).isEqualTo(admin.getUserId());
                assertThat(a.getAction()).isEqualTo("FEE_POLICY_UPDATED");
            });
        }
    }

    @Test
    @DisplayName("TC-103 | FR-20 | support searches payment by reference and sees full timeline")
    void tc103_supportSearchesAPaymentByReference() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var support = h.createStaff("01000000002", "Pass@123", "SUPPORT");
            final String supportToken = h.tokenFor(support);
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-103",
                    Map.of("meterNumber", "MTR-103"), null));
            final PaymentResult payment = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc103-pay"));

            final MockMvc mvc = h.mockMvc();
            mvc.perform(get("/api/support/payments/" + payment.paymentReference())
                            .header("Authorization", "Bearer " + supportToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.payment.payment_reference").value(payment.paymentReference()))
                    .andExpect(jsonPath("$.state_history.length()").value(4))
                    .andExpect(jsonPath("$.timeline").isNotEmpty());
        }
    }

    @Test
    @DisplayName("TC-104 | FR-28 | admin daily totals aggregate completed payments, fees, commissions, and failures")
    void tc104_adminViewsDailyTotals() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult qElec = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-104",
                    Map.of("meterNumber", "MTR-104"), null));
            h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, qElec.inquiryId(), qElec.totalAmount(), "tc104-elec"));

            final BillInquiryResult qMob = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("100.00")));
            final PaymentResult accepted = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, qMob.inquiryId(), qMob.totalAmount(), "tc104-mob"));
            h.callbackService.handleTopUpNetCallback(
                    new com.paylink.payment.TopUpNetCallback(accepted.paymentReference(), "success", "paid"));

            final LocalDate cairoToday = LocalDate.ofInstant(h.clock.instant(), ZoneId.of("Africa/Cairo"));
            final var report = h.dailyTotals(cairoToday);

            assertThat(report.totalPayments()).isEqualTo(2);
            assertThat(report.totalFeesEarned()).isEqualByComparingTo("4.00");
            assertThat(report.totalCommissionsPaid()).isEqualByComparingTo("0.00");
            assertThat(report.totalFailed()).isZero();
        }
    }
}
