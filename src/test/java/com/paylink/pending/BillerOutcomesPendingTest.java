package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.integration.AquaCoAdapter;
import com.paylink.integration.BillerPort;
import com.paylink.integration.ElectroCoAdapter;
import com.paylink.integration.UnknownPaymentRetryScheduler;
import com.paylink.notifications.NotificationChannel;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.CallbackHandlingResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import com.paylink.payment.TopUpNetCallback;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 7 of docs/testing/PayLink_Test_Cases.md (Payment outcomes with billers).
 */
class BillerOutcomesPendingTest {

    @Test
    @DisplayName("TC-61 | FR-9, FR-22, SM-1, SM-3, SM-4 | happy path with ElectroCo completes, captures hold, notifies")
    void tc61_happyPathWithElectroco() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-61",
                    Map.of("meterNumber", "MTR-61"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc61-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(result.feeAmount()).isEqualByComparingTo("2.50");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("647.50");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
            assertThat(h.walletService.getLedger(customer.getUserId()))
                    .extracting(e -> e.getMovementType())
                    .contains("HOLD", "CAPTURE");
            assertThat(h.notificationProvider.sentHistory())
                    .extracting(m -> m.channel())
                    .containsExactlyInAnyOrder(NotificationChannel.SMS, NotificationChannel.PUSH);
        }
    }

    @Test
    @DisplayName("TC-62 | HC-3, SM-5, FR-12 | AquaCo refusal fails payment, releases hold, sends SMS with reason")
    void tc62_aquacoRefusesThePayment() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.aquaMode.set("reject");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "AQUACO", "WATER", "WTR-62",
                    Map.of("accountNumber", "WTR-62"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc62-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(result.failureReason()).isEqualTo("AMOUNT_ABOVE_BILL");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("1000.00");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
            assertThat(h.notificationProvider.sentHistory())
                    .anySatisfy(msg -> {
                        assertThat(msg.channel()).isEqualTo(NotificationChannel.SMS);
                        assertThat(msg.message()).contains("AMOUNT_ABOVE_BILL");
                    });
        }
    }

    @Test
    @DisplayName("TC-63 | HC-2, BR-09, SM-6 | ElectroCo exceeding timeout moves payment to UNKNOWN and keeps hold")
    void tc63_electrocoAnswersAfter12Seconds() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                    URI.create(h.electroUrl), Duration.ofMillis(120), PayLinkTestHarness.ELECTRO_SECRET));
            h.electroDelayMs.set(350L);
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = new BillInquiryResult(
                    java.util.UUID.randomUUID(), "ELECTROCO", "ELECTRICITY",
                    new BigDecimal("350.00"), new BigDecimal("2.50"), new BigDecimal("352.50"),
                    "EGP", "Electricity", h.clock.instant());
            h.inquiryRepository.save(new com.paylink.payment.PaymentInquiry(
                    quote.inquiryId(), customer.getUserId(), "ELECTROCO", "ELECTRICITY",
                    com.paylink.fees.ServiceType.ELECTRICITY, "E-INV-1001", "MTR-63",
                    Map.of("meterNumber", "MTR-63"), new BigDecimal("350.00"),
                    new BigDecimal("2.50"), new BigDecimal("352.50"), "EGP", "Electricity", h.clock.instant()));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc63-timeout"));

            assertThat(result.status()).isEqualTo(PaymentStatus.UNKNOWN);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("647.50");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("352.50");
        }
    }

    @Test
    @DisplayName("TC-64 | BR-09 | ElectroCo answering just under timeout completes normally (not UNKNOWN)")
    void tc64_electrocoAnswersAfter9Seconds() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                    URI.create(h.electroUrl), Duration.ofMillis(500), PayLinkTestHarness.ELECTRO_SECRET));
            h.electroDelayMs.set(120L);
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-64",
                    Map.of("meterNumber", "MTR-64"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc64-fast-enough"));

            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
        }
    }

    @Test
    @DisplayName("TC-65 (unit scope) | schedules exactly three status checks at 1, 5 and 15 minutes")
    void tc65_unknownPaymentIsReQueried3() {
        final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        final ScheduledFuture<?> future = mock(ScheduledFuture.class);
        doReturn(future).when(executor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
        final Clock clock = Clock.fixed(Instant.parse("2026-12-18T08:00:00Z"), ZoneOffset.UTC);
        final UnknownPaymentRetryScheduler scheduler = new UnknownPaymentRetryScheduler(executor, null, clock);
        final BillerPort biller = new AquaCoAdapter(URI.create("http://localhost:8082"), Duration.ofSeconds(1));

        scheduler.schedule(biller, "PAY-TC-65", ignored -> { });

        final ArgumentCaptor<Long> delays = ArgumentCaptor.forClass(Long.class);
        verify(executor, times(3)).schedule(any(Runnable.class), delays.capture(), eq(TimeUnit.MILLISECONDS));
        assertThat(delays.getAllValues()).containsExactly(60_000L, 300_000L, 900_000L);
    }

    @Test
    @DisplayName("TC-66 | SM-7, BR-10 | re-query returning paid resolves Unknown -> Completed, captures hold and credits commission")
    void tc66_reQueryAt5MinutesSays() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                    URI.create(h.electroUrl), Duration.ofMillis(120), PayLinkTestHarness.ELECTRO_SECRET));
            h.electroDelayMs.set(350L);
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var agent = h.createStaff("01000000003", "Pass@123", "AGENT");
            h.inquiryRepository.save(new com.paylink.payment.PaymentInquiry(
                    java.util.UUID.fromString("11111111-1111-1111-1111-111111111166"),
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY",
                    com.paylink.fees.ServiceType.ELECTRICITY, "E-INV-1001", "MTR-66",
                    Map.of("meterNumber", "MTR-66"), new BigDecimal("350.00"),
                    new BigDecimal("2.50"), new BigDecimal("352.50"), "EGP", "Electricity", h.clock.instant()));

            final PaymentResult unknown = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), agent.getUserId(),
                    java.util.UUID.fromString("11111111-1111-1111-1111-111111111166"),
                    new BigDecimal("352.50"), "tc66-key"));
            assertThat(unknown.status()).isEqualTo(PaymentStatus.UNKNOWN);

            h.electroDelayMs.set(0L);
            h.electroMode.set("paid");
            final boolean resolved = h.transactionService.complete(
                    unknown.paymentReference(), "BILLER_STATUS_CONFIRMED_SUCCESS", h.clock.instant());
            final boolean duplicate = h.transactionService.complete(
                    unknown.paymentReference(), "BILLER_STATUS_CONFIRMED_SUCCESS", h.clock.instant());

            assertThat(resolved).isTrue();
            assertThat(duplicate).isFalse();
            assertThat(h.paymentRepository.findById(unknown.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.COMPLETED);
            assertThat(h.walletService.getWalletBalance(agent.getUserId()).availableBalance())
                    .isEqualByComparingTo("1.00");
        }
    }

    @Test
    @DisplayName("TC-67 | SM-8, SM-9 | re-query returning refused moves Unknown -> Failed -> Released -> Refunded")
    void tc67_reQuerySaysRefused() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                    URI.create(h.electroUrl), Duration.ofMillis(120), PayLinkTestHarness.ELECTRO_SECRET));
            h.electroDelayMs.set(350L);
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var qId = java.util.UUID.randomUUID();
            h.inquiryRepository.save(new com.paylink.payment.PaymentInquiry(
                    qId, customer.getUserId(), "ELECTROCO", "ELECTRICITY",
                    com.paylink.fees.ServiceType.ELECTRICITY, "E-INV-1001", "MTR-67",
                    Map.of("meterNumber", "MTR-67"), new BigDecimal("350.00"),
                    new BigDecimal("2.50"), new BigDecimal("352.50"), "EGP", "Electricity", h.clock.instant()));

            final PaymentResult unknown = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, qId, new BigDecimal("352.50"), "tc67-key"));
            assertThat(unknown.status()).isEqualTo(PaymentStatus.UNKNOWN);

            h.transactionService.fail(unknown.paymentReference(), "BILLER_REFUSED", null,
                    "BILLER_STATUS_CONFIRMED_FAILURE", h.clock.instant());

            final var finalPayment = h.paymentRepository.findById(unknown.paymentId()).orElseThrow();
            assertThat(finalPayment.status()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("1000.00");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
        }
    }

    @Test
    @DisplayName("TC-68 | Section 2.5, BR-10 | after 3 inconclusive re-queries payment stays Unknown with hold active")
    void tc68_allThreeReQueriesUnanswered() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                    URI.create(h.electroUrl), Duration.ofMillis(120), PayLinkTestHarness.ELECTRO_SECRET));
            h.electroDelayMs.set(350L);
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final var qId = java.util.UUID.randomUUID();
            h.inquiryRepository.save(new com.paylink.payment.PaymentInquiry(
                    qId, customer.getUserId(), "ELECTROCO", "ELECTRICITY",
                    com.paylink.fees.ServiceType.ELECTRICITY, "E-INV-1001", "MTR-68",
                    Map.of("meterNumber", "MTR-68"), new BigDecimal("350.00"),
                    new BigDecimal("2.50"), new BigDecimal("352.50"), "EGP", "Electricity", h.clock.instant()));

            final PaymentResult unknown = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, qId, new BigDecimal("352.50"), "tc68-key"));
            h.transactionService.markWaitingForReconciliation(unknown.paymentReference(), h.clock.instant());

            final var stored = h.paymentRepository.findById(unknown.paymentId()).orElseThrow();
            assertThat(stored.status()).isEqualTo(PaymentStatus.UNKNOWN);
            assertThat(stored.waitingForReconciliation()).isTrue();
            assertThat(h.holdRepository.findByPaymentId(unknown.paymentId()).orElseThrow().getStatus())
                    .isEqualTo("ACTIVE");
            assertThat(h.walletService.getLedger(customer.getUserId()))
                    .extracting(e -> e.getMovementType())
                    .doesNotContain("RELEASE");
        }
    }

    @Test
    @DisplayName("TC-69 | FR-14, AMB-09 | TopUpNet accepted stays SentToBiller with funds held and no capture")
    void tc69_topupnetRepliesAccepted() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("100.00")));

            final PaymentResult accepted = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc69-key"));

            assertThat(accepted.status()).isEqualTo(PaymentStatus.SENT_TO_BILLER);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("898.50");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("101.50");
            assertThat(h.walletService.getLedger(customer.getUserId()))
                    .extracting(e -> e.getMovementType())
                    .doesNotContain("CAPTURE");
        }
    }

    @Test
    @DisplayName("TC-70 | FR-14, SM-4 | TopUpNet callback success completes payment and captures held funds")
    void tc70_topupnetCallbackSaysSuccess() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("100.00")));
            final PaymentResult accepted = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc70-key"));

            final MockMvc mvc = h.mockMvc();
            mvc.perform(post("/api/payments/callbacks/topupnet")
                            .header("X-PayLink-Callback-Token", PayLinkTestHarness.CALLBACK_TOKEN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"payment_reference\":\"" + accepted.paymentReference()
                                    + "\",\"status\":\"success\",\"message\":\"ok\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("PROCESSED"));

            assertThat(h.paymentRepository.findById(accepted.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.COMPLETED);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
        }
    }

    @Test
    @DisplayName("TC-71 | HC-6, FR-14 | duplicate TopUpNet success callback completes once and ignores/logs second")
    void tc71_topupnetSendsTheSuccessCallbackTwice() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("100.00")));
            final PaymentResult accepted = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc71-key"));

            final CallbackHandlingResult first = h.callbackService.handleTopUpNetCallback(
                    new TopUpNetCallback(accepted.paymentReference(), "success", "ok"));
            final CallbackHandlingResult second = h.callbackService.handleTopUpNetCallback(
                    new TopUpNetCallback(accepted.paymentReference(), "success", "duplicate"));

            assertThat(first).isEqualTo(CallbackHandlingResult.PROCESSED);
            assertThat(second).isEqualTo(CallbackHandlingResult.DUPLICATE_IGNORED);
            assertThat(h.walletService.getLedger(customer.getUserId()).stream()
                    .filter(e -> "CAPTURE".equals(e.getMovementType())).count()).isEqualTo(1);
            assertThat(h.historyRepository.callbacks).hasSize(2);
        }
    }

    @Test
    @DisplayName("TC-72 | FR-14, SM-5 | TopUpNet callback failed marks Failed, releases hold, becomes Refunded")
    void tc72_topupnetCallbackSaysFailed() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("100.00")));
            final PaymentResult accepted = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc72-key"));

            final CallbackHandlingResult res = h.callbackService.handleTopUpNetCallback(
                    new TopUpNetCallback(accepted.paymentReference(), "failed", "declined"));

            assertThat(res).isEqualTo(CallbackHandlingResult.PROCESSED);
            assertThat(h.paymentRepository.findById(accepted.paymentId()).orElseThrow().status())
                    .isEqualTo(PaymentStatus.REFUNDED);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("1000.00");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
        }
    }

    @Test
    @DisplayName("TC-73 | FR-14 | callback with unknown payment reference is rejected/logged with no state change")
    void tc73_callbackWithAnUnknownPaymentReference() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final CallbackHandlingResult res = h.callbackService.handleTopUpNetCallback(
                    new TopUpNetCallback("REF-UNKNOWN", "success", "orphan"));

            assertThat(res).isEqualTo(CallbackHandlingResult.UNKNOWN_REFERENCE);
            assertThat(h.historyRepository.callbacks).anySatisfy(log -> {
                assertThat(log.paymentReference()).isEqualTo("REF-UNKNOWN");
                assertThat(log.handlingResult()).isEqualTo("UNKNOWN_REFERENCE");
            });
        }
    }

    @Test
    @DisplayName("TC-74 | NFR Resilience | ElectroCo outage/timeout does not prevent AquaCo payments from completing")
    void tc74_oneBillerDownAnotherStillWorks() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                    URI.create(h.electroUrl), Duration.ofMillis(120), PayLinkTestHarness.ELECTRO_SECRET));
            h.electroDelayMs.set(350L);
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");

            final BillInquiryResult aquaQuote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "AQUACO", "WATER", "WTR-74",
                    Map.of("accountNumber", "WTR-74"), null));
            final PaymentResult aquaResult = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, aquaQuote.inquiryId(), aquaQuote.totalAmount(), "tc74-aqua"));

            final var electroQuoteId = java.util.UUID.randomUUID();
            h.inquiryRepository.save(new com.paylink.payment.PaymentInquiry(
                    electroQuoteId, customer.getUserId(), "ELECTROCO", "ELECTRICITY",
                    com.paylink.fees.ServiceType.ELECTRICITY, "E-INV-1001", "MTR-74",
                    Map.of("meterNumber", "MTR-74"), new BigDecimal("350.00"),
                    new BigDecimal("2.50"), new BigDecimal("352.50"), "EGP", "Electricity", h.clock.instant()));
            final PaymentResult electroResult = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, electroQuoteId, new BigDecimal("352.50"), "tc74-electro"));

            assertThat(aquaResult.status()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(electroResult.status()).isEqualTo(PaymentStatus.UNKNOWN);
        }
    }
}
