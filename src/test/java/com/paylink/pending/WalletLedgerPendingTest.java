package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 2 of docs/testing/PayLink_Test_Cases.md (Wallet, hold and ledger).
 */
class WalletLedgerPendingTest {

    @Test
    @DisplayName("TC-11 | FR-4, FR-25 | agent cash top-up adds 200.00 EGP with ledger and audit referencing agent")
    void tc11_agentCashTopUpForA() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createBasicCustomerWithBalance("01012345678", "Pass@123", "0.00");
            final var agent = h.createStaff("01000000003", "Pass@123", "AGENT");
            final String agentToken = h.tokenFor(agent);
            final MockMvc mvc = h.mockMvc();

            mvc.perform(PayLinkTestHarness.authedPost(
                            "/api/v1/wallets/" + customer.getUserId() + "/top-up",
                            agentToken,
                            "{\"amount\":200.00,\"source\":\"AGENT_CASH\",\"externalReference\":\"CASH-01\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.availableBalance").value(200.00))
                    .andExpect(jsonPath("$.heldBalance").value(0.00));

            final var ledger = h.walletService.getLedger(customer.getUserId());
            assertThat(ledger).hasSize(1);
            assertThat(ledger.get(0).getMovementType()).isEqualTo("TOP_UP");
            assertThat(ledger.get(0).getAmount()).isEqualByComparingTo("200.00");

            assertThat(h.auditLogs).anySatisfy(audit -> {
                assertThat(audit.getLedgerEntryId()).isEqualTo(ledger.get(0).getEntryId());
                assertThat(audit.getActorId()).isEqualTo(agent.getUserId());
                assertThat(audit.getAction()).isEqualTo("WALLET_TOP_UP");
            });
        }
    }

    @Test
    @DisplayName("HC-4 | FR-5, FR-9, FR-12 | concurrent payments covering only one succeed once and never negative")
    void hc4_twoSimultaneousPaymentsForSameWalletOnlyOneSucceeds() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "500.00");
            final var q1 = h.billInquiryService.inquire(new com.paylink.payment.BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-C1",
                    java.util.Map.of("meterNumber", "MTR-C1"), null));
            final var q2 = h.billInquiryService.inquire(new com.paylink.payment.BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-C2",
                    java.util.Map.of("meterNumber", "MTR-C2"), null));

            final var latch = new java.util.concurrent.CountDownLatch(1);
            final var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                final var f1 = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        latch.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return h.paymentProcessingService.pay(new com.paylink.payment.PayBillCommand(
                            customer.getUserId(), null, q1.inquiryId(), q1.totalAmount(), "hc4-k1"));
                }, pool);
                final var f2 = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        latch.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return h.paymentProcessingService.pay(new com.paylink.payment.PayBillCommand(
                            customer.getUserId(), null, q2.inquiryId(), q2.totalAmount(), "hc4-k2"));
                }, pool);
                latch.countDown();

                final var r1 = f1.get(10, java.util.concurrent.TimeUnit.SECONDS);
                final var r2 = f2.get(10, java.util.concurrent.TimeUnit.SECONDS);

                assertThat(java.util.List.of(r1.status(), r2.status()))
                        .containsExactlyInAnyOrder(
                                com.paylink.payment.PaymentStatus.COMPLETED,
                                com.paylink.payment.PaymentStatus.REJECTED);
                final var bal = h.walletService.getWalletBalance(customer.getUserId());
                assertThat(bal.availableBalance()).isEqualByComparingTo("147.50");
                assertThat(bal.availableBalance()).isGreaterThanOrEqualTo(java.math.BigDecimal.ZERO);
                assertThat(bal.heldBalance()).isEqualByComparingTo("0.00");
            } finally {
                pool.shutdownNow();
            }
        }
    }
}
