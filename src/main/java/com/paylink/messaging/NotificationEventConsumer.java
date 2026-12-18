package com.paylink.messaging;

import com.paylink.notifications.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "paylink.messaging.rabbitmq-enabled", havingValue = "true", matchIfMissing = true)
public class NotificationEventConsumer {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationEventConsumer.class);

    private final NotificationService notificationService;
    private final RabbitTemplate rabbitTemplate;

    public NotificationEventConsumer(
            final NotificationService notificationService,
            final RabbitTemplate rabbitTemplate) {
        this.notificationService = notificationService;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = RabbitMqTopologyConfig.NOTIFICATIONS_QUEUE)
    public void handleNotificationMessage(final NotificationEventPayload payload) {
        final NotificationService.AttemptOutcome outcome = notificationService.executeSingleAttempt(payload);
        if (outcome.state() == NotificationService.AttemptState.RETRY_SCHEDULED) {
            final NotificationEventPayload next = payload.nextAttempt();
            LOG.info("Routing {} notification for {} (attempt {}) to retry DLQ",
                    payload.channel(), payload.paymentReference(), next.attempt());
            rabbitTemplate.convertAndSend("", RabbitMqTopologyConfig.NOTIFICATIONS_RETRY_QUEUE, next);
        } else if (outcome.state() == NotificationService.AttemptState.EXHAUSTED_UNDELIVERED) {
            LOG.warn("Exhausted retries for {} notification on {}; parking in terminal DLQ",
                    payload.channel(), payload.paymentReference());
            rabbitTemplate.convertAndSend("", RabbitMqTopologyConfig.NOTIFICATIONS_DLQ, payload);
        }
    }
}
