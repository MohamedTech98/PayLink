package com.paylink.payment;

import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerServiceDefinition;
import com.paylink.fees.FeeCalculator;
import com.paylink.fraud.FraudCheckChain;
import com.paylink.fraud.FraudCheckContext;
import com.paylink.fraud.FraudCheckResult;
import com.paylink.fraud.RejectReason;
import com.paylink.integration.BillerAdapterFactory;
import com.paylink.integration.BillerIntegrationException;
import com.paylink.integration.BillerPaymentRequest;
import com.paylink.integration.BillerPaymentResponse;
import com.paylink.integration.BillerPort;
import com.paylink.wallet.InsufficientFundsException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** End-to-end pay-bill orchestration; biller I/O runs outside the short DB transactions. */
public class PaymentProcessingService {
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
    private final PaymentRepository payments;
    private final PaymentInquiryRepository inquiries;
    private final BillerCatalogService catalog;
    private final BillerAdapterFactory adapters;
    private final FeeCalculator feeCalculator;
    private final PaymentExecutionContextProvider accountContexts;
    private final FraudCheckChain fraudChecks;
    private final PaymentTransactionService transactions;
    private final PaymentHistoryRepository history;
    private final PaymentResolutionService resolutions;
    private final ScheduledExecutorService callbackDeadlineExecutor;
    private final Clock clock;
    private final Supplier<Duration> idempotencyRetention;
    private final Supplier<Duration> callbackWait;
    private final String callbackUrl;

    public PaymentProcessingService(
            final PaymentRepository payments,
            final PaymentInquiryRepository inquiries,
            final BillerCatalogService catalog,
            final BillerAdapterFactory adapters,
            final FeeCalculator feeCalculator,
            final PaymentExecutionContextProvider accountContexts,
            final FraudCheckChain fraudChecks,
            final PaymentTransactionService transactions,
            final PaymentHistoryRepository history,
            final PaymentResolutionService resolutions,
            final ScheduledExecutorService callbackDeadlineExecutor,
            final Clock clock,
            final Duration idempotencyRetention,
            final Duration callbackWait,
            final String callbackUrl) {
        this(payments, inquiries, catalog, adapters, feeCalculator, accountContexts, fraudChecks, transactions,
                history, resolutions, callbackDeadlineExecutor, clock, () -> idempotencyRetention,
                () -> callbackWait, callbackUrl);
    }

    /** Runtime-configured constructor; durations are resolved for each newly initiated payment. */
    public PaymentProcessingService(
            final PaymentRepository payments,
            final PaymentInquiryRepository inquiries,
            final BillerCatalogService catalog,
            final BillerAdapterFactory adapters,
            final FeeCalculator feeCalculator,
            final PaymentExecutionContextProvider accountContexts,
            final FraudCheckChain fraudChecks,
            final PaymentTransactionService transactions,
            final PaymentHistoryRepository history,
            final PaymentResolutionService resolutions,
            final ScheduledExecutorService callbackDeadlineExecutor,
            final Clock clock,
            final Supplier<Duration> idempotencyRetention,
            final Supplier<Duration> callbackWait,
            final String callbackUrl) {
        this.payments = payments;
        this.inquiries = inquiries;
        this.catalog = catalog;
        this.adapters = adapters;
        this.feeCalculator = feeCalculator;
        this.accountContexts = accountContexts;
        this.fraudChecks = fraudChecks;
        this.transactions = transactions;
        this.history = history;
        this.resolutions = resolutions;
        this.callbackDeadlineExecutor = callbackDeadlineExecutor;
        this.clock = clock;
        this.idempotencyRetention = requireDurationSupplier(idempotencyRetention, "idempotencyRetention");
        this.callbackWait = requireDurationSupplier(callbackWait, "callbackWait");
        this.callbackUrl = callbackUrl;
    }

