package com.paylink.payment;

import com.paylink.catalog.BillerCatalogService;
import com.paylink.fees.AgentCommissionService;
import com.paylink.fees.FeeCalculator;
import com.paylink.fraud.AccountBlocker;
import com.paylink.fraud.FraudCheckChain;
import com.paylink.fraud.DatabaseConfiguredFraudCheckChain;
import com.paylink.integration.BillerAdapterFactory;
import com.paylink.integration.UnknownPaymentRetryScheduler;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.paylink.shared.config.SystemConfigService;

/**
 * Wires Payment Processing only when the shared Account/Wallet and persistence adapters are present.
 * This keeps the starter application bootable without pretending those Member 1 adapters exist.
 */
@Configuration
public class PaymentModuleConfiguration {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock paymentClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnBean(PaymentRepository.class)
    @ConditionalOnMissingBean(PaymentPaidAmountProvider.class)
    public PaymentPaidAmountProvider paymentPaidAmountProvider(final PaymentRepository payments) {
        return new PaymentPaidAmountProvider(payments);
    }

    @Bean
    @ConditionalOnBean(PaymentRepository.class)
    @ConditionalOnMissingBean(PaymentVelocityAttemptProvider.class)
    public PaymentVelocityAttemptProvider paymentVelocityAttemptProvider(final PaymentRepository payments) {
        return new PaymentVelocityAttemptProvider(payments);
    }

    @Bean
    @ConditionalOnBean({PaymentRepository.class, AccountBlocker.class,
            PaymentPaidAmountProvider.class, PaymentVelocityAttemptProvider.class, SystemConfigService.class})
    @ConditionalOnMissingBean(FraudCheckChain.class)
    public FraudCheckChain paymentFraudCheckChain(
            final SystemConfigService config,
            final PaymentPaidAmountProvider paidAmounts,
            final PaymentVelocityAttemptProvider attempts,
            final AccountBlocker accountBlocker) {
        return new DatabaseConfiguredFraudCheckChain(config, paidAmounts, attempts, accountBlocker);
    }

    @Bean
    @ConditionalOnBean({PaymentRepository.class, WalletHoldPort.class, PaymentHistoryRepository.class})
    @ConditionalOnMissingBean(PaymentTransactionService.class)
    public PaymentTransactionService paymentTransactionService(
            final PaymentRepository payments,
            final WalletHoldPort wallet,
            final PaymentHistoryRepository history,
            final ObjectProvider<AgentCommissionService> commissions,
            final ApplicationEventPublisher events) {
        return new PaymentTransactionService(payments, wallet, history, commissions.getIfAvailable(), events);
    }

    @Bean
    @ConditionalOnBean({PaymentTransactionService.class, PaymentRepository.class,
            BillerAdapterFactory.class, UnknownPaymentRetryScheduler.class, PaymentHistoryRepository.class,
            ScheduledExecutorService.class})
    @ConditionalOnMissingBean(PaymentResolutionService.class)
    public PaymentResolutionService paymentResolutionService(
            final PaymentTransactionService transactions,
            final PaymentRepository payments,
            final BillerAdapterFactory adapters,
            final UnknownPaymentRetryScheduler retryScheduler,
            final PaymentHistoryRepository history,
            final Clock clock,
            final org.springframework.jdbc.core.JdbcTemplate jdbc,
            final ScheduledExecutorService callbackDeadlineExecutor) {
        return new PaymentResolutionService(transactions, payments, adapters, retryScheduler, history,
                clock, jdbc, callbackDeadlineExecutor);
    }

    @Bean
    @ConditionalOnBean({PaymentTransactionService.class, PaymentResolutionService.class})
    @ConditionalOnMissingBean(PaymentCallbackService.class)
    public PaymentCallbackService paymentCallbackService(
            final PaymentTransactionService transactions,
            final PaymentResolutionService resolutions,
            final Clock clock) {
        return new PaymentCallbackService(transactions, resolutions, clock);
    }

    @Bean
    @ConditionalOnBean({PaymentRepository.class, PaymentHistoryRepository.class})
    @ConditionalOnMissingBean(PaymentSupportService.class)
    public PaymentSupportService paymentSupportService(
            final PaymentRepository payments, final PaymentHistoryRepository history) {
        return new PaymentSupportService(payments, history);
    }

    @Bean
    @ConditionalOnBean({BillerCatalogService.class, BillerAdapterFactory.class,
            FeeCalculator.class, PaymentInquiryRepository.class, PaymentHistoryRepository.class})
    @ConditionalOnMissingBean(BillInquiryService.class)
    public BillInquiryService billInquiryService(
            final BillerCatalogService catalog,
            final BillerAdapterFactory adapters,
            final FeeCalculator fees,
            final PaymentInquiryRepository inquiries,
            final PaymentHistoryRepository history,
            final Clock clock) {
        return new BillInquiryService(catalog, adapters, fees, inquiries, history, clock);
    }

    @Bean
    @ConditionalOnBean({PaymentRepository.class, PaymentInquiryRepository.class,
            BillerCatalogService.class, BillerAdapterFactory.class, FeeCalculator.class,
            PaymentExecutionContextProvider.class, FraudCheckChain.class, PaymentTransactionService.class,
            PaymentHistoryRepository.class, PaymentResolutionService.class, ScheduledExecutorService.class})
    @ConditionalOnMissingBean(PaymentProcessingService.class)
    public PaymentProcessingService paymentProcessingService(
            final PaymentRepository payments,
            final PaymentInquiryRepository inquiries,
            final BillerCatalogService catalog,
            final BillerAdapterFactory adapters,
            final FeeCalculator fees,
            final PaymentExecutionContextProvider accountContexts,
            final FraudCheckChain fraudChecks,
            final PaymentTransactionService transactions,
            final PaymentHistoryRepository history,
            final PaymentResolutionService resolutions,
            final ScheduledExecutorService callbackDeadlineExecutor,
            final Clock clock,
            final SystemConfigService config,
            @Value("${TOPUPNET_CALLBACK_URL:${paylink.payment.topupnet-callback-url:http://localhost:8080/api/payments/callbacks/topupnet}}")
                    final String callbackUrl) {
        return new PaymentProcessingService(payments, inquiries, catalog, adapters, fees,
                accountContexts, fraudChecks, transactions, history, resolutions,
                callbackDeadlineExecutor, clock,
                () -> Duration.ofHours(config.getInt("idempotency.retention_hours", 24)),
                () -> Duration.ofMinutes(config.getInt("topupnet.callback_wait_minutes", 30)),
                callbackUrl);
    }
}
