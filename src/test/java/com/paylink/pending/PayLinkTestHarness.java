package com.paylink.pending;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.paylink.accounts.AccountService;
import com.paylink.accounts.VerificationLevel;
import com.paylink.accounts.api.AccountController;
import com.paylink.accounts.api.AuthController;
import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
import com.paylink.admin.AuditQueryController;
import com.paylink.admin.DailyTotalsReport;
import com.paylink.catalog.BillerCatalogAdminController;
import com.paylink.catalog.BillerCatalogController;
import com.paylink.catalog.BillerCatalogService;
import com.paylink.fees.AgentCommissionService;
import com.paylink.fees.AgentWalletCreditPort;
import com.paylink.fees.CommissionCalculator;
import com.paylink.fees.CommissionRecord;
import com.paylink.fees.CommissionStore;
import com.paylink.fees.FeeCalculator;
import com.paylink.fees.FeeConfig;
import com.paylink.fees.ServiceType;
import com.paylink.fraud.AccountBlocker;
import com.paylink.fraud.CairoDay;
import com.paylink.fraud.DayWindow;
import com.paylink.fraud.FraudCheckChain;
import com.paylink.fraud.LimitConfig;
import com.paylink.fraud.PaidAmountProvider;
import com.paylink.fraud.VelocityAttemptProvider;
import com.paylink.integration.AquaCoAdapter;
import com.paylink.integration.BillerAdapterFactory;
import com.paylink.integration.BillerPort;
import com.paylink.integration.ElectroCoAdapter;
import com.paylink.integration.TopUpNetAdapter;
import com.paylink.integration.UnknownPaymentRetryScheduler;
import com.paylink.messaging.NotificationEventPayload;
import com.paylink.messaging.PaymentEventRabbitBridge;
import com.paylink.notifications.MessageTemplateService;
import com.paylink.notifications.NotificationChannel;
import com.paylink.notifications.NotificationController;
import com.paylink.notifications.NotificationService;
import com.paylink.notifications.NotificationStatus;
import com.paylink.notifications.NotificationStore;
import com.paylink.notifications.SimulatedNotificationProvider;
import com.paylink.payment.BillInquiryService;
import com.paylink.payment.BillerExchangeRecord;
import com.paylink.payment.CallbackLogRecord;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentApiExceptionHandler;
import com.paylink.payment.PaymentCallbackService;
import com.paylink.payment.PaymentCompletedEvent;
import com.paylink.payment.PaymentController;
import com.paylink.payment.PaymentExecutionContext;
import com.paylink.payment.PaymentExecutionContextProvider;
import com.paylink.payment.PaymentFailedEvent;
import com.paylink.payment.PaymentHistoryData;
import com.paylink.payment.PaymentHistoryRepository;
import com.paylink.payment.PaymentInquiry;
import com.paylink.payment.PaymentInquiryRepository;
import com.paylink.payment.PaymentLedgerEntryView;
import com.paylink.payment.PaymentNotificationAttemptView;
import com.paylink.payment.PaymentPaidAmountProvider;
import com.paylink.payment.PaymentProcessingService;
import com.paylink.payment.PaymentRegistration;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentResolutionService;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentSupportService;
import com.paylink.payment.PaymentTransactionService;
import com.paylink.payment.PaymentVelocityAttemptProvider;
import com.paylink.payment.RequeryAttemptRecord;
import com.paylink.payment.ServletPaymentActorProvider;
import com.paylink.payment.TopUpNetCallbackController;
import com.paylink.payment.WalletHoldPort;
import com.paylink.reconciliation.ReconciliationController;
import com.paylink.reconciliation.ReconciliationRepository;
import com.paylink.reconciliation.ReconciliationService;
import com.paylink.reconciliation.SettlementCsvParser;
import com.paylink.refunds.RefundDecisionEvent;
import com.paylink.refunds.RefundService;
import com.paylink.refunds.api.RefundController;
import com.paylink.shared.api.GlobalExceptionHandler;
import com.paylink.shared.audit.AuditLogEntity;
import com.paylink.shared.audit.AuditLogRepository;
import com.paylink.shared.audit.AuditLogService;
import com.paylink.shared.security.JwtAuthenticationFilter;
import com.paylink.shared.security.JwtTokenService;
import com.paylink.wallet.AgentCashTopUpStrategy;
import com.paylink.wallet.SimulatedCardTopUpStrategy;
import com.paylink.wallet.WalletService;
import com.paylink.wallet.api.WalletController;
import com.paylink.wallet.persistence.HoldEntity;
import com.paylink.wallet.persistence.HoldRepository;
import com.paylink.wallet.persistence.LedgerEntryEntity;
import com.paylink.wallet.persistence.LedgerEntryRepository;
import com.paylink.wallet.persistence.WalletEntity;
import com.paylink.wallet.persistence.WalletRepository;
import com.paylink.wallet.persistence.WalletTopUpEntity;
import com.paylink.wallet.persistence.WalletTopUpRepository;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.servletapi.SecurityContextHolderAwareRequestFilter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Full-fidelity test harness wiring real PayLink domain services, JWT auth,
 * RBAC, fraud chain, fee strategies, notification retries, reconciliation, refunds,
 * and embedded HTTP mock billers without requiring an external SQL Server or RabbitMQ container.
 */
final class PayLinkTestHarness implements AutoCloseable {

    static final String JWT_SECRET = "paylink-test-jwt-secret-key-at-least-32-chars";
    static final String CALLBACK_TOKEN = "test-callback-token";
    static final String ELECTRO_SECRET = "test-electro-secret";
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    final ObjectMapper objectMapper;
    final MutableClock clock;
    final Map<UUID, UserEntity> users = new ConcurrentHashMap<>();
    final Map<UUID, WalletEntity> walletsById = new ConcurrentHashMap<>();
    final Map<UUID, WalletTopUpEntity> topUps = new ConcurrentHashMap<>();
    final Map<UUID, HoldEntity> holdsById = new ConcurrentHashMap<>();
    final List<LedgerEntryEntity> ledgerEntries = new CopyOnWriteArrayList<>();
    final List<AuditLogEntity> auditLogs = new CopyOnWriteArrayList<>();
    final Map<UUID, com.paylink.refunds.persistence.RefundEntity> refunds = new ConcurrentHashMap<>();

    final UserRepository userRepository;
    final WalletRepository walletRepository;
    final WalletTopUpRepository topUpRepository;
    final HoldRepository holdRepository;
    final LedgerEntryRepository ledgerEntryRepository;
    final AuditLogRepository auditLogRepository;
    final com.paylink.refunds.persistence.RefundRepository refundRepository;

