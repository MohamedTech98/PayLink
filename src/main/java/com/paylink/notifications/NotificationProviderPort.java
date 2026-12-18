package com.paylink.notifications;

public interface NotificationProviderPort {

    DeliveryResult send(NotificationChannel channel, String recipient, String message);

    record DeliveryResult(boolean delivered, String providerError) {
        public static DeliveryResult ok() {
            return new DeliveryResult(true, null);
        }

        public static DeliveryResult failed(final String error) {
            return new DeliveryResult(false, error);
        }
    }
}
