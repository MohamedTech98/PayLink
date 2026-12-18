package com.paylink.messaging;

public interface NotificationEventDispatcher {

    void dispatch(NotificationEventPayload payload, String routingKey);
}
