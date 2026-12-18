package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 5 of docs/testing/PayLink_Test_Cases.md (Payment limits and fraud checks).
 */
class FraudPendingTest {

    @Test
    @DisplayName("TC-55 | FR-21 | blocked account cannot pay, places no hold, and can still view wallet")
    void tc55_aBlockedAccountCannotPay() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var support = h.createStaff("01000000002", "Pass@123", "SUPPORT");
            final String custToken = h.tokenFor(customer);
            final String supportToken = h.tokenFor(support);
            final MockMvc mvc = h.mockMvc();

            mvc.perform(patch("/api/v1/accounts/" + customer.getUserId() + "/block")
                            .header("Authorization", "Bearer " + supportToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"Suspicious activity\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accountStatus").value("BLOCKED"));

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-55",
                    Map.of("meterNumber", "MTR-55"), null));
            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc55-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.REJECTED);
            assertThat(result.failureReason()).isEqualTo("ACCOUNT_BLOCKED");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");

            mvc.perform(get("/api/v1/wallets/" + customer.getUserId())
                            .header("Authorization", "Bearer " + custToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.availableBalance").value(1000.00));
        }
    }

    @Test
    @DisplayName("TC-56 | FR-21 | unblocked account can pay again immediately")
    void tc56_anUnblockedAccountCanPayAgain() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var support = h.createStaff("01000000002", "Pass@123", "SUPPORT");
            final String supportToken = h.tokenFor(support);
            final MockMvc mvc = h.mockMvc();

            h.accountService.blockAccount(customer.getUserId(), "Temporary hold", null, support.getUserId());

            mvc.perform(patch("/api/v1/accounts/" + customer.getUserId() + "/unblock")
                            .header("Authorization", "Bearer " + supportToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"Verified identity\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accountStatus").value("ACTIVE"));

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-56",
                    Map.of("meterNumber", "MTR-56"), null));
            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc56-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
        }
    }

    @Test
    @DisplayName("TC-57 | SM-2 | fraud rejection leaves zero ledger entries and unchanged wallet balance")
    void tc57_aFraudRejectionLeavesNoTrace() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.catalogService.addOrReplace(new com.paylink.catalog.BillerDefinition(
                    "TOPUPNET", "TopUpNet", "REST/JSON async", true,
                    java.util.List.of(new com.paylink.catalog.BillerServiceDefinition(
                            "MOBILE", "Mobile Top-up", "MOBILE",
                            new BigDecimal("1.00"), new BigDecimal("5000.00"),
                            java.util.List.of("mobileNumber"), true))));

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("4.99")));

            final int ledgerBefore = h.walletService.getLedger(customer.getUserId()).size();
            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc57-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.REJECTED);
            assertThat(result.failureReason()).isEqualTo("AMOUNT_BELOW_MINIMUM");
            assertThat(h.walletService.getLedger(customer.getUserId())).hasSize(ledgerBefore);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("1000.00");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
        }
    }
}
