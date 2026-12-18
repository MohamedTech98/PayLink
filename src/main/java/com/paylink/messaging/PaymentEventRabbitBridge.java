package com.paylink.messaging;

import com.paylink.payment.Payment;
import com.paylink.payment.PaymentCompletedEvent;
import com.paylink.payment.PaymentFailedEvent;
import com.paylink.payment.PaymentRepository;
import com.paylink.refunds.RefundDecisionEvent;
import com.paylink.shared.config.SystemConfigService;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Bridges committed domain events onto RabbitMQ (after transaction commit).
 * Falls back cleanly if no dispatcher is configured in an isolated unit context.
 */
@Component
public class PaymentEventRabbitBridge {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentEventRabbitBridge.class);

    private final ObjectProvider<NotificationEventDispatcher> dispatcherProvider;
    private final ObjectProvider<PaymentRepository> paymentRepositoryProvider;
    private final ObjectProvider<SystemConfigService> configServiceProvider;

    public PaymentEventRabbitBridge(
            final ObjectProvider<NotificationEventDispatcher> dispatcherProvider,
            final ObjectProvider<PaymentRepository> paymentRepositoryProvider,
            final ObjectProvider<SystemConfigService> configServiceProvider) {
        this.dispatcherProvider = dispatcherProvider;
        this.paymentRepositoryProvider = paymentRepositoryProvider;
        this.configServiceProvider = configServiceProvider;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPaymentCompleted(final PaymentCompletedEvent event) {
        final String billerCode = resolveBillerCode(event.paymentId());
        for (final String channel : configuredChannels("PAYMENT_COMPLETED")) {
            final NotificationEventPayload payload = new NotificationEventPayload(
                    event.paymentId(),
                    event.paymentReference(),
                    event.customerId(),
                    billerCode,
                    event.billAmount(),
                    event.feeAmount(),
                    event.totalAmount(),
                    "PAYMENT_COMPLETED",
                    channel,
                    null,
                    1);
            send(payload, RabbitMqTopologyConfig.RK_PAYMENT_COMPLETED);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPaymentFailed(final PaymentFailedEvent event) {
        final String billerCode = resolveBillerCode(event.paymentId());
        for (final String channel : configuredChannels("PAYMENT_FAILED")) {
            final NotificationEventPayload payload = new NotificationEventPayload(
                    event.paymentId(),
                    event.paymentReference(),
                    event.customerId(),
                    billerCode,
                    event.billAmount(),
                    event.feeAmount(),
                    event.totalAmount(),
                    "PAYMENT_FAILED",
                    channel,
                    event.failureReason(),
                    1);
            send(payload, RabbitMqTopologyConfig.RK_PAYMENT_FAILED);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRefundDecided(final RefundDecisionEvent event) {
        final String eventType;
        if (event.approved()) {
            eventType = "REFUND_APPROVED";
        } else {
            eventType = "REFUND_REJECTED";
        }
        final String billerCode = resolveBillerCode(event.paymentId());
        for (final String channel : configuredChannels(eventType)) {
            final NotificationEventPayload payload = new NotificationEventPayload(
                    event.paymentId(),
                    event.paymentReference(),
                    event.customerId(),
                    billerCode,
                    event.amount(),
                    null,
                    event.amount(),
                    eventType,
                    channel,
                    event.reason(),
                    1);
            send(payload, RabbitMqTopologyConfig.RK_REFUND_DECIDED);
        }
    }

    private void send(final NotificationEventPayload payload, final String routingKey) {
        final NotificationEventDispatcher dispatcher = dispatcherProvider.getIfAvailable();
        if (dispatcher == null) {
            return;
        }
        try {
            dispatcher.dispatch(payload, routingKey);
        } catch (RuntimeException exception) {
            LOG.error("Failed to dispatch {} notification event for payment {}",
                    payload.eventType(), payload.paymentReference(), exception);
        }
    }

    private String resolveBillerCode(final UUID paymentId) {
        final PaymentRepository repo = paymentRepositoryProvider.getIfAvailable();
        if (repo == null || paymentId == null) {
            return "PAYLINK";
        }
        return repo.findById(paymentId).map(Payment::billerCode).orElse("PAYLINK");
    }

    private List<String> configuredChannels(final String eventType) {
        final SystemConfigService config = configServiceProvider.getIfAvailable();
        final String configured;
        if (config == null) {
            configured = "SMS,PUSH";
        } else {
            configured = config.getString("notification.channels." + eventType, "SMS,PUSH");
        }
        return Arrays.stream(configured.split(","))
                .map(String::trim)
                .filter(item -> !item.isBlank())
                .map(item -> item.toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
    }
}