    final AuditLogService auditLogService;
    final AccountService accountService;
    final WalletService walletService;
    final JwtTokenService jwtTokenService;
    final BillerCatalogService catalogService;
    final AtomicReference<FeeConfig> feeConfigRef;
    final FeeCalculator feeCalculator;
    final AtomicReference<LimitConfig> limitConfigRef;
    final InMemoryPaymentRepository paymentRepository;
    final InMemoryPaymentInquiryRepository inquiryRepository;
    final InMemoryNotificationStore notificationStore;
    final SimulatedNotificationProvider notificationProvider;
    final NotificationService notificationService;
    final InMemoryPaymentHistoryRepository historyRepository;
    final InMemoryCommissionStore commissionStore;
    final AgentCommissionService commissionService;
    final ScheduledExecutorService schedulerExecutor;
    final UnknownPaymentRetryScheduler retryScheduler;
    final PaymentTransactionService transactionService;
    final PaymentResolutionService resolutionService;
    final PaymentCallbackService callbackService;
    final PaymentSupportService supportService;
    final RefundService refundService;
    final InMemoryReconciliationRepository reconciliationRepository;
    final ReconciliationService reconciliationService;
    final Map<String, BillerPort> adaptersMap = new ConcurrentHashMap<>();
    final BillerAdapterFactory adapterFactory;
    final BillInquiryService billInquiryService;
    final PaymentProcessingService paymentProcessingService;

    private final List<HttpServer> mockServers = new ArrayList<>();
    final AtomicBoolean crashAfterRelease = new AtomicBoolean(false);
    final AtomicReference<String> electroMode = new AtomicReference<>("paid");
    final AtomicReference<Long> electroDelayMs = new AtomicReference<>(0L);
    final AtomicReference<String> aquaMode = new AtomicReference<>("success");
    final AtomicReference<String> topUpStatusQueryMode = new AtomicReference<>("pending");

    final String electroUrl;
    final String aquaUrl;
    final String topUpUrl;

    PayLinkTestHarness() {
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.clock = new MutableClock(Instant.parse("2026-12-18T10:00:00Z"));

        this.userRepository = createUserRepo();
        this.walletRepository = createWalletRepo();
        this.topUpRepository = createTopUpRepo();
        this.holdRepository = createHoldRepo();
        this.ledgerEntryRepository = createLedgerRepo();
        this.auditLogRepository = createAuditRepo();
        this.refundRepository = createRefundRepo();

        this.auditLogService = new AuditLogService(auditLogRepository);
        this.accountService = new AccountService(
                userRepository, walletRepository, auditLogService, new BCryptPasswordEncoder());
        this.walletService = new WalletService(
                walletRepository, topUpRepository, holdRepository, ledgerEntryRepository,
                auditLogService, List.of(
                        new SimulatedCardTopUpStrategy(),
                        new AgentCashTopUpStrategy(userRepository)));
        this.jwtTokenService = new JwtTokenService(JWT_SECRET, 60, objectMapper, clock);
        this.catalogService = new BillerCatalogService();

        this.feeConfigRef = new AtomicReference<>(new FeeConfig(
                new BigDecimal("2.50"), new BigDecimal("0.015"), new BigDecimal("1.00"),
                new BigDecimal("200.00"), new BigDecimal("2.00"), new BigDecimal("4.00"), null));
        this.feeCalculator = new FeeCalculator(feeConfigRef.get()) {
            @Override
            public BigDecimal feeFor(
                    final ServiceType serviceType,
                    final String billerCode,
                    final BigDecimal amount,
                    final LocalDate date) {
                return new FeeCalculator(feeConfigRef.get()).feeFor(serviceType, billerCode, amount, date);
            }
        };
        this.limitConfigRef = new AtomicReference<>(new LimitConfig(
                new BigDecimal("5.00"), new BigDecimal("10000.00"),
                new BigDecimal("5000.00"), new BigDecimal("30000.00")));

        this.paymentRepository = new InMemoryPaymentRepository();
        this.inquiryRepository = new InMemoryPaymentInquiryRepository();
        this.notificationStore = new InMemoryNotificationStore();
        this.notificationProvider = new SimulatedNotificationProvider();
        this.notificationService = new NotificationService(
                notificationStore, new MessageTemplateService(), notificationProvider, clock, 3);
        this.historyRepository = new InMemoryPaymentHistoryRepository();
        this.commissionStore = new InMemoryCommissionStore();
        this.commissionService = new AgentCommissionService(
                new CommissionCalculator(new BigDecimal("0.40")),
                commissionStore,
                (agentId, amount, ref) -> {
                    final WalletEntity wallet = walletRepository.findByUserId(agentId).orElseThrow();
                    final UUID commId = commissionStore.byPaymentRef(ref).commissionId();
                    final UUID entryId = UUID.randomUUID();
                    final Instant now = clock.instant();
                    ledgerEntries.add(new LedgerEntryEntity(
                            entryId, wallet.getWalletId(), null, null, commId, null,
                            "COMMISSION", amount, "CREDIT", "AVAILABLE", now));
                    auditLogService.recordFinancialAudit(
                            entryId, agentId, "AGENT_COMMISSION_CREDITED", "COMMISSION",
                            commId, "Agent commission " + ref, ref);
                });

        this.electroUrl = startElectroServer();
        this.aquaUrl = startAquaServer();
        this.topUpUrl = startTopUpServer();

        this.adaptersMap.put("ELECTROCO", new ElectroCoAdapter(
                URI.create(electroUrl), Duration.ofSeconds(2), ELECTRO_SECRET));
        this.adaptersMap.put("AQUACO", new AquaCoAdapter(
                URI.create(aquaUrl), Duration.ofSeconds(2)));
        this.adaptersMap.put("TOPUPNET", new TopUpNetAdapter(
                URI.create(topUpUrl), Duration.ofSeconds(2)));
        this.adapterFactory = new BillerAdapterFactory(Map.of(
                "ELECTROCO", delegatingPort("ELECTROCO"),
                "AQUACO", delegatingPort("AQUACO"),
                "TOPUPNET", delegatingPort("TOPUPNET"),
                "NEWCO", delegatingPort("NEWCO")));

        this.schedulerExecutor = Executors.newScheduledThreadPool(2);
        this.retryScheduler = new UnknownPaymentRetryScheduler(schedulerExecutor, null, clock);

        final PaymentEventRabbitBridge bridge = new PaymentEventRabbitBridge(
                providerOf((payload, routingKey) -> notificationService.deliverWithRetries(payload)),
                providerOf(paymentRepository),
                emptyProvider());

        final ApplicationEventPublisher eventPublisher = event -> {
            if (event instanceof PaymentCompletedEvent completed) {
                bridge.onPaymentCompleted(completed);
            } else if (event instanceof PaymentFailedEvent failed) {
                bridge.onPaymentFailed(failed);
            } else if (event instanceof RefundDecisionEvent refundDecision) {
                bridge.onRefundDecided(refundDecision);
            }
        };

        final Map<UUID, Object> walletLocks = new ConcurrentHashMap<>();
        final WalletHoldPort holdPort = new WalletHoldPort() {
            @Override
            public void placeHold(final UUID customerId, final UUID paymentId, final BigDecimal amount) {
                synchronized (walletLocks.computeIfAbsent(customerId, ignored -> new Object())) {
                    walletService.placeHold(customerId, paymentId, amount);
                }
            }

            @Override
            public void captureHold(final UUID customerId, final UUID paymentId) {
                synchronized (walletLocks.computeIfAbsent(customerId, ignored -> new Object())) {
                    walletService.captureHold(customerId, paymentId);
                }
            }

            @Override
            public void releaseHold(final UUID customerId, final UUID paymentId) {
                synchronized (walletLocks.computeIfAbsent(customerId, ignored -> new Object())) {
                    walletService.releaseHold(customerId, paymentId);
                    if (crashAfterRelease.get()) {
                        throw new IllegalStateException("Injected crash after hold release");
                    }
                }
            }
        };

        this.transactionService = new PaymentTransactionService(
                paymentRepository, holdPort, historyRepository, commissionService, eventPublisher);
        this.resolutionService = new PaymentResolutionService(
                transactionService, paymentRepository, adapterFactory, retryScheduler, historyRepository, clock);
        this.callbackService = new PaymentCallbackService(transactionService, resolutionService, clock);
        this.supportService = new PaymentSupportService(paymentRepository, historyRepository);
        this.refundService = new RefundService(
                refundRepository, paymentRepository, walletRepository, ledgerEntryRepository,
                auditLogService, eventPublisher, clock);
        this.reconciliationRepository = new InMemoryReconciliationRepository();
        this.reconciliationService = new ReconciliationService(
                reconciliationRepository, new SettlementCsvParser(), transactionService,
                auditLogService, clock);

        final PaymentExecutionContextProvider contextProvider = customerId -> {
            final UserEntity user = accountService.getUser(customerId);
            final VerificationLevel level = VerificationLevel.valueOf(
                    user.getVerificationLevel() == null ? "BASIC" : user.getVerificationLevel());
            return new PaymentExecutionContext(
                    customerId, level, "BLOCKED".equalsIgnoreCase(user.getAccountStatus()),
                    user.getBlockedUntil());
        };
        final AccountBlocker accountBlocker = (accountId, blockedUntil) ->
                accountService.blockAccount(UUID.fromString(accountId), "VELOCITY_EXCEEDED", blockedUntil, null);
        final PaidAmountProvider paidAmounts = new PaymentPaidAmountProvider(paymentRepository);
        final VelocityAttemptProvider velocityProvider = new PaymentVelocityAttemptProvider(paymentRepository);
        final FraudCheckChain fraudChain = new FraudCheckChain(List.of()) {
            @Override
            public com.paylink.fraud.FraudCheckResult check(final com.paylink.fraud.FraudCheckContext ctx) {
                return FraudCheckChain.standardPersistent(
                        limitConfigRef.get(), paidAmounts, velocityProvider, accountBlocker,
                        5, Duration.ofSeconds(60), Duration.ofMinutes(10)).check(ctx);
            }
        };

        this.billInquiryService = new BillInquiryService(
                catalogService, adapterFactory, feeCalculator, inquiryRepository, historyRepository, clock);
        this.paymentProcessingService = new PaymentProcessingService(
                paymentRepository, inquiryRepository, catalogService, adapterFactory, feeCalculator,
                contextProvider, fraudChain, transactionService, historyRepository, resolutionService,
                schedulerExecutor, clock, Duration.ofHours(24), Duration.ofMinutes(30),
                "http://localhost/api/payments/callbacks/topupnet");
    }