    /**
     * Processes one confirmed inquiry. Replays are resolved before any fraud check, hold or biller
     * call. The PaymentRepository must atomically enforce the unique customer/key constraint.
     */
    public PaymentResult pay(final PayBillCommand command) {
        final Instant now = clock.instant();
        final String requestHash = PaymentRequestFingerprint.forCommand(command);
        final Optional<PaymentRegistration> existing = payments.findIdempotent(
                command.customerId(), command.idempotencyKey(), requestHash, now);
        if (existing.isPresent()) {
            return resultForRegistration(existing.get());
        }

        final Duration currentRetention = positiveDuration(idempotencyRetention.get(), "idempotencyRetention");
        final Duration currentCallbackWait = positiveDuration(callbackWait.get(), "callbackWait");
        final PreparedPayment prepared = preparePayment(command, now, currentCallbackWait);
        final Payment candidate = createCandidate(command, prepared, now);
        transactions.requireCommissionSupport(command.agentId());
        final PaymentRegistration registration = transactions.createIdempotently(
                candidate, requestHash, now.plus(currentRetention));
        if (registration.outcome() != PaymentRegistration.Outcome.CREATED) {
            return resultForRegistration(registration);
        }
        return executeCreatedPayment(candidate, prepared, now);
    }

    private PreparedPayment preparePayment(
            final PayBillCommand command, final Instant now, final Duration callbackWaitForPayment) {
        final PaymentInquiry inquiry = inquiries.findByIdAndCustomerId(
                command.inquiryId(), command.customerId())
                .orElseThrow(() -> new PaymentRequestException(
                        "BILL_INQUIRY_NOT_FOUND", 404, "The inquiry was not found for this customer"));
        final BillerServiceDefinition service;
        try {
            service = catalog.requireActiveService(inquiry.billerCode(), inquiry.serviceCode());
        } catch (IllegalArgumentException exception) {
            throw new PaymentRequestException("BILLER_DISABLED", 422,
                    "The biller or service is disabled for new payments", exception);
        }

        if (inquiry.billAmount().compareTo(service.minimumAmount()) < 0
                || inquiry.billAmount().compareTo(service.maximumAmount()) > 0) {
            throw new PaymentRequestException("AMOUNT_OUT_OF_RANGE", 422,
                    "The stored inquiry amount is outside the current service limits");
        }

        final LocalDate cairoDate = LocalDate.ofInstant(now, CAIRO);
        final BigDecimal currentFee = feeCalculator.feeFor(
                inquiry.serviceType(), inquiry.billerCode(), inquiry.billAmount(), cairoDate);
        final BigDecimal currentTotal = inquiry.billAmount().add(currentFee);
        if (currentTotal.compareTo(command.expectedTotal()) != 0) {
            throw new PaymentRequestException("QUOTE_CHANGED", 409,
                    "The inquiry total changed; run the bill inquiry again");
        }

        final BillerPort biller;
        try {
            biller = adapters.getAdapter(inquiry.billerCode());
        } catch (IllegalArgumentException exception) {
            throw new PaymentRequestException("BILLER_DISABLED", 422,
                    "No active integration is configured for this biller", exception);
        }
        // Account lookup happens before payment registration so a failed lookup cannot leave INITIATED.
        final PaymentExecutionContext account = accountContexts.loadForPayment(command.customerId());
        return new PreparedPayment(inquiry, service, biller, account, currentFee, currentTotal,
                callbackWaitForPayment);
    }

    private static Payment createCandidate(
            final PayBillCommand command, final PreparedPayment prepared, final Instant now) {
        final PaymentInquiry inquiry = prepared.inquiry();
        return new Payment(UUID.randomUUID(), newPaymentReference(), command.customerId(), command.agentId(),
                inquiry.id(), inquiry.billerCode(), inquiry.serviceCode(), inquiry.serviceType(),
                inquiry.billerReference(), inquiry.customerReference(), inquiry.billerInputs(),
                inquiry.billAmount(), prepared.feeAmount(), prepared.totalAmount(),
                command.idempotencyKey(), now);
    }

