package com.paylink.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "paylink.messaging.rabbitmq-enabled", havingValue = "true", matchIfMissing = true)
public class RabbitMqTopologyConfig {

    public static final String EVENTS_EXCHANGE = "paylink.events";
    public static final String NOTIFICATIONS_QUEUE = "notifications.queue";
    public static final String NOTIFICATIONS_RETRY_QUEUE = "notifications.retry.queue";
    public static final String NOTIFICATIONS_DLQ = "notifications.dlq";
    public static final String RECONCILIATION_QUEUE = "reconciliation.queue";
    public static final String DLX_EXCHANGE = "paylink.dlx";

    public static final String RK_PAYMENT_COMPLETED = "payment.completed";
    public static final String RK_PAYMENT_FAILED = "payment.failed";
    public static final String RK_REFUND_DECIDED = "refund.decided";
    public static final String RK_NOTIFICATION_RETRY = "notification.retry";
    public static final String RK_NOTIFICATION_DLQ = "notification.dlq";
    public static final String RK_RECONCILIATION_REQUESTED = "reconciliation.requested";

    @Bean
    public TopicExchange paylinkEventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange paylinkDeadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue notificationsQueue() {
        final Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", DLX_EXCHANGE);
        args.put("x-dead-letter-routing-key", RK_NOTIFICATION_DLQ);
        return new Queue(NOTIFICATIONS_QUEUE, true, false, false, args);
    }

    @Bean
    public Queue notificationsRetryQueue(
            @Value("${paylink.notifications.retry-delay-seconds:1}") final int retryDelaySeconds) {
        final Map<String, Object> args = new HashMap<>();
        final int delayMs = Math.max(100, retryDelaySeconds * 1000);
        args.put("x-message-ttl", delayMs);
        args.put("x-dead-letter-exchange", EVENTS_EXCHANGE);
        args.put("x-dead-letter-routing-key", RK_NOTIFICATION_RETRY);
        return new Queue(NOTIFICATIONS_RETRY_QUEUE, true, false, false, args);
    }

    @Bean
    public Queue notificationsDlq() {
        return new Queue(NOTIFICATIONS_DLQ, true);
    }

    @Bean
    public Queue reconciliationQueue() {
        return new Queue(RECONCILIATION_QUEUE, true);
    }

    @Bean
    public Binding bindCompleted(final Queue notificationsQueue, final TopicExchange paylinkEventsExchange) {
        return BindingBuilder.bind(notificationsQueue).to(paylinkEventsExchange).with(RK_PAYMENT_COMPLETED);
    }

    @Bean
    public Binding bindFailed(final Queue notificationsQueue, final TopicExchange paylinkEventsExchange) {
        return BindingBuilder.bind(notificationsQueue).to(paylinkEventsExchange).with(RK_PAYMENT_FAILED);
    }

    @Bean
    public Binding bindRefund(final Queue notificationsQueue, final TopicExchange paylinkEventsExchange) {
        return BindingBuilder.bind(notificationsQueue).to(paylinkEventsExchange).with(RK_REFUND_DECIDED);
    }

    @Bean
    public Binding bindRetryReturn(final Queue notificationsQueue, final TopicExchange paylinkEventsExchange) {
        return BindingBuilder.bind(notificationsQueue).to(paylinkEventsExchange).with(RK_NOTIFICATION_RETRY);
    }

    @Bean
    public Binding bindDlq(final Queue notificationsDlq, final DirectExchange paylinkDeadLetterExchange) {
        return BindingBuilder.bind(notificationsDlq).to(paylinkDeadLetterExchange).with(RK_NOTIFICATION_DLQ);
    }

    @Bean
    public Binding bindReconciliation(final Queue reconciliationQueue, final TopicExchange paylinkEventsExchange) {
        return BindingBuilder.bind(reconciliationQueue).to(paylinkEventsExchange).with(RK_RECONCILIATION_REQUESTED);
    }

    @Bean
    public MessageConverter jackson2JsonMessageConverter(final ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
