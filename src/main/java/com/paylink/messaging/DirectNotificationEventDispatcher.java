package com.paylink.messaging;

import com.paylink.notifications.NotificationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "paylink.messaging.rabbitmq-enabled", havingValue = "false")
public class DirectNotificationEventDispatcher implements NotificationEventDispatcher {

    private final NotificationService notificationService;

    public DirectNotificationEventDispatcher(final NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Override
    public void dispatch(final NotificationEventPayload payload, final String routingKey) {
        notificationService.deliverWithRetries(payload);
    }
}