    private PaymentResult executeCreatedPayment(
            final Payment candidate, final PreparedPayment prepared, final Instant now) {
        final PaymentExecutionContext account = prepared.account();
        final FraudCheckResult fraudResult = fraudChecks.check(new FraudCheckContext(
                account.customerId().toString(), account.verificationLevel(), candidate.billAmount(),
                account.accountBlocked(), account.blockedUntil(), now, prepared.service()));
        if (!fraudResult.passed()) {
            final String reason = mapFraudReason(fraudResult.reason());
            return persistOriginalResponse(transactions.reject(candidate.id(), reason, clock.instant()));
        }

        try {
            transactions.placeHold(candidate.id(), clock.instant());
        } catch (InsufficientFundsException exception) {
            return persistOriginalResponse(transactions.reject(
                    candidate.id(), "INSUFFICIENT_FUNDS", clock.instant()));
        }

        transactions.markSentToBiller(candidate.id(), clock.instant());
        sendPaymentToBiller(candidate, prepared.biller(), prepared.callbackWait());
        return persistOriginalResponse(transactions.findById(candidate.id()));
    }

    private void sendPaymentToBiller(
            final Payment candidate, final BillerPort biller, final Duration callbackWaitForPayment) {
        final String billerCustomerReference = billerCustomerReference(candidate);
        final BillerPaymentRequest request = new BillerPaymentRequest(
                candidate.paymentReference(), billerCustomerReference, candidate.billAmount(), "EGP", callbackUrl);
        try {
            final BillerPaymentResponse response = biller.pay(request);
            history.recordBillerExchange(new BillerExchangeRecord(candidate.id(), candidate.inquiryId(), "PAY",
                    paymentRequestSummary(candidate), paymentResponseSummary(response),
                    response.outcome().name(), null, clock.instant()));
            if (!candidate.paymentReference().equals(response.paymentReference())) {
                resolutions.markUnknown(candidate.paymentReference(), "BILLER_REFERENCE_MISMATCH");
            } else {
                applyBillerResponse(candidate, response, callbackWaitForPayment);
            }
        } catch (BillerIntegrationException exception) {
            history.recordBillerExchange(new BillerExchangeRecord(candidate.id(), candidate.inquiryId(), "PAY",
                    paymentRequestSummary(candidate), null, "ERROR", exception.providerErrorCode(), clock.instant()));
            handleBillerException(candidate, exception);
        } catch (RuntimeException exception) {
            history.recordBillerExchange(new BillerExchangeRecord(candidate.id(), candidate.inquiryId(), "PAY",
                    paymentRequestSummary(candidate), null, "UNKNOWN_OUTCOME",
                    exception.getClass().getSimpleName(), clock.instant()));
            resolutions.markUnknown(candidate.paymentReference(), "BILLER_OUTCOME_UNKNOWN");
        }
    }

    private static String billerCustomerReference(final Payment payment) {
        if (payment.serviceType() == com.paylink.fees.ServiceType.MOBILE) {
            return payment.customerReference();
        }
        return payment.billerReference();
    }

    private static Supplier<Duration> requireDurationSupplier(
            final Supplier<Duration> supplier, final String name) {
        if (supplier == null) {
            throw new IllegalArgumentException(name + " supplier is required");
        }
        return supplier;
    }