    MockMvc mockMvc() {
        final ThreadLocal<jakarta.servlet.http.HttpServletRequest> currentReq = new ThreadLocal<>();
        final com.paylink.payment.PaymentActorProvider actorProvider = () ->
                new ServletPaymentActorProvider(currentReq.get()).currentActor();
        final jakarta.servlet.Filter reqCaptureFilter = (req, res, chain) -> {
            if (req instanceof jakarta.servlet.http.HttpServletRequest hreq) {
                currentReq.set(hreq);
            }
            try {
                chain.doFilter(req, res);
            } finally {
                currentReq.remove();
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        };
        final SecurityContextHolderAwareRequestFilter secAware = new SecurityContextHolderAwareRequestFilter();
        try {
            secAware.afterPropertiesSet();
        } catch (jakarta.servlet.ServletException ex) {
            throw new IllegalStateException(ex);
        }
        return MockMvcBuilders.standaloneSetup(
                        new AuthController(accountService, jwtTokenService),
                        new AccountController(accountService),
                        new WalletController(walletService),
                        new BillerCatalogController(catalogService),
                        new BillerCatalogAdminController(catalogService, auditLogService, null) {
                            @Override
                            public com.paylink.catalog.BillerDefinition putBiller(
                                    final String billerCode,
                                    final com.paylink.catalog.BillerDefinition definition) {
                                final var actor = actorProvider.currentActor();
                                if (actor.role() != com.paylink.payment.PaymentActor.Role.ADMIN) {
                                    throw new org.springframework.web.server.ResponseStatusException(
                                            org.springframework.http.HttpStatus.FORBIDDEN,
                                            "Administrator role is required");
                                }
                                final var saved = catalogService.addOrReplace(definition);
                                auditLogService.recordAdminAction(actor.id(), "BILLER_UPDATED",
                                        "BILLER", UUID.randomUUID(), "Admin catalog change", null);
                                return saved;
                            }
                        },
                        new PaymentController(actorProvider, billInquiryService,
                                paymentProcessingService, supportService),
                        new TopUpNetCallbackController(callbackService, CALLBACK_TOKEN),
                        new RefundController(refundService, actorProvider),
                        new ReconciliationController(reconciliationService, actorProvider, emptyProvider()),
                        new NotificationController(notificationService, notificationProvider, actorProvider),
                        new AuditQueryController(auditLogRepository))
                .setControllerAdvice(new PaymentApiExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .addFilters(
                        new JwtAuthenticationFilter(jwtTokenService, objectMapper),
                        secAware,
                        reqCaptureFilter)
                .build();
    }

    UserEntity createVerifiedCustomerWithBalance(final String phone, final String password, final String balance) {
        final UserEntity user = accountService.registerCustomer("Customer " + phone, phone, null, password);
        accountService.upgradeVerification(user.getUserId(), null);
        if (new BigDecimal(balance).signum() > 0) {
            walletService.topUp(user.getUserId(), new BigDecimal(balance), "SIMULATED_CARD",
                    "SEED-" + phone + "-" + UUID.randomUUID(), null);
        }
        return accountService.getUser(user.getUserId());
    }

    UserEntity createBasicCustomerWithBalance(final String phone, final String password, final String balance) {
        final UserEntity user = accountService.registerCustomer("Customer " + phone, phone, null, password);
        if (new BigDecimal(balance).signum() > 0) {
            walletService.topUp(user.getUserId(), new BigDecimal(balance), "SIMULATED_CARD",
                    "SEED-" + phone + "-" + UUID.randomUUID(), null);
        }
        return user;
    }

    UserEntity createStaff(final String phone, final String password, final String role) {
        return accountService.createStaffOrAgentAccount(role + " " + phone, phone, null, password, role, null);
    }

    String tokenFor(final UserEntity user) {
        return jwtTokenService.issueToken(
                user.getUserId(), user.getRole(), user.getPhone(), user.getFullName()).token();
    }

    DailyTotalsReport dailyTotals(final LocalDate date) {
        final DayWindow window = CairoDay.windowContaining(date.atStartOfDay(CAIRO).toInstant());
        final Map<String, List<Payment>> byBiller = new LinkedHashMap<>();
        for (final Payment p : paymentRepository.allPayments()) {
            if (!p.createdAt().isBefore(window.startInclusive())
                    && p.createdAt().isBefore(window.endExclusive())) {
                byBiller.computeIfAbsent(p.billerCode(), k -> new ArrayList<>()).add(p);
            }
        }
        final List<DailyTotalsReport.BillerDailyTotals> rows = new ArrayList<>();
        long totalPayments = 0;
        BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalFees = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalCommissions = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        long totalFailed = 0;
        long totalRejected = 0;
        for (final Map.Entry<String, List<Payment>> entry : byBiller.entrySet()) {
            final long completed = entry.getValue().stream()
                    .filter(p -> p.status() == com.paylink.payment.PaymentStatus.COMPLETED).count();
            final BigDecimal amt = entry.getValue().stream()
                    .filter(p -> p.status() == com.paylink.payment.PaymentStatus.COMPLETED)
                    .map(Payment::billAmount).reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP);
            final BigDecimal fees = entry.getValue().stream()
                    .filter(p -> p.status() == com.paylink.payment.PaymentStatus.COMPLETED)
                    .map(Payment::feeAmount).reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP);
            final BigDecimal comms = entry.getValue().stream()
                    .filter(p -> p.status() == com.paylink.payment.PaymentStatus.COMPLETED)
                    .map(p -> Optional.ofNullable(commissionStore.byPaymentId(p.id()))
                            .map(CommissionRecord::commissionAmount).orElse(BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP);
            final long failed = entry.getValue().stream()
                    .filter(p -> p.stateHistory().stream()
                            .anyMatch(h -> h.toStatus() == com.paylink.payment.PaymentStatus.FAILED))
                    .count();
            final long rejected = entry.getValue().stream()
                    .filter(p -> p.status() == com.paylink.payment.PaymentStatus.REJECTED).count();
            rows.add(new DailyTotalsReport.BillerDailyTotals(
                    entry.getKey(), entry.getKey(), completed, amt, fees, comms, failed, rejected));
            totalPayments += completed;
            totalAmount = totalAmount.add(amt);
            totalFees = totalFees.add(fees);
            totalCommissions = totalCommissions.add(comms);
            totalFailed += failed;
            totalRejected += rejected;
        }
        return new DailyTotalsReport(
                date, totalPayments, totalAmount, totalFees, totalCommissions,
                totalFailed, totalRejected, rows);
    }

    static MockHttpServletRequestBuilder authedPost(final String url, final String token, final String json) {
        return MockMvcRequestBuilders.post(url)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
    }

    @Override
    public void close() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        schedulerExecutor.shutdownNow();
        mockServers.forEach(s -> s.stop(0));
    }

