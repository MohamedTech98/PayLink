package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.fees.AgentCommissionService;
import com.paylink.fees.AgentWalletCreditPort;
import com.paylink.fees.CommissionCalculator;
import com.paylink.fees.CommissionRecord;
import com.paylink.fees.CommissionStore;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 9 of docs/testing/PayLink_Test_Cases.md (Agent payments and commission).
 */
class AgentCommissionPendingTest {

    @Test
    @DisplayName("TC-81 | FR-17, BR-07, AMB-04 | agent pays customer bill; customer pays 352.50 and agent earns 1.00")
    void tc81_agentPaysElectricityForACustomer() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var agent = h.createStaff("01000000003", "Pass@123", "AGENT");
            final String agentToken = h.tokenFor(agent);
            final MockMvc mvc = h.mockMvc();

            final String inquiryJson = mvc.perform(PayLinkTestHarness.authedPost(
                            "/api/payments/inquiries", agentToken,
                            "{\"biller_code\":\"ELECTROCO\",\"service_code\":\"ELECTRICITY\","
                                    + "\"customer_reference\":\"MTR-81\",\"inputs\":{\"meterNumber\":\"MTR-81\"},"
                                    + "\"customer_id\":\"" + customer.getUserId() + "\",\"customer_consent\":true}"))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();

            final BillInquiryResult quote = h.objectMapper.readValue(inquiryJson, BillInquiryResult.class);
            final String payJson = mvc.perform(PayLinkTestHarness.authedPost(
                            "/api/payments", agentToken,
                            "{\"inquiry_id\":\"" + quote.inquiryId() + "\",\"expected_total\":"
                                    + quote.totalAmount() + ",\"customer_id\":\"" + customer.getUserId()
                                    + "\",\"customer_consent\":true}")
                            .header("Idempotency-Key", "tc81-agent-key"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andReturn().getResponse().getContentAsString();

            final PaymentResult result = h.objectMapper.readValue(payJson, PaymentResult.class);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("647.50");
            assertThat(h.walletService.getWalletBalance(agent.getUserId()).availableBalance())
                    .isEqualByComparingTo("1.00");
            assertThat(h.paymentRepository.findById(result.paymentId()).orElseThrow().agentId())
                    .isEqualTo(agent.getUserId());
        }
    }

    @Test
    @DisplayName("TC-84 | BR-07 | no commission is created or credited when agent payment fails")
    void tc84_noCommissionOnAFailedPayment() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var agent = h.createStaff("01000000003", "Pass@123", "AGENT");
            h.aquaMode.set("reject");

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "AQUACO", "WATER", "WTR-84",
                    Map.of("accountNumber", "WTR-84"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new com.paylink.payment.PayBillCommand(
                    customer.getUserId(), agent.getUserId(), quote.inquiryId(), quote.totalAmount(), "tc84-fail"));

            assertThat(result.status()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(h.commissionStore.existsForPayment(result.paymentId())).isFalse();
            assertThat(h.walletService.getWalletBalance(agent.getUserId()).availableBalance())
                    .isEqualByComparingTo("0.00");
        }
    }

    @Test
    @DisplayName("TC-85 (unit scope) | completed-payment commission is recorded and credited only once")
    void tc85_commissionOnlyAfterCompleted() {
        final UUID paymentId = UUID.randomUUID();
        final UUID agentId = UUID.randomUUID();
        final CommissionStore store = mock(CommissionStore.class);
        final AgentWalletCreditPort walletCredit = mock(AgentWalletCreditPort.class);
        when(store.existsForPayment(paymentId)).thenReturn(false, true);
        final AgentCommissionService service = new AgentCommissionService(
                new CommissionCalculator(new BigDecimal("0.40")), store, walletCredit);

        service.onPaymentCompleted(paymentId, agentId, new BigDecimal("2.50"));
        service.onPaymentCompleted(paymentId, agentId, new BigDecimal("2.50"));

        final ArgumentCaptor<CommissionRecord> record = ArgumentCaptor.forClass(CommissionRecord.class);
        verify(store).save(record.capture());
        assertThat(record.getValue().paymentId()).isEqualTo(paymentId);
        assertThat(record.getValue().agentId()).isEqualTo(agentId);
        assertThat(record.getValue().commissionAmount()).isEqualByComparingTo("1.00");
        verify(walletCredit).creditAvailable(agentId, new BigDecimal("1.00"),
                "PAYMENT-COMMISSION-" + paymentId);
    }

    @Test
    @DisplayName("TC-86 (unit scope) | a payment without an agent creates no commission")
    void tc86_noAgentNoCommission() {
        final CommissionStore store = mock(CommissionStore.class);
        final AgentWalletCreditPort walletCredit = mock(AgentWalletCreditPort.class);
        final AgentCommissionService service = new AgentCommissionService(
                new CommissionCalculator(new BigDecimal("0.40")), store, walletCredit);

        service.onPaymentCompleted(UUID.randomUUID(), null, new BigDecimal("2.50"));

        verifyNoInteractions(store, walletCredit);
    }

    @Test
    @DisplayName("TC-87 | FR-17, AMB-03 | Agent calling Admin endpoint receives 403 Forbidden")
    void tc87_agentTokenOnAnAdminEndpoint() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var agent = h.createStaff("01000000003", "Pass@123", "AGENT");
            final String agentToken = h.tokenFor(agent);
            final MockMvc mvc = h.mockMvc();

            mvc.perform(PayLinkTestHarness.authedPost("/api/admin/notifications/provider-fault",
                            agentToken, "{\"channel\":\"SMS\",\"down\":true}"))
                    .andExpect(status().isForbidden());
        }
    }
}
