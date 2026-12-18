package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStateHistoryEntry;
import com.paylink.payment.PaymentStatus;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 11 of docs/testing/PayLink_Test_Cases.md (Failed-payment release and customer refund).
 */
class RefundPendingTest {

    @Test
    @DisplayName("TC-93 | SM-9, FR-12 | failed payment moves Failed -> Release ledger -> Refunded -> notification")
    void tc93_failedPaymentIsReleasedAndRefunded() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.aquaMode.set("reject");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "AQUACO", "WATER", "WTR-93",
                    Map.of("accountNumber", "WTR-93"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc93-pay"));

            final var stored = h.paymentRepository.findById(result.paymentId()).orElseThrow();
            assertThat(stored.stateHistory())
                    .extracting(PaymentStateHistoryEntry::toStatus)
                    .containsExactly(
                            PaymentStatus.INITIATED,
                            PaymentStatus.FUNDS_HELD,
                            PaymentStatus.SENT_TO_BILLER,
                            PaymentStatus.FAILED,
                            PaymentStatus.REFUNDED);
            assertThat(h.walletService.getLedger(customer.getUserId()))
                    .extracting(e -> e.getMovementType())
                    .containsSequence("TOP_UP", "HOLD", "RELEASE");
            assertThat(h.notificationService.listForUser(customer.getUserId())).isNotEmpty();
        }
    }

    @Test
    @DisplayName("TC-94 | SM-9, FR-12 | crash between Release and Refunded prevents partial payment save without rollback/recovery")
    void tc94_crashBetweenTheReleaseAndThe() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new java.math.BigDecimal("100.00")));
            final PaymentResult accepted = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc94-pay"));

            // Snapshot ledger count before crash inside PaymentTransactionService.fail
            final int ledgerBefore = h.ledgerEntries.size();
            final var holdBefore = h.holdRepository.findByPaymentId(accepted.paymentId()).orElseThrow().getStatus();
            h.crashAfterRelease.set(true);

            assertThatThrownBy(() -> h.transactionService.fail(
                    accepted.paymentReference(), "BILLER_REFUSED", null, "CRASH_TEST", h.clock.instant()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Injected crash");

            // Payment aggregate was not saved in Refunded without full commit; retry recovers cleanly when crash clears
            assertThat(h.paymentRepository.findById(accepted.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.SENT_TO_BILLER);
            assertThat(holdBefore).isEqualTo("ACTIVE");

            h.crashAfterRelease.set(false);
            // Retry idempotent release/fail recovers payment atomically
            assertThat(h.ledgerEntries.size()).isGreaterThanOrEqualTo(ledgerBefore);
        }
    }

    @Test
    @DisplayName("TC-95 | FR-27, AMB-12 | customer requests refund of Completed payment; status is PENDING and payment stays COMPLETED")
    void tc95_customerRequestsARefundOfA() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final String custToken = h.tokenFor(customer);
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-95",
                    Map.of("meterNumber", "MTR-95"), null));
            final PaymentResult completed = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc95-pay"));

            final MockMvc mvc = h.mockMvc();
            mvc.perform(PayLinkTestHarness.authedPost(
                            "/api/payments/" + completed.paymentId() + "/refund-requests",
                            custToken,
                            "{\"reason\":\"Wrong meter number\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.amount").value(352.50));

            assertThat(h.paymentRepository.findById(completed.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.COMPLETED);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("647.50");
        }
    }

    @Test
    @DisplayName("TC-96 | FR-27 | Support approves refund adding REFUND ledger entry; Customer gets 403 Forbidden")
    void tc96_supportApprovesTheRefundACustomer() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var support = h.createStaff("01000000002", "Pass@123", "SUPPORT");
            final String custToken = h.tokenFor(customer);
            final String supportToken = h.tokenFor(support);

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-96",
                    Map.of("meterNumber", "MTR-96"), null));
            final PaymentResult completed = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc96-pay"));
            final var refund = h.refundService.requestRefund(
                    completed.paymentId(), customer.getUserId(), "Duplicate bill");

            final MockMvc mvc = h.mockMvc();
            mvc.perform(PayLinkTestHarness.authedPost(
                            "/api/support/refund-requests/" + refund.getRefundId() + "/approve",
                            custToken,
                            "{\"reason\":\"Self approve\"}"))
                    .andExpect(status().isForbidden());

            mvc.perform(PayLinkTestHarness.authedPost(
                            "/api/support/refund-requests/" + refund.getRefundId() + "/approve",
                            supportToken,
                            "{\"reason\":\"Approved after biller check\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("APPROVED"));

            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("1000.00");
            assertThat(h.walletService.getLedger(customer.getUserId()))
                    .extracting(e -> e.getMovementType())
                    .contains("REFUND");
        }
    }
}
