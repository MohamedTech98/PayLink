package com.paylink.messaging;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "paylink.messaging.rabbitmq-enabled", havingValue = "true", matchIfMissing = true)
public class RabbitNotificationEventDispatcher implements NotificationEventDispatcher {

    private final RabbitTemplate rabbitTemplate;

    public RabbitNotificationEventDispatcher(final RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public void dispatch(final NotificationEventPayload payload, final String routingKey) {
        rabbitTemplate.convertAndSend(RabbitMqTopologyConfig.EVENTS_EXCHANGE, routingKey, payload);
    }
}
