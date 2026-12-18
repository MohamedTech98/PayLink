package com.paylink.payment.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.paylink.accounts.AccountService;
import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerDefinition;
import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
import com.paylink.fees.AgentWalletCreditPort;
import com.paylink.fees.FeeCalculator;
import com.paylink.fees.ServiceType;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.BillInquiryService;
import com.paylink.payment.CallbackHandlingResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentProcessingService;
import com.paylink.payment.PaymentHistoryView;
import com.paylink.payment.PaymentSupportService;
import com.paylink.payment.InquiryRequestBody;
import com.paylink.payment.PaymentRequestException;
import com.paylink.payment.PaymentResolutionService;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import com.paylink.payment.TopUpNetCallbackController;
import com.paylink.wallet.WalletBalanceSnapshot;
import com.paylink.wallet.WalletService;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Opt-in integration tests against the SQL Server and real HTTP mock billers from Compose.
 * Start the integration stack first, then run: mvn -Pdocker-it verify.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("sqlserver-it")
class PayLinkSqlServerPaymentIT {

    @Autowired
    private AccountService accounts;

    @Autowired
    private WalletService wallets;

    @Autowired
    private UserRepository users;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private BillInquiryService inquiries;

    @Autowired
    private BillerCatalogService catalog;

    @Autowired
    private PaymentProcessingService payments;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private PaymentSupportService paymentSupport;

    @Autowired
    private PaymentResolutionService paymentResolutions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private FeeCalculator feeCalculator;

    @Autowired
    private AgentWalletCreditPort agentWalletCredit;

    @Autowired
    private TestRestTemplate http;

    private UserEntity customer;
    private java.util.List<UUID> disabledPromotions = java.util.List.of();