    private BillerPort delegatingPort(final String code) {
        return new BillerPort() {
            @Override
            public String billerCode() {
                return code;
            }

            @Override
            public com.paylink.integration.BillerInquiryResponse inquire(
                    final com.paylink.integration.BillerInquiryRequest request) {
                return requirePort(code).inquire(request);
            }

            @Override
            public com.paylink.integration.BillerPaymentResponse pay(
                    final com.paylink.integration.BillerPaymentRequest request) {
                return requirePort(code).pay(request);
            }

            @Override
            public com.paylink.integration.BillerStatusResponse queryStatus(final String paymentReference) {
                return requirePort(code).queryStatus(paymentReference);
            }
        };
    }

    private BillerPort requirePort(final String code) {
        final BillerPort found = adaptersMap.get(code);
        if (found == null) {
            throw new IllegalArgumentException("No adapter configured for biller: " + code);
        }
        return found;
    }

    private String startElectroServer() {
        return startServer(exchange -> {
            final long delay = electroDelayMs.get();
            if (delay > 0) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            exchange.getRequestBody().readAllBytes();
            final String path = exchange.getRequestURI().getPath();
            final String payload;
            if (path.endsWith("/inquiries")) {
                payload = "{\"invoice_ref\":\"E-INV-1001\",\"amount_pounds\":\"350.00\",\"description\":\"Electricity\"}";
            } else if (path.endsWith("/payments")) {
                payload = "{\"status\":\"" + electroMode.get() + "\",\"message\":\"ElectroCo\"}";
            } else {
                payload = "{\"status\":\"" + electroMode.get() + "\",\"message\":\"ElectroCo status\"}";
            }
            final byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    private String startAquaServer() {
        return startServer(exchange -> {
            exchange.getRequestBody().readAllBytes();
            final String path = exchange.getRequestURI().getPath();
            final String xml;
            if (path.endsWith("/soap/inquiry")) {
                xml = "<Envelope><Body><billReference>A-W-1001</billReference><billAmount>120.00</billAmount></Body></Envelope>";
            } else if ("reject".equals(aquaMode.get())) {
                xml = "<Envelope><Body><errorCode>202</errorCode><status>failed</status></Body></Envelope>";
            } else {
                xml = "<Envelope><Body><errorCode>0</errorCode><status>success</status></Body></Envelope>";
            }
            final byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/xml");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    private String startTopUpServer() {
        return startServer(exchange -> {
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            final String path = exchange.getRequestURI().getPath();
            final String payload;
            if (path.endsWith("/inquiries")) {
                String amt = "100.00";
                try {
                    final var node = objectMapper.readTree(body);
                    if (node.has("amount")) {
                        amt = node.get("amount").asText();
                    }
                } catch (Exception ignored) { }
                payload = "{\"reference\":\"T-INV-1001\",\"amount\":\"" + amt + "\",\"description\":\"TopUp\"}";
            } else if (path.endsWith("/payments")) {
                payload = "{\"status\":\"accepted\",\"message\":\"pending callback\"}";
            } else {
                payload = "{\"status\":\"" + topUpStatusQueryMode.get() + "\",\"message\":\"TopUpNet status\"}";
            }
            final byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    private String startServer(final com.sun.net.httpserver.HttpHandler handler) {
        try {
            final HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/", handler);
            server.start();
            mockServers.add(server);
            return "http://localhost:" + server.getAddress().getPort();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> ObjectProvider<T> providerOf(final T instance) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(final Object... args) { return instance; }
            @Override
            public T getIfAvailable() { return instance; }
            @Override
            public T getIfUnique() { return instance; }
            @Override
            public T getObject() { return instance; }
        };
    }

    private static <T> ObjectProvider<T> emptyProvider() {
        return new ObjectProvider<>() {
            @Override
            public T getObject(final Object... args) { throw new IllegalStateException(); }
            @Override
            public T getIfAvailable() { return null; }
            @Override
            public T getIfUnique() { return null; }
            @Override
            public T getObject() { throw new IllegalStateException(); }
        };
    }

    // ---- Lightweight Repository Proxies ----

    @SuppressWarnings("unchecked")
    private <R> R jpaProxy(final Class<R> repoType, final Function<MethodInvocation, Object> handler) {
        return (R) Proxy.newProxyInstance(repoType.getClassLoader(), new Class<?>[]{repoType},
                (proxy, method, args) -> handler.apply(new MethodInvocation(method.getName(), args == null ? new Object[0] : args)));
    }

    private UserRepository createUserRepo() {
        return jpaProxy(UserRepository.class, inv -> switch (inv.name()) {
            case "save" -> {
                final UserEntity u = (UserEntity) inv.args()[0];
                users.put(u.getUserId(), u);
                yield u;
            }
            case "findById" -> Optional.ofNullable(users.get(inv.args()[0]));
            case "existsByPhone" -> users.values().stream().anyMatch(u -> u.getPhone().equals(inv.args()[0]));
            case "existsByEmail" -> users.values().stream()
                    .anyMatch(u -> u.getEmail() != null && u.getEmail().equalsIgnoreCase((String) inv.args()[0]));
            case "findByPhone" -> users.values().stream()
                    .filter(u -> u.getPhone().equals(inv.args()[0])).findFirst();
            case "findByRoleOrderByCreatedAtDesc" -> users.values().stream()
                    .filter(u -> u.getRole().equalsIgnoreCase((String) inv.args()[0]))
                    .sorted(Comparator.comparing(UserEntity::getCreatedAt).reversed()).toList();
            case "findAllByOrderByCreatedAtDesc", "findAll" -> users.values().stream()
                    .sorted(Comparator.comparing(UserEntity::getCreatedAt).reversed()).toList();
            default -> throw new UnsupportedOperationException(inv.name());
        });
    }

    private WalletRepository createWalletRepo() {
        return jpaProxy(WalletRepository.class, inv -> switch (inv.name()) {
            case "save" -> {
                final WalletEntity w = (WalletEntity) inv.args()[0];
                walletsById.put(w.getWalletId(), w);
                yield w;
            }
            case "findByUserId", "findByUserIdWithOptimisticLock" -> walletsById.values().stream()
                    .filter(w -> w.getUserId().equals(inv.args()[0])).findFirst();
            case "findById", "findByIdWithOptimisticLock" -> Optional.ofNullable(walletsById.get(inv.args()[0]));
            default -> throw new UnsupportedOperationException(inv.name());
        });
    }

    private WalletTopUpRepository createTopUpRepo() {
        return jpaProxy(WalletTopUpRepository.class, inv -> switch (inv.name()) {
            case "save" -> {
                final WalletTopUpEntity t = (WalletTopUpEntity) inv.args()[0];
                topUps.put(t.getTopupId(), t);
                yield t;
            }
            default -> throw new UnsupportedOperationException(inv.name());
        });
    }

    private HoldRepository createHoldRepo() {
        return jpaProxy(HoldRepository.class, inv -> switch (inv.name()) {
            case "save" -> {
                final HoldEntity h = (HoldEntity) inv.args()[0];
                holdsById.put(h.getHoldId(), h);
                yield h;
            }
            case "findByPaymentId" -> holdsById.values().stream()
                    .filter(h -> h.getPaymentId().equals(inv.args()[0])).findFirst();
            default -> throw new UnsupportedOperationException(inv.name());
        });
    }

    private LedgerEntryRepository createLedgerRepo() {
        return jpaProxy(LedgerEntryRepository.class, inv -> switch (inv.name()) {
            case "save" -> {
                final LedgerEntryEntity e = (LedgerEntryEntity) inv.args()[0];
                ledgerEntries.add(e);
                yield e;
            }
            case "findByWalletIdOrderByCreatedAtAsc" -> ledgerEntries.stream()
                    .filter(e -> e.getWalletId().equals(inv.args()[0]))
                    .sorted(Comparator.comparing(LedgerEntryEntity::getCreatedAt)).toList();
            case "sumAvailableBalance" -> ledgerEntries.stream()
                    .filter(e -> e.getWalletId().equals(inv.args()[0]))
                    .map(e -> switch (e.getMovementType()) {
                        case "TOP_UP", "RELEASE", "COMMISSION", "REFUND" -> e.getAmount();
                        case "HOLD" -> e.getAmount().negate();
                        default -> BigDecimal.ZERO;
                    })
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
            case "sumHeldBalance" -> ledgerEntries.stream()
                    .filter(e -> e.getWalletId().equals(inv.args()[0]))
                    .map(e -> switch (e.getMovementType()) {
                        case "HOLD" -> e.getAmount();
                        case "CAPTURE", "RELEASE" -> e.getAmount().negate();
                        default -> BigDecimal.ZERO;
                    })
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
            default -> throw new UnsupportedOperationException(inv.name());
        });
    }

    private AuditLogRepository createAuditRepo() {
        return jpaProxy(AuditLogRepository.class, inv -> switch (inv.name()) {
            case "save" -> {
                final AuditLogEntity a = (AuditLogEntity) inv.args()[0];
                auditLogs.add(a);
                yield a;
            }
            case "findAll", "findTop100ByOrderByCreatedAtDesc" -> auditLogs.stream()
                    .sorted(Comparator.comparing(AuditLogEntity::getCreatedAt).reversed()).limit(100).toList();
            case "findTop100ByEntityTypeOrderByCreatedAtDesc" -> auditLogs.stream()
                    .filter(a -> a.getEntityType().equalsIgnoreCase((String) inv.args()[0]))
                    .sorted(Comparator.comparing(AuditLogEntity::getCreatedAt).reversed()).limit(100).toList();
            case "findByEntityIdOrderByCreatedAtAsc" -> auditLogs.stream()
                    .filter(a -> a.getEntityId().equals(inv.args()[0]))
                    .sorted(Comparator.comparing(AuditLogEntity::getCreatedAt)).toList();
            case "existsByLedgerEntryId" -> auditLogs.stream()
                    .anyMatch(a -> inv.args()[0].equals(a.getLedgerEntryId()));
            default -> throw new UnsupportedOperationException(inv.name());
        });
    }

    private com.paylink.refunds.persistence.RefundRepository createRefundRepo() {
        return jpaProxy(com.paylink.refunds.persistence.RefundRepository.class, inv -> switch (inv.name()) {
            case "save" -> {
                final var r = (com.paylink.refunds.persistence.RefundEntity) inv.args()[0];
                refunds.put(r.getRefundId(), r);
                yield r;
            }
            case "findById" -> Optional.ofNullable(refunds.get(inv.args()[0]));
            case "existsByPaymentIdAndStatusIn" -> {
                final UUID pid = (UUID) inv.args()[0];
                @SuppressWarnings("unchecked")
                final var statuses = (java.util.Collection<String>) inv.args()[1];
                yield refunds.values().stream()
                        .anyMatch(r -> r.getPaymentId().equals(pid) && statuses.contains(r.getStatus()));
            }
            case "findByRequestedByOrderByCreatedAtDesc" -> refunds.values().stream()
                    .filter(r -> r.getRequestedBy().equals(inv.args()[0]))
                    .sorted(Comparator.comparing(com.paylink.refunds.persistence.RefundEntity::getCreatedAt).reversed())
                    .toList();
            case "findAllByOrderByCreatedAtDesc" -> refunds.values().stream()
                    .sorted(Comparator.comparing(com.paylink.refunds.persistence.RefundEntity::getCreatedAt).reversed())
                    .toList();
            default -> throw new UnsupportedOperationException(inv.name());
        });
    }

    private record MethodInvocation(String name, Object[] args) { }

    static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(final Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void setInstant(final Instant next) {
            current.set(next);
        }

        void advance(final Duration delta) {
            current.updateAndGet(now -> now.plus(delta));
        }

        @Override
        public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override
        public Clock withZone(final ZoneId zone) { return this; }
        @Override
        public Instant instant() { return current.get(); }
    }

    final class InMemoryPaymentRepository implements PaymentRepository {
        private final Map<UUID, Payment> byId = new ConcurrentHashMap<>();
        private final Map<String, UUID> byRef = new ConcurrentHashMap<>();
        private final Map<String, IdemEntry> idempotency = new ConcurrentHashMap<>();
        private final Map<UUID, Object> paymentLocks = new ConcurrentHashMap<>();

        @Override
        public synchronized PaymentRegistration createIdempotently(
                final Payment payment, final String requestHash, final Instant expiresAt) {
            final Instant now = clock.instant();
            final String key = payment.customerId() + "|" + payment.idempotencyKey();
            final IdemEntry existing = idempotency.get(key);
            if (existing != null && existing.expiresAt.isAfter(now)) {
                final Payment stored = byId.get(existing.paymentId);
                if (existing.requestHash.equalsIgnoreCase(requestHash)) {
                    return new PaymentRegistration(PaymentRegistration.Outcome.REPLAY, stored,
                            existing.requestHash, existing.storedResponse);
                }
                return new PaymentRegistration(PaymentRegistration.Outcome.CONFLICT, stored, existing.requestHash);
            }
            byId.put(payment.id(), clonePayment(payment));
            byRef.put(payment.paymentReference(), payment.id());
            idempotency.put(key, new IdemEntry(payment.id(), requestHash, expiresAt, null));
            return new PaymentRegistration(PaymentRegistration.Outcome.CREATED, payment, requestHash);
        }

        @Override
        public Optional<PaymentRegistration> findIdempotent(
                final UUID customerId, final String key, final String requestHash, final Instant now) {
            final IdemEntry existing = idempotency.get(customerId + "|" + key);
            if (existing == null || !existing.expiresAt.isAfter(now)) {
                return Optional.empty();
            }
            final Payment stored = clonePayment(byId.get(existing.paymentId));
            final PaymentRegistration.Outcome outcome = existing.requestHash.equalsIgnoreCase(requestHash)
                    ? PaymentRegistration.Outcome.REPLAY : PaymentRegistration.Outcome.CONFLICT;
            return Optional.of(new PaymentRegistration(outcome, stored, existing.requestHash,
                    outcome == PaymentRegistration.Outcome.REPLAY ? existing.storedResponse : null));
        }

        @Override
        public void storeIdempotentResponse(final UUID paymentId, final PaymentResult originalResponse) {
            idempotency.values().stream()
                    .filter(e -> e.paymentId.equals(paymentId))
                    .findFirst()
                    .ifPresent(e -> e.storedResponse = originalResponse);
        }

        @Override
        public Optional<Payment> findByReferenceForUpdate(final String paymentReference) {
            return findByReference(paymentReference);
        }

        @Override
        public Optional<Payment> findById(final UUID paymentId) {
            return Optional.ofNullable(byId.get(paymentId)).map(this::clonePayment);
        }

        @Override
        public Optional<Payment> findByIdForUpdate(final UUID paymentId) {
            return findById(paymentId);
        }

        @Override
        public Optional<Payment> findByReference(final String paymentReference) {
            final UUID id = byRef.get(paymentReference);
            return id == null ? Optional.empty() : findById(id);
        }

        @Override
        public Payment save(final Payment payment) {
            synchronized (paymentLocks.computeIfAbsent(payment.id(), k -> new Object())) {
                byId.put(payment.id(), clonePayment(payment));
                byRef.put(payment.paymentReference(), payment.id());
                return payment;
            }
        }

        @Override
        public BigDecimal sumBillAmounts(
                final UUID customerId, final DayWindow window, final Set<com.paylink.payment.PaymentStatus> statuses) {
            return byId.values().stream()
                    .filter(p -> p.customerId().equals(customerId))
                    .filter(p -> !p.createdAt().isBefore(window.startInclusive())
                            && p.createdAt().isBefore(window.endExclusive()))
                    .filter(p -> statuses.contains(p.status()))
                    .map(Payment::billAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        @Override
        public int countRecentAttempts(
                final String accountId,
                final Instant sinceInclusive,
                final Instant throughInclusive,
                final String excludedFailureReason) {
            final UUID cid = UUID.fromString(accountId);
            return (int) byId.values().stream()
                    .filter(p -> p.customerId().equals(cid))
                    .filter(p -> !p.createdAt().isBefore(sinceInclusive) && !p.createdAt().isAfter(throughInclusive))
                    .filter(p -> p.failureReason() == null || !p.failureReason().equals(excludedFailureReason))
                    .count();
        }

        List<Payment> allPayments() {
            return List.copyOf(byId.values());
        }

        private Payment clonePayment(final Payment p) {
            if (p == null) return null;
            return Payment.restore(
                    p.id(), p.paymentReference(), p.customerId(), p.agentId(), p.inquiryId(),
                    p.billerCode(), p.serviceCode(), p.serviceType(), p.billerReference(), p.customerReference(),
                    p.billerInputs(), p.billAmount(), p.feeAmount(), p.totalAmount(), p.idempotencyKey(),
                    p.createdAt(), p.status(), p.failureReason(), p.billerErrorCode(), p.updatedAt(),
                    p.callbackDeadline(), p.waitingForReconciliation(), p.stateHistory());
        }

        private static final class IdemEntry {
            final UUID paymentId;
            final String requestHash;
            final Instant expiresAt;
            volatile PaymentResult storedResponse;

            IdemEntry(final UUID paymentId, final String requestHash, final Instant expiresAt,
                      final PaymentResult storedResponse) {
                this.paymentId = paymentId;
                this.requestHash = requestHash;
                this.expiresAt = expiresAt;
                this.storedResponse = storedResponse;
            }
        }
    }

    static final class InMemoryPaymentInquiryRepository implements PaymentInquiryRepository {
        private final Map<UUID, PaymentInquiry> byId = new ConcurrentHashMap<>();

        @Override
        public PaymentInquiry save(final PaymentInquiry inquiry) {
            byId.put(inquiry.id(), inquiry);
            return inquiry;
        }

        @Override
        public Optional<PaymentInquiry> findByIdAndCustomerId(final UUID inquiryId, final UUID customerId) {
            return Optional.ofNullable(byId.get(inquiryId))
                    .filter(i -> i.customerId().equals(customerId));
        }
    }

    final class InMemoryPaymentHistoryRepository implements PaymentHistoryRepository {
        final List<BillerExchangeRecord> exchanges = new CopyOnWriteArrayList<>();
        final List<CallbackLogRecord> callbacks = new CopyOnWriteArrayList<>();
        final List<RequeryAttemptRecord> requeries = new CopyOnWriteArrayList<>();

        @Override
        public void recordBillerExchange(final BillerExchangeRecord record) {
            exchanges.add(record);
        }

        @Override
        public void recordCallback(final CallbackLogRecord record) {
            callbacks.add(record);
        }

        @Override
        public void recordRequery(final RequeryAttemptRecord record) {
            requeries.add(record);
        }

        @Override
        public PaymentHistoryData loadHistory(final Payment payment) {
            final Optional<HoldEntity> holdOpt = holdRepository.findByPaymentId(payment.id());
            final InMemoryCommissionStore.StoredCommission comm = commissionStore.storedByPaymentId(payment.id());
            final List<PaymentLedgerEntryView> ledger = ledgerEntries.stream()
                    .filter(le -> (holdOpt.isPresent() && holdOpt.get().getHoldId().equals(le.getHoldId()))
                            || (comm != null && comm.commissionId().equals(le.getCommissionId())))
                    .sorted(Comparator.comparing(LedgerEntryEntity::getCreatedAt))
                    .map(le -> new PaymentLedgerEntryView(
                            le.getEntryId(), le.getMovementType(), le.getDirection(),
                            le.getBucket(), le.getAmount(), "EGP", le.getMovementType(), le.getCreatedAt()))
                    .toList();
            final List<BillerExchangeRecord> ex = exchanges.stream()
                    .filter(e -> payment.id().equals(e.paymentId())
                            || (payment.inquiryId() != null && payment.inquiryId().equals(e.inquiryId())))
                    .toList();
            final List<CallbackLogRecord> cbs = callbacks.stream()
                    .filter(c -> payment.id().equals(c.paymentId())
                            || payment.paymentReference().equals(c.paymentReference()))
                    .toList();
            final List<RequeryAttemptRecord> reqs = requeries.stream()
                    .filter(r -> payment.id().equals(r.paymentId())).toList();
            final List<PaymentNotificationAttemptView> notifs = notificationStore.findForPayment(payment.id());
            return new PaymentHistoryData(payment.stateHistory(), ledger, ex, cbs, reqs, notifs);
        }
    }

    static final class InMemoryCommissionStore implements CommissionStore {
        private final Map<UUID, StoredCommission> byPayment = new ConcurrentHashMap<>();

        @Override
        public boolean existsForPayment(final UUID paymentId) {
            return byPayment.containsKey(paymentId);
        }

        @Override
        public void save(final CommissionRecord record) {
            byPayment.put(record.paymentId(), new StoredCommission(UUID.randomUUID(), record));
        }

        CommissionRecord byPaymentId(final UUID paymentId) {
            final StoredCommission stored = byPayment.get(paymentId);
            return stored == null ? null : stored.record();
        }

        StoredCommission storedByPaymentId(final UUID paymentId) {
            return byPayment.get(paymentId);
        }

        StoredCommission byPaymentRef(final String reference) {
            final UUID pid = UUID.fromString(reference.substring("PAYMENT-COMMISSION-".length()));
            return byPayment.get(pid);
        }

        record StoredCommission(UUID commissionId, CommissionRecord record) { }
    }

    final class InMemoryNotificationStore implements NotificationStore {
        final List<MutableNotif> all = new CopyOnWriteArrayList<>();

        @Override
        public Optional<StoredNotification> findByPaymentEventAndChannel(
                final UUID paymentId, final String eventType, final NotificationChannel channel) {
            return all.stream()
                    .filter(n -> paymentId.equals(n.paymentId) && eventType.equals(n.eventType) && channel == n.channel)
                    .findFirst().map(MutableNotif::toStored);
        }

        @Override
        public StoredNotification createNotification(
                final UUID userId, final UUID paymentId, final String eventType,
                final NotificationChannel channel, final String recipient, final String message, final Instant now) {
            final MutableNotif n = new MutableNotif(UUID.randomUUID(), userId, paymentId, eventType,
                    channel, recipient, NotificationStatus.PENDING.name(), 0, message, null, now, null);
            all.add(n);
            return n.toStored();
        }

        @Override
        public void recordAttempt(
                final UUID notificationId, final int attemptNumber, final String outcome,
                final String providerError, final Instant attemptedAt) {
            all.stream().filter(n -> n.id.equals(notificationId)).findFirst().ifPresent(n ->
                    n.attempts.add(new NotificationAttemptView(attemptNumber, outcome, providerError, attemptedAt)));
        }

        @Override
        public void updateStatus(
                final UUID notificationId, final NotificationStatus status, final int retryCount,
                final String providerError, final Instant sentAt, final Instant updatedAt) {
            all.stream().filter(n -> n.id.equals(notificationId)).findFirst().ifPresent(n -> {
                n.status = status.name();
                n.retryCount = retryCount;
                n.providerError = providerError;
                n.sentAt = sentAt;
            });
        }

        @Override
        public RecipientContact findRecipientContact(final UUID userId) {
            final UserEntity u = users.get(userId);
            return u == null ? new RecipientContact("01000000000", null, "en")
                    : new RecipientContact(u.getPhone(), u.getEmail(), "en");
        }

        @Override
        public List<NotificationView> findForUser(final UUID userId) {
            return all.stream().filter(n -> n.userId.equals(userId)).map(MutableNotif::toView).toList();
        }

        @Override
        public List<NotificationView> findRecent() {
            return all.stream().map(MutableNotif::toView).toList();
        }

        List<PaymentNotificationAttemptView> findForPayment(final UUID paymentId) {
            return all.stream()
                    .filter(n -> paymentId.equals(n.paymentId))
                    .map(n -> new PaymentNotificationAttemptView(
                            n.channel.name(), n.status, n.retryCount + 1, n.providerError,
                            n.sentAt != null ? n.sentAt : n.createdAt))
                    .toList();
        }

        static final class MutableNotif {
            final UUID id;
            final UUID userId;
            final UUID paymentId;
            final String eventType;
            final NotificationChannel channel;
            final String recipient;
            volatile String status;
            volatile int retryCount;
            final String message;
            volatile String providerError;
            final Instant createdAt;
            volatile Instant sentAt;
            final List<NotificationAttemptView> attempts = new CopyOnWriteArrayList<>();

            MutableNotif(final UUID id, final UUID userId, final UUID paymentId, final String eventType,
                         final NotificationChannel channel, final String recipient, final String status,
                         final int retryCount, final String message, final String providerError,
                         final Instant createdAt, final Instant sentAt) {
                this.id = id;
                this.userId = userId;
                this.paymentId = paymentId;
                this.eventType = eventType;
                this.channel = channel;
                this.recipient = recipient;
                this.status = status;
                this.retryCount = retryCount;
                this.message = message;
                this.providerError = providerError;
                this.createdAt = createdAt;
                this.sentAt = sentAt;
            }

            StoredNotification toStored() {
                return new StoredNotification(id, userId, paymentId, eventType, channel, status, retryCount, message);
            }

            NotificationView toView() {
                return new NotificationView(id, userId, paymentId, eventType, channel.name(), recipient,
                        status, message, retryCount, providerError, createdAt, sentAt, List.copyOf(attempts));
            }
        }
    }

    final class InMemoryReconciliationRepository implements ReconciliationRepository {
        private final List<SettlementReportRecord> reports = new CopyOnWriteArrayList<>();
        private final List<DifferenceView> differences = new CopyOnWriteArrayList<>();

        @Override
        public Optional<UUID> findBillerIdByCode(final String billerCode) {
            return catalogService.find(billerCode)
                    .map(b -> UUID.nameUUIDFromBytes(b.code().getBytes(StandardCharsets.UTF_8)));
        }

        @Override
        public List<PaymentSnapshot> findPaymentsForBillerAndWindow(
                final String billerCode, final DayWindow window) {
            return paymentRepository.allPayments().stream()
                    .filter(p -> p.billerCode().equalsIgnoreCase(billerCode))
                    .filter(p -> !p.createdAt().isBefore(window.startInclusive())
                            && p.createdAt().isBefore(window.endExclusive()))
                    .map(p -> new PaymentSnapshot(p.id(), p.paymentReference(), p.billerCode(),
                            p.status(), p.billAmount(), p.createdAt()))
                    .toList();
        }

        @Override
        public List<UnresolvedPaymentView> findUnresolvedUnknowns(final Instant now) {
            return paymentRepository.allPayments().stream()
                    .filter(p -> p.status() == com.paylink.payment.PaymentStatus.UNKNOWN
                            && p.waitingForReconciliation())
                    .map(p -> new UnresolvedPaymentView(p.id(), p.paymentReference(), p.billerCode(),
                            p.billAmount(), p.totalAmount(), p.createdAt(),
                            Duration.between(p.createdAt(), now).toMinutes()))
                    .toList();
        }

        @Override
        public void saveReport(final SettlementReportRecord report, final List<DifferenceRecord> diffs) {
            reports.add(report);
            diffs.forEach(d -> differences.add(new DifferenceView(
                    d.differenceId(), d.settlementFileId(), d.paymentId(), d.paymentReference(),
                    d.differenceType(), d.paylinkStatus(), d.fileStatus(), d.paylinkAmount(),
                    d.fileAmount(), d.details(), false, null, null, null, d.createdAt())));
        }

        @Override
        public List<SettlementReportView> listReports() {
            return reports.stream().map(r -> new SettlementReportView(
                    r.settlementFileId(), r.billerCode(), r.fileDate(), r.fileName(), r.status(),
                    r.matchedCount(), r.resolvedCount(), r.flaggedCount(), r.unresolvedCount(), r.receivedAt()))
                    .toList();
        }

        @Override
        public List<DifferenceView> listDifferences(final Boolean reviewed) {
            return differences.stream()
                    .filter(d -> reviewed == null || d.reviewed() == reviewed)
                    .toList();
        }

        @Override
        public Optional<DifferenceView> findDifferenceById(final UUID differenceId) {
            return differences.stream().filter(d -> d.differenceId().equals(differenceId)).findFirst();
        }

        @Override
        public void markDifferenceReviewed(
                final UUID differenceId, final UUID reviewerId, final String note, final Instant reviewedAt) {
            for (int i = 0; i < differences.size(); i++) {
                final DifferenceView cur = differences.get(i);
                if (cur.differenceId().equals(differenceId)) {
                    differences.set(i, new DifferenceView(
                            cur.differenceId(), cur.settlementFileId(), cur.paymentId(), cur.paymentReference(),
                            cur.differenceType(), cur.paylinkStatus(), cur.fileStatus(), cur.paylinkAmount(),
                            cur.fileAmount(), cur.details(), true, reviewerId, reviewedAt, note, cur.createdAt()));
                    return;
                }
            }
        }
    }
}