    private static Duration positiveDuration(final Duration value, final String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(name + " must be a positive duration");
        }
        return value;
    }

    private record PreparedPayment(
            PaymentInquiry inquiry,
            BillerServiceDefinition service,
            BillerPort biller,
            PaymentExecutionContext account,
            BigDecimal feeAmount,
            BigDecimal totalAmount,
            Duration callbackWait) {
    }

    private PaymentResult persistOriginalResponse(final Payment payment) {
        return transactions.storeCurrentIdempotentResponse(payment.id());
    }

    private void applyBillerResponse(
            final Payment payment, final BillerPaymentResponse response, final Duration callbackWaitForPayment) {
        switch (response.outcome()) {
            case SUCCESS -> transactions.complete(
                    payment.paymentReference(), "BILLER_CONFIRMED_SUCCESS", clock.instant());
            case FAILED -> transactions.fail(payment.paymentReference(), "BILLER_REFUSED", null,
                    "BILLER_CONFIRMED_FAILURE", clock.instant());
            case ACCEPTED -> {
                if ("TOPUPNET".equals(payment.billerCode())) {
                    final Instant deadline = clock.instant().plus(callbackWaitForPayment);
                    transactions.markAccepted(payment.id(), deadline, clock.instant());
                    callbackDeadlineExecutor.schedule(
                            () -> resolutions.expireAcceptedPayment(payment.paymentReference()),
                            callbackWaitForPayment.toMillis(), TimeUnit.MILLISECONDS);
                } else {
                    resolutions.markUnknown(payment.paymentReference(), "UNEXPECTED_ACCEPTED_OUTCOME");
                }
            }
        }
    }

    private void handleBillerException(final Payment payment, final BillerIntegrationException exception) {
        switch (exception.failureType()) {
            case CONFIRMED_REJECTION -> transactions.fail(payment.paymentReference(),
                    mapProviderFailure(exception.providerErrorCode()), exception.providerErrorCode(),
                    "BILLER_CONFIRMED_REJECTION", clock.instant());
            case INVALID_REQUEST -> transactions.fail(payment.paymentReference(), "BILLER_ERROR",
                    exception.providerErrorCode(), "BILLER_INVALID_REQUEST", clock.instant());
            case TIMEOUT, TRANSPORT_ERROR, UNKNOWN_OUTCOME ->
                    resolutions.markUnknown(payment.paymentReference(), exception.failureType().name());
        }
    }

    private static PaymentResult resultForRegistration(final PaymentRegistration registration) {
        if (registration.outcome() == PaymentRegistration.Outcome.CONFLICT) {
            throw new PaymentRequestException("IDEMPOTENCY_CONFLICT", 409,
                    "This Idempotency-Key was already used with different request data");
        }
        if (registration.outcome() == PaymentRegistration.Outcome.REPLAY
                && registration.storedResponse() != null) {
            final PaymentResult stored = registration.storedResponse();
            return new PaymentResult(stored.paymentId(), stored.paymentReference(), stored.status(),
                    stored.billAmount(), stored.feeAmount(), stored.totalAmount(), stored.failureReason(),
                    true, stored.createdAt(), stored.updatedAt());
        }
        return PaymentResult.from(registration.payment(), registration.outcome() == PaymentRegistration.Outcome.REPLAY);
    }

    private static String mapFraudReason(final RejectReason reason) {
        return switch (reason) {
            case BELOW_MINIMUM -> "AMOUNT_BELOW_MINIMUM";
            case ABOVE_MAXIMUM -> "AMOUNT_ABOVE_MAXIMUM";
            case DAILY_LIMIT_EXCEEDED -> "DAILY_LIMIT_EXCEEDED";
            case ACCOUNT_BLOCKED -> "ACCOUNT_BLOCKED";
            case VELOCITY_EXCEEDED -> "VELOCITY_EXCEEDED";
        };
    }

    private static String mapProviderFailure(final String providerCode) {
        if (providerCode == null || providerCode.isBlank()) {
            return "BILLER_REFUSED";
        }
        return switch (providerCode) {
            case "303" -> "BILL_ALREADY_PAID";
            case "202" -> "AMOUNT_ABOVE_BILL";
            default -> "BILLER_ERROR";
        };
    }

    private static String paymentRequestSummary(final Payment payment) {
        return "paymentReference=" + payment.paymentReference()
                + ", biller=" + payment.billerCode()
                + ", amount=" + payment.billAmount().toPlainString()
                + ", currency=EGP";
    }

    private static String paymentResponseSummary(final BillerPaymentResponse response) {
        return "paymentReference=" + response.paymentReference()
                + ", outcome=" + response.outcome()
                + ", message=" + response.providerMessage();
    }

    private static String newPaymentReference() {
        return "PL-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
    }
}