    @DynamicPropertySource
    static void databaseAndBillerProperties(final DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> envOr(
                "PAYLINK_IT_JDBC_URL",
                "jdbc:sqlserver://localhost:1433;databaseName=paylink;encrypt=true;trustServerCertificate=true"));
        registry.add("spring.datasource.username", () -> envOr("DB_USERNAME", "sa"));
        registry.add("spring.datasource.password", () -> requiredEnv("DB_SA_PASSWORD"));
        registry.add("spring.datasource.driver-class-name", () -> "com.microsoft.sqlserver.jdbc.SQLServerDriver");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("paylink.billers.electroco.url", () -> "http://localhost:8081");
        registry.add("paylink.billers.aquaco.url", () -> "http://localhost:8082");
        registry.add("paylink.billers.topupnet.url", () -> "http://localhost:8083");
        registry.add("paylink.biller.timeout-seconds", () -> "15");
        registry.add("ELECTROCO_SIGNING_SECRET", () -> envOr(
                "ELECTROCO_SIGNING_SECRET", "paylink-local-integration-signing-secret"));
        registry.add("TOPUPNET_CALLBACK_TOKEN", () -> envOr(
                "TOPUPNET_CALLBACK_TOKEN", "paylink-local-integration-callback-token"));
        registry.add("paylink.payment.topupnet-callback-url", () -> "http://127.0.0.1:9/callback-not-used");
    }

    @BeforeEach
    void prepareDeterministicCatalogAndFundedCustomer() {
        disabledPromotions = jdbc.query("""
                SELECT p.promotion_id
                FROM paylink.promotions p
                JOIN paylink.billers b ON b.biller_id = p.biller_id
                WHERE b.biller_code = 'ELECTROCO' AND p.status = 'ACTIVE'
                """, (rs, rowNum) -> rs.getObject(1, UUID.class));
        disabledPromotions.forEach(promotionId -> jdbc.update(
                "UPDATE paylink.promotions SET status = 'INACTIVE' WHERE promotion_id = ?", promotionId));
        final String suffix = UUID.randomUUID().toString().replace("-", "");
        final String phone = String.format("010%08d", ThreadLocalRandom.current().nextInt(100_000_000));
        customer = accounts.registerCustomer("SQL Server Integration Customer",
                phone, null, "integration-test-password-hash");
        wallets.topUp(customer.getUserId(), new BigDecimal("1000.00"), "SIMULATED_CARD",
                "IT-TOPUP-" + suffix, null);
    }

    @AfterEach
    void restoreActivePromotions() {
        disabledPromotions.forEach(promotionId -> jdbc.update(
                "UPDATE paylink.promotions SET status = 'ACTIVE' WHERE promotion_id = ?", promotionId));
    }

    @Test
    void catalogRouteIsAvailableAndPaymentRouteFailsClosedWithoutAuthentication() {
        final ResponseEntity<String> catalogResponse = http.getForEntity(
                "/api/catalog/billers", String.class);
        assertThat(catalogResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(catalogResponse.getBody()).contains("ELECTROCO", "AQUACO", "TOPUPNET");

        final String meterNumber = "IT-UNAUTH-METER-" + UUID.randomUUID();
        final InquiryRequestBody request = new InquiryRequestBody("ELECTROCO", "ELECTRICITY",
                meterNumber, Map.of("meterNumber", meterNumber), null, null, null);
        final ResponseEntity<String> paymentResponse = http.postForEntity(
                "/api/payments/inquiries", request, String.class);
        assertThat(paymentResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void databaseCatalogStatusChangesPersistAndDoNotHideAnActiveBillerWithoutServices() {
        catalog.setServiceActive("AQUACO", "WATER", false);
        try {
            assertThat(catalog.listActiveBillers()).extracting(BillerDefinition::code).contains("AQUACO");
            assertThat(catalog.listActiveServices("AQUACO")).isEmpty();
            assertThatThrownBy(() -> catalog.requireActiveService("AQUACO", "WATER"))
                    .isInstanceOf(IllegalArgumentException.class);
        } finally {
            catalog.setServiceActive("AQUACO", "WATER", true);
        }

        catalog.setBillerActive("AQUACO", false);
        try {
            assertThat(catalog.listActiveBillers()).extracting(BillerDefinition::code).doesNotContain("AQUACO");
        } finally {
            catalog.setBillerActive("AQUACO", true);
        }
    }

    @Test
    void databasePromotionWaivesTheFeeOnlyDuringItsActiveDateRange() {
        final UUID billerId = jdbc.queryForObject(
                "SELECT biller_id FROM paylink.billers WHERE biller_code = 'ELECTROCO'", UUID.class);
        final UUID promotionId = UUID.randomUUID();
        final String promotionCode = "IT-PROMO-" + UUID.randomUUID();
        final LocalDate today = LocalDate.now(ZoneId.of("Africa/Cairo"));
        jdbc.update("""
                INSERT INTO paylink.promotions
                    (promotion_id, biller_id, promotion_code, promotion_name, start_at, end_at,
                     status, created_at, updated_at)
                VALUES (?, ?, ?, 'Integration Test Promotion', ?, ?, 'ACTIVE', SYSUTCDATETIME(), NULL)
                """, promotionId, billerId, promotionCode,
                java.sql.Timestamp.valueOf(today.minusDays(1).atStartOfDay()),
                java.sql.Timestamp.valueOf(today.plusDays(1).atTime(23, 59, 59)));
        try {
            assertThat(feeCalculator.feeFor(ServiceType.ELECTRICITY, "ELECTROCO",
                    new BigDecimal("100.00"), today)).isEqualByComparingTo("0.00");
            jdbc.update("UPDATE paylink.promotions SET status = 'INACTIVE' WHERE promotion_id = ?", promotionId);
            assertThat(feeCalculator.feeFor(ServiceType.ELECTRICITY, "ELECTROCO",
                    new BigDecimal("100.00"), today)).isEqualByComparingTo("2.50");
        } finally {
            jdbc.update("DELETE FROM paylink.promotions WHERE promotion_id = ?", promotionId);
        }
    }

    @Test
    void databaseFeePolicyChangesAffectTheNextCalculationWithoutRestart() {
        final BigDecimal originalFee = jdbc.queryForObject("""
                SELECT fp.fixed_amount
                FROM paylink.fee_policies fp
                JOIN paylink.services s ON s.fee_policy_id = fp.fee_policy_id
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE b.biller_code = 'ELECTROCO' AND s.service_type = 'ELECTRICITY'
                """, BigDecimal.class);
        try {
            jdbc.update("""
                    UPDATE fp SET fixed_amount = 3.75
                    FROM paylink.fee_policies fp
                    JOIN paylink.services s ON s.fee_policy_id = fp.fee_policy_id
                    JOIN paylink.billers b ON b.biller_id = s.biller_id
                    WHERE b.biller_code = 'ELECTROCO' AND s.service_type = 'ELECTRICITY'
                    """);
            assertThat(feeCalculator.feeFor(ServiceType.ELECTRICITY, "ELECTROCO",
                    new BigDecimal("100.00"), LocalDate.now(ZoneId.of("Africa/Cairo"))))
                    .isEqualByComparingTo("3.75");
        } finally {
            jdbc.update("""
                    UPDATE fp SET fixed_amount = ?
                    FROM paylink.fee_policies fp
                    JOIN paylink.services s ON s.fee_policy_id = fp.fee_policy_id
                    JOIN paylink.billers b ON b.biller_id = s.biller_id
                    WHERE b.biller_code = 'ELECTROCO' AND s.service_type = 'ELECTRICITY'
                    """, originalFee);
        }
    }


    @Test
    void concurrentDuplicateIdempotencyRequestsCreateOnePaymentAndCallBillerOnce() throws Exception {
        final String meterNumber = "IT-CONCURRENT-METER-" + UUID.randomUUID();
        final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "ELECTROCO", "ELECTRICITY", meterNumber,
                Map.of("meterNumber", meterNumber), null));
        final PayBillCommand command = new PayBillCommand(customer.getUserId(), null,
                quote.inquiryId(), quote.totalAmount(), "it-concurrent-" + UUID.randomUUID());
        final CountDownLatch start = new CountDownLatch(1);
        final ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            final CompletableFuture<PaymentResult> first = CompletableFuture.supplyAsync(
                    () -> awaitAndPay(start, command), executor);
            final CompletableFuture<PaymentResult> second = CompletableFuture.supplyAsync(
                    () -> awaitAndPay(start, command), executor);
            start.countDown();
            final PaymentResult firstResult = first.get(30, TimeUnit.SECONDS);
            final PaymentResult secondResult = second.get(30, TimeUnit.SECONDS);

            assertThat(firstResult.paymentId()).isEqualTo(secondResult.paymentId());
            final PaymentResult stored = PaymentResult.from(
                    paymentRepository.findById(firstResult.paymentId()).orElseThrow(), false);
            assertThat(stored.status()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(count("SELECT COUNT(*) FROM paylink.payments WHERE payment_id = ?",
                    stored.paymentId())).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM paylink.idempotency_keys WHERE payment_id = ?",
                    stored.paymentId())).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM paylink.biller_exchanges WHERE payment_id = ? AND operation = 'PAY'",
                    stored.paymentId())).isEqualTo(1);
            assertThat(wallets.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("647.50");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void callbackAndIdempotencyRetentionPoliciesApplyToNewPayments() {
        final String previousCallbackWait = readConfig("topupnet.callback_wait_minutes");
        final String previousRetention = readConfig("idempotency.retention_hours");
        upsertSystemConfig("topupnet.callback_wait_minutes", "7");
        upsertSystemConfig("idempotency.retention_hours", "2");
        try {
            final String mobileNumber = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
            final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", mobileNumber,
                    Map.of("mobileNumber", mobileNumber), new BigDecimal("100.00")));
            final PayBillCommand command = new PayBillCommand(customer.getUserId(), null,
                    quote.inquiryId(), quote.totalAmount(), "it-dynamic-policy-" + UUID.randomUUID());
            final PaymentResult result = payments.pay(command);

            assertThat(result.status()).isEqualTo(PaymentStatus.SENT_TO_BILLER);
            final Integer callbackWaitSeconds = jdbc.queryForObject(
                    "SELECT DATEDIFF(SECOND, updated_at, callback_deadline) FROM paylink.payments WHERE payment_id = ?",
                    Integer.class, result.paymentId());
            final Integer idempotencyRetentionSeconds = jdbc.queryForObject("""
                    SELECT DATEDIFF(SECOND, created_at, expires_at)
                    FROM paylink.idempotency_keys WHERE payment_id = ?
                    """, Integer.class, result.paymentId());
            assertThat(callbackWaitSeconds).isBetween(7 * 60 - 1, 7 * 60);
            assertThat(idempotencyRetentionSeconds).isBetween(2 * 60 * 60 - 2, 2 * 60 * 60);
        } finally {
            restoreConfig("topupnet.callback_wait_minutes", previousCallbackWait);
            restoreConfig("idempotency.retention_hours", previousRetention);
        }
    }

    @Test
    void electroCoPaymentPersistsPaymentAndReplaysWithoutAnotherBillerPayment() {
        final String meterNumber = "IT-METER-" + UUID.randomUUID();
        final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "ELECTROCO", "ELECTRICITY", meterNumber,
                Map.of("meterNumber", meterNumber), null));

        assertThat(quote.billAmount()).isEqualByComparingTo("350.00");
        assertThat(quote.feeAmount()).isEqualByComparingTo("2.50");
        assertThat(quote.totalAmount()).isEqualByComparingTo("352.50");

        final PayBillCommand command = new PayBillCommand(customer.getUserId(), null,
                quote.inquiryId(), quote.totalAmount(), "it-electro-" + UUID.randomUUID());
        final PaymentResult first = payments.pay(command);

        assertThat(first.status()).isEqualTo(PaymentStatus.COMPLETED);
        final PaymentResult replay = payments.pay(command);
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.status()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(replay.paymentId()).isEqualTo(first.paymentId());

        final WalletBalanceSnapshot balance = wallets.getWalletBalance(customer.getUserId());
        assertThat(balance.availableBalance()).isEqualByComparingTo("647.50");
        assertThat(balance.heldBalance()).isEqualByComparingTo("0.00");
        assertThat(paymentRepository.findById(first.paymentId()).orElseThrow().stateHistory())
                .extracting(entry -> entry.toStatus())
                .containsExactly(PaymentStatus.INITIATED, PaymentStatus.FUNDS_HELD,
                        PaymentStatus.SENT_TO_BILLER, PaymentStatus.COMPLETED);

        final PaymentHistoryView supportHistory = paymentSupport.findByPaymentReference(first.paymentReference());
        assertThat(supportHistory.payment().status()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(supportHistory.stateHistory()).hasSize(4);
        assertThat(supportHistory.billerExchanges()).extracting(record -> record.operation())
                .containsExactlyInAnyOrder("INQUIRE", "PAY");
        assertThat(supportHistory.ledgerEntries()).extracting(entry -> entry.movementType())
                .contains("HOLD", "CAPTURE");
        assertThat(supportHistory.timeline()).isNotEmpty();

        assertThat(count("SELECT COUNT(*) FROM paylink.idempotency_keys WHERE payment_id = ?", first.paymentId()))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM paylink.biller_exchanges WHERE payment_id = ? AND operation = 'PAY'",
                first.paymentId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM paylink.biller_exchanges WHERE inquiry_id = ? AND operation = 'INQUIRE'",
                quote.inquiryId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM paylink.payment_state_history WHERE payment_id = ?",
                first.paymentId())).isEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM paylink.holds WHERE payment_id = ? AND status = 'CAPTURED'",
                first.paymentId())).isEqualTo(1);
    }

    @Test
    void aquaCoSoapPaymentPersistsTheSuccessfulWaterPayment() {
        final String accountNumber = "IT-WATER-ACCOUNT-" + UUID.randomUUID();
        final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "AQUACO", "WATER", accountNumber,
                Map.of("accountNumber", accountNumber), null));

        assertThat(quote.billAmount()).isEqualByComparingTo("120.00");
        assertThat(quote.feeAmount()).isEqualByComparingTo("2.50");
        assertThat(quote.totalAmount()).isEqualByComparingTo("122.50");

        final PayBillCommand command = new PayBillCommand(customer.getUserId(), null,
                quote.inquiryId(), quote.totalAmount(), "it-aquaco-" + UUID.randomUUID());
        final PaymentResult completed = payments.pay(command);

        assertThat(completed.status()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(wallets.getWalletBalance(customer.getUserId()).availableBalance())
                .isEqualByComparingTo("877.50");
        assertThat(count("SELECT COUNT(*) FROM paylink.biller_exchanges WHERE inquiry_id = ? AND operation = 'INQUIRE'",
                quote.inquiryId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM paylink.biller_exchanges WHERE payment_id = ? AND operation = 'PAY'",
                completed.paymentId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM paylink.holds WHERE payment_id = ? AND status = 'CAPTURED'",
                completed.paymentId())).isEqualTo(1);
    }

    @Test
    void reusingAnIdempotencyKeyWithAnotherInquiryIsRejectedWithoutAnotherBillerCall() {
        final String firstMeter = "IT-IDEM-FIRST-" + UUID.randomUUID();
        final BillInquiryResult firstQuote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "ELECTROCO", "ELECTRICITY", firstMeter,
                Map.of("meterNumber", firstMeter), null));
        final String key = "it-idem-conflict-" + UUID.randomUUID();
        final PaymentResult first = payments.pay(new PayBillCommand(customer.getUserId(), null,
                firstQuote.inquiryId(), firstQuote.totalAmount(), key));
        assertThat(first.status()).isEqualTo(PaymentStatus.COMPLETED);

        final String secondMeter = "IT-IDEM-SECOND-" + UUID.randomUUID();
        final BillInquiryResult secondQuote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "ELECTROCO", "ELECTRICITY", secondMeter,
                Map.of("meterNumber", secondMeter), null));
        assertThatThrownBy(() -> payments.pay(new PayBillCommand(customer.getUserId(), null,
                secondQuote.inquiryId(), secondQuote.totalAmount(), key)))
                .isInstanceOfSatisfying(PaymentRequestException.class,
                        exception -> assertThat(exception.code()).isEqualTo("IDEMPOTENCY_CONFLICT"));

        assertThat(count("SELECT COUNT(*) FROM paylink.payments WHERE customer_id = ? AND idempotency_key = ?",
                customer.getUserId(), key)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM paylink.biller_exchanges WHERE payment_id = ? AND operation = 'PAY'",
                first.paymentId())).isEqualTo(1);
    }

    @Test
    void topUpNetAcceptedPaymentCompletesFromCallbackAndRefreshesIdempotentReplay() {
        final String mobileNumber = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "TOPUPNET", "MOBILE", mobileNumber,
                Map.of("mobileNumber", mobileNumber), new BigDecimal("100.00")));

        assertThat(quote.billAmount()).isEqualByComparingTo("100.00");
        assertThat(quote.feeAmount()).isEqualByComparingTo("1.50");

        final PayBillCommand command = new PayBillCommand(customer.getUserId(), null,
                quote.inquiryId(), quote.totalAmount(), "it-topupnet-" + UUID.randomUUID());
        final PaymentResult accepted = payments.pay(command);
        assertThat(accepted.status()).isEqualTo(PaymentStatus.SENT_TO_BILLER);

        final ResponseEntity<TopUpNetCallbackController.MapResponse> unauthorized = sendCallback(
                accepted.paymentReference(), "success", "wrong-token");
        assertThat(unauthorized.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(count("SELECT COUNT(*) FROM paylink.callback_logs WHERE payment_reference = ?",
                accepted.paymentReference())).isZero();

        final ResponseEntity<TopUpNetCallbackController.MapResponse> callback = sendCallback(
                accepted.paymentReference(), "success", requiredEnv("TOPUPNET_CALLBACK_TOKEN"));
        assertThat(callback.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(callback.getBody()).isNotNull();
        assertThat(callback.getBody().code()).isEqualTo(CallbackHandlingResult.PROCESSED.name());

        final PaymentResult replay = payments.pay(command);
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.status()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(replay.paymentId()).isEqualTo(accepted.paymentId());

        final ResponseEntity<TopUpNetCallbackController.MapResponse> duplicate = sendCallback(
                accepted.paymentReference(), "success", requiredEnv("TOPUPNET_CALLBACK_TOKEN"));
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(duplicate.getBody()).isNotNull();
        assertThat(duplicate.getBody().code()).isEqualTo(CallbackHandlingResult.DUPLICATE_IGNORED.name());

        final WalletBalanceSnapshot balance = wallets.getWalletBalance(customer.getUserId());
        assertThat(balance.availableBalance()).isEqualByComparingTo("898.50");
        assertThat(balance.heldBalance()).isEqualByComparingTo("0.00");
        assertThat(count("SELECT COUNT(*) FROM paylink.callback_logs WHERE payment_reference = ?",
                accepted.paymentReference())).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM paylink.holds WHERE payment_id = ? AND status = 'CAPTURED'",
                accepted.paymentId())).isEqualTo(1);
    }

    @Test
    void restartRecoveryExpiresAcceptedPaymentsAndPersistsTheirRequerySchedule() throws Exception {
        final String mobileNumber = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "TOPUPNET", "MOBILE", mobileNumber,
                Map.of("mobileNumber", mobileNumber), new BigDecimal("100.00")));
        final PayBillCommand command = new PayBillCommand(customer.getUserId(), null,
                quote.inquiryId(), quote.totalAmount(), "it-restart-recovery-" + UUID.randomUUID());
        final PaymentResult accepted = payments.pay(command);
        assertThat(accepted.status()).isEqualTo(PaymentStatus.SENT_TO_BILLER);

        jdbc.update("""
                UPDATE paylink.payments
                SET callback_deadline = DATEADD(SECOND, -1, SYSUTCDATETIME())
                WHERE payment_id = ?
                """, accepted.paymentId());

        // Re-running this startup hook simulates a process restart with a persisted expired deadline.
        paymentResolutions.resumePendingPaymentsAfterRestart();
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        PaymentStatus current = PaymentStatus.SENT_TO_BILLER;
        while (System.nanoTime() < deadline && current != PaymentStatus.UNKNOWN) {
            current = paymentRepository.findById(accepted.paymentId()).orElseThrow().status();
            if (current != PaymentStatus.UNKNOWN) {
                Thread.sleep(100);
            }
        }
        assertThat(current).isEqualTo(PaymentStatus.UNKNOWN);
        assertThat(count("SELECT COUNT(*) FROM paylink.requery_tasks WHERE payment_id = ? AND status = 'SCHEDULED'",
                accepted.paymentId())).isEqualTo(3);
        assertThat(payments.pay(command).status()).isEqualTo(PaymentStatus.UNKNOWN);
    }

    @Test
    void failedTopUpNetCallbackReleasesTheHoldAndRefreshesReplay() {
        final String mobileNumber = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "TOPUPNET", "MOBILE", mobileNumber,
                Map.of("mobileNumber", mobileNumber), new BigDecimal("100.00")));
        final PayBillCommand command = new PayBillCommand(customer.getUserId(), null,
                quote.inquiryId(), quote.totalAmount(), "it-topupnet-failed-" + UUID.randomUUID());

        final PaymentResult accepted = payments.pay(command);
        assertThat(accepted.status()).isEqualTo(PaymentStatus.SENT_TO_BILLER);

        final ResponseEntity<TopUpNetCallbackController.MapResponse> callback = sendCallback(
                accepted.paymentReference(), "failed", requiredEnv("TOPUPNET_CALLBACK_TOKEN"));
        assertThat(callback.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(callback.getBody()).isNotNull();
        assertThat(callback.getBody().code()).isEqualTo(CallbackHandlingResult.PROCESSED.name());

        final PaymentResult replay = payments.pay(command);
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.status()).isEqualTo(PaymentStatus.REFUNDED);

        final WalletBalanceSnapshot balance = wallets.getWalletBalance(customer.getUserId());
        assertThat(balance.availableBalance()).isEqualByComparingTo("1000.00");
        assertThat(balance.heldBalance()).isEqualByComparingTo("0.00");
        assertThat(paymentRepository.findById(accepted.paymentId()).orElseThrow().stateHistory())
                .extracting(entry -> entry.toStatus())
                .containsExactly(PaymentStatus.INITIATED, PaymentStatus.FUNDS_HELD,
                        PaymentStatus.SENT_TO_BILLER, PaymentStatus.FAILED, PaymentStatus.REFUNDED);
        assertThat(count("SELECT COUNT(*) FROM paylink.holds WHERE payment_id = ? AND status = 'RELEASED'",
                accepted.paymentId())).isEqualTo(1);
    }

    @Test
    void agentAssistedPaymentCreditsTheAgentWalletExactlyOnce() {
        final String previousCommissionRate = readConfig("commission.agent_rate");
        upsertSystemConfig("commission.agent_rate", "0.25");
        try {
            agentAssistedPaymentCreditsTheAgentWalletExactlyOnceWithConfiguredRate();
        } finally {
            restoreConfig("commission.agent_rate", previousCommissionRate);
        }
    }

    private void agentAssistedPaymentCreditsTheAgentWalletExactlyOnceWithConfiguredRate() {
        final UUID agentId = UUID.randomUUID();
        final String suffix = UUID.randomUUID().toString().replace("-", "");
        final Instant now = Instant.now();
        users.save(new UserEntity(agentId, "SQL Server Integration Agent", "02" + suffix.substring(0, 9),
                null, "integration-test-password-hash", "AGENT", "BASIC", "ACTIVE", null, now));
        walletRepository.save(new WalletEntity(UUID.randomUUID(), agentId, "EGP", "ACTIVE", now));

        final String meterNumber = "IT-AGENT-METER-" + UUID.randomUUID();
        final BillInquiryResult quote = inquiries.inquire(new BillInquiryCommand(
                customer.getUserId(), "ELECTROCO", "ELECTRICITY", meterNumber,
                Map.of("meterNumber", meterNumber), null));
        final PayBillCommand command = new PayBillCommand(customer.getUserId(), agentId,
                quote.inquiryId(), quote.totalAmount(), "it-agent-" + UUID.randomUUID());

        final PaymentResult completed = payments.pay(command);
        assertThat(completed.status()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(wallets.getWalletBalance(agentId).availableBalance()).isEqualByComparingTo("0.63");
        assertThat(jdbc.queryForObject("SELECT amount FROM paylink.commissions WHERE payment_id = ?",
                BigDecimal.class, completed.paymentId())).isEqualByComparingTo("0.63");
        assertThat(count("SELECT COUNT(*) FROM paylink.commissions WHERE payment_id = ? AND status = 'CREDITED'",
                completed.paymentId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM paylink.ledger_entries le "
                + "JOIN paylink.commissions c ON c.commission_id = le.commission_id "
                + "WHERE c.payment_id = ? AND le.movement_type = 'COMMISSION'", completed.paymentId()))
                .isEqualTo(1);

        final PaymentResult replay = payments.pay(command);
        assertThat(replay.idempotentReplay()).isTrue();
        agentWalletCredit.creditAvailable(agentId, new BigDecimal("0.63"),
                "PAYMENT-COMMISSION-" + completed.paymentId());
        assertThat(wallets.getWalletBalance(agentId).availableBalance()).isEqualByComparingTo("0.63");
        assertThat(count("SELECT COUNT(*) FROM paylink.ledger_entries le "
                + "JOIN paylink.commissions c ON c.commission_id = le.commission_id "
                + "WHERE c.payment_id = ? AND le.movement_type = 'COMMISSION'", completed.paymentId()))
                .isEqualTo(1);
    }


    private PaymentResult awaitAndPay(final CountDownLatch start, final PayBillCommand command) {
        try {
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent payment test start signal timed out");
            }
            return payments.pay(command);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent payment test was interrupted", exception);
        }
    }

    private String readConfig(final String key) {
        final java.util.List<String> values = jdbc.query(
                "SELECT config_value FROM paylink.system_configs WHERE config_key = ?",
                (rs, rowNum) -> rs.getString(1), key);
        return values.isEmpty() ? null : values.get(0);
    }

    private void restoreConfig(final String key, final String previousValue) {
        if (previousValue == null) {
            jdbc.update("DELETE FROM paylink.system_configs WHERE config_key = ?", key);
        } else {
            upsertSystemConfig(key, previousValue);
        }
    }

    private void upsertSystemConfig(final String key, final String value) {
        final int updated = jdbc.update("""
                UPDATE paylink.system_configs
                SET config_value = ?, updated_at = SYSUTCDATETIME(), updated_by = NULL
                WHERE config_key = ?
                """, value, key);
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO paylink.system_configs (config_key, config_value, updated_at, updated_by)
                    VALUES (?, ?, SYSUTCDATETIME(), NULL)
                    """, key, value);
        }
    }

    private ResponseEntity<TopUpNetCallbackController.MapResponse> sendCallback(
            final String paymentReference, final String status, final String token) {
        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-PayLink-Callback-Token", token);
        final Map<String, String> body = Map.of(
                "payment_reference", paymentReference,
                "status", status,
                "message", "SQL Server integration callback");
        return http.postForEntity("/api/payments/callbacks/topupnet",
                new HttpEntity<>(body, headers), TopUpNetCallbackController.MapResponse.class);
    }

    private int count(final String sql, final Object... arguments) {
        final Integer value = jdbc.queryForObject(sql, Integer.class, arguments);
        return value == null ? 0 : value;
    }

    private static String requiredEnv(final String name) {
        final String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be set before running SQL Server integration tests");
        }
        return value;
    }

    private static String envOr(final String name, final String fallback) {
        final String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
