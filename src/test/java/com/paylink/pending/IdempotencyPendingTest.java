package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 8 of docs/testing/PayLink_Test_Cases.md (Idempotency and duplicates).
 */
class IdempotencyPendingTest {

    @Test
    @DisplayName("TC-75 | HC-1, FR-10 | same payment sent twice with same Idempotency-Key charges once")
    void tc75_samePaymentSentTwiceWithThe() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final String token = h.tokenFor(customer);
            final MockMvc mvc = h.mockMvc();

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-75",
                    Map.of("meterNumber", "MTR-75"), null));
            final String body = "{\"inquiry_id\":\"" + quote.inquiryId()
                    + "\",\"expected_total\":" + quote.totalAmount() + "}";

            final String firstResp = mvc.perform(PayLinkTestHarness.authedPost("/api/payments", token, body)
                            .header("Idempotency-Key", "K1"))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Idempotent-Replay", "false"))
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andReturn().getResponse().getContentAsString();

            final String secondResp = mvc.perform(PayLinkTestHarness.authedPost("/api/payments", token, body)
                            .header("Idempotency-Key", "K1"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Idempotent-Replay", "true"))
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andReturn().getResponse().getContentAsString();

            final PaymentResult r1 = h.objectMapper.readValue(firstResp, PaymentResult.class);
            final PaymentResult r2 = h.objectMapper.readValue(secondResp, PaymentResult.class);
            assertThat(r2.paymentId()).isEqualTo(r1.paymentId());
            assertThat(h.paymentRepository.allPayments()).hasSize(1);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("647.50");
        }
    }

    @Test
    @DisplayName("TC-76 | FR-10 | repeat within 24h retention window returns original result without second hold")
    void tc76_repeatAfterThePaymentCompleted() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-76",
                    Map.of("meterNumber", "MTR-76"), null));
            final PayBillCommand cmd = new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "K-24H");

            final PaymentResult first = h.paymentProcessingService.pay(cmd);
            h.clock.advance(Duration.ofHours(23));
            final PaymentResult replay = h.paymentProcessingService.pay(cmd);

            assertThat(replay.idempotentReplay()).isTrue();
            assertThat(replay.paymentId()).isEqualTo(first.paymentId());
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("647.50");
            assertThat(h.walletService.getLedger(customer.getUserId()).stream()
                    .filter(e -> "HOLD".equals(e.getMovementType())).count()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("TC-77 | AMB-05 | same Idempotency-Key with different payload returns 409 IDEMPOTENCY_CONFLICT")
    void tc77_sameKeyWithADifferentAmount() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final String token = h.tokenFor(customer);
            final MockMvc mvc = h.mockMvc();

            final BillInquiryResult q1 = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("350.00")));
            final BillInquiryResult q2 = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("360.00")));

            mvc.perform(PayLinkTestHarness.authedPost("/api/payments", token,
                            "{\"inquiry_id\":\"" + q1.inquiryId() + "\",\"expected_total\":" + q1.totalAmount() + "}")
                            .header("Idempotency-Key", "K-CONFLICT"))
                    .andExpect(status().isCreated());

            mvc.perform(PayLinkTestHarness.authedPost("/api/payments", token,
                            "{\"inquiry_id\":\"" + q2.inquiryId() + "\",\"expected_total\":" + q2.totalAmount() + "}")
                            .header("Idempotency-Key", "K-CONFLICT"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

            assertThat(h.paymentRepository.allPayments()).hasSize(1);
        }
    }

    @Test
    @DisplayName("TC-78 | AMB-05 | same Idempotency-Key used by two customers creates two separate payments")
    void tc78_sameKeyUsedByTwoCustomers() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var custA = h.createVerifiedCustomerWithBalance("01011111111", "Pass@123", "1000.00");
            final var custB = h.createVerifiedCustomerWithBalance("01022222222", "Pass@123", "1000.00");

            final BillInquiryResult qa = h.billInquiryService.inquire(new BillInquiryCommand(
                    custA.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-A",
                    Map.of("meterNumber", "MTR-A"), null));
            final BillInquiryResult qb = h.billInquiryService.inquire(new BillInquiryCommand(
                    custB.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-B",
                    Map.of("meterNumber", "MTR-B"), null));

            final PaymentResult resA = h.paymentProcessingService.pay(new PayBillCommand(
                    custA.getUserId(), null, qa.inquiryId(), qa.totalAmount(), "SHARED-KEY"));
            final PaymentResult resB = h.paymentProcessingService.pay(new PayBillCommand(
                    custB.getUserId(), null, qb.inquiryId(), qb.totalAmount(), "SHARED-KEY"));

            assertThat(resA.paymentId()).isNotEqualTo(resB.paymentId());
            assertThat(h.paymentRepository.allPayments()).hasSize(2);
        }
    }

    @Test
    @DisplayName("TC-79 | FR-10 | same biller data with a new Idempotency-Key creates a second payment")
    void tc79_sameDataWithANewKey() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult q1 = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-79",
                    Map.of("meterNumber", "MTR-79"), null));
            final BillInquiryResult q2 = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-79",
                    Map.of("meterNumber", "MTR-79"), null));

            final PaymentResult p1 = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, q1.inquiryId(), q1.totalAmount(), "K1"));
            final PaymentResult p2 = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, q2.inquiryId(), q2.totalAmount(), "K2"));

            assertThat(p1.paymentId()).isNotEqualTo(p2.paymentId());
            assertThat(p1.status()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(p2.status()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(h.paymentRepository.allPayments()).hasSize(2);
        }
    }

    @Test
    @DisplayName("TC-80 | HC-1, FR-10 | simultaneous requests with same Idempotency-Key create exactly one payment")
    void tc80_twoSimultaneousRequestsWithTheSame() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-80",
                    Map.of("meterNumber", "MTR-80"), null));
            final PayBillCommand cmd = new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "K-RACE");

            final CountDownLatch latch = new CountDownLatch(1);
            final ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                final CompletableFuture<PaymentResult> f1 = CompletableFuture.supplyAsync(() -> {
                    await(latch);
                    return h.paymentProcessingService.pay(cmd);
                }, pool);
                final CompletableFuture<PaymentResult> f2 = CompletableFuture.supplyAsync(() -> {
                    await(latch);
                    return h.paymentProcessingService.pay(cmd);
                }, pool);
                latch.countDown();
                final PaymentResult r1 = f1.get(10, TimeUnit.SECONDS);
                final PaymentResult r2 = f2.get(10, TimeUnit.SECONDS);

                assertThat(r1.paymentId()).isEqualTo(r2.paymentId());
                assertThat(h.paymentRepository.allPayments()).hasSize(1);
                assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                        .isEqualByComparingTo("647.50");
            } finally {
                pool.shutdownNow();
            }
        }
    }

    private static void await(final CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
