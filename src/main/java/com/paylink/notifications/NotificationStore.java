package com.paylink.notifications;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationStore {

    Optional<StoredNotification> findByPaymentEventAndChannel(
            UUID paymentId, String eventType, NotificationChannel channel);

    StoredNotification createNotification(
            UUID userId,
            UUID paymentId,
            String eventType,
            NotificationChannel channel,
            String recipient,
            String message,
            Instant now);

    void recordAttempt(
            UUID notificationId,
            int attemptNumber,
            String outcome,
            String providerError,
            Instant attemptedAt);

    void updateStatus(
            UUID notificationId,
            NotificationStatus status,
            int retryCount,
            String providerError,
            Instant sentAt,
            Instant updatedAt);

    RecipientContact findRecipientContact(UUID userId);

    List<NotificationView> findForUser(UUID userId);

    List<NotificationView> findRecent();

    record StoredNotification(
            UUID notificationId,
            UUID userId,
            UUID paymentId,
            String eventType,
            NotificationChannel channel,
            String status,
            int retryCount,
            String message) {
    }

    record RecipientContact(String phone, String email, String language) {
    }

    record NotificationAttemptView(
            int attemptNumber,
            String outcome,
            String providerError,
            Instant attemptedAt) {
    }

    record NotificationView(
            UUID notificationId,
            UUID userId,
            UUID paymentId,
            String eventType,
            String channel,
            String recipient,
            String status,
            String message,
            int retryCount,
            String providerError,
            Instant createdAt,
            Instant sentAt,
            List<NotificationAttemptView> attempts) {
    }
}
