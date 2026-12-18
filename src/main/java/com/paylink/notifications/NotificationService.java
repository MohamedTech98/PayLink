package com.paylink.notifications;

import com.paylink.messaging.NotificationEventPayload;
import com.paylink.shared.config.SystemConfigService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Orchestrates notification templating, delivery attempts, idempotency,
 * and bounded retry state transitions (1 initial + up to maxRetries retries).
 */
@Service
public class NotificationService {

    private final NotificationStore store;
    private final MessageTemplateService templates;
    private final NotificationProviderPort provider;
    private final SystemConfigService configService;
    private final Clock clock;
    private final int defaultMaxRetries;

    @Autowired
    public NotificationService(
            final NotificationStore store,
            final MessageTemplateService templates,
            final NotificationProviderPort provider,
            final SystemConfigService configService,
            final Clock clock,
            @Value("${paylink.notifications.max-retries:3}") final int defaultMaxRetries) {
        this.store = store;
        this.templates = templates;
        this.provider = provider;
        this.configService = configService;
        this.clock = clock;
        this.defaultMaxRetries = defaultMaxRetries;
    }

    public NotificationService(
            final NotificationStore store,
            final MessageTemplateService templates,
            final NotificationProviderPort provider,
            final Clock clock,
            final int maxRetries) {
        this(store, templates, provider, null, clock, maxRetries);
    }

    public AttemptOutcome executeSingleAttempt(final NotificationEventPayload payload) {
        final NotificationChannel channel = NotificationChannel.valueOf(
                payload.channel().trim().toUpperCase(Locale.ROOT));
        final NotificationStore.StoredNotification notification = getOrCreate(payload, channel);
        if (NotificationStatus.SENT.name().equalsIgnoreCase(notification.status())
                || NotificationStatus.UNDELIVERED.name().equalsIgnoreCase(notification.status())) {
            return new AttemptOutcome(AttemptState.ALREADY_FINAL, notification.notificationId());
        }

        final NotificationStore.RecipientContact contact = store.findRecipientContact(payload.customerId());
        final String recipient = resolveRecipient(channel, contact, payload.customerId());
        final int attemptNumber = Math.max(1, payload.attempt());
        final Instant now = clock.instant();
        final NotificationProviderPort.DeliveryResult result =
                provider.send(channel, recipient, notification.message());
        if (result.delivered()) {
            final int retryCount = attemptNumber - 1;
            store.recordAttempt(notification.notificationId(), attemptNumber, "SENT", null, now);
            store.updateStatus(notification.notificationId(), NotificationStatus.SENT,
                    retryCount, null, now, now);
            return new AttemptOutcome(AttemptState.DELIVERED, notification.notificationId());
        }

        final int maxRetries = resolveMaxRetries();
        final int retryCount = attemptNumber - 1;
        store.recordAttempt(notification.notificationId(), attemptNumber,
                "FAILED", result.providerError(), now);
        if (retryCount < maxRetries) {
            store.updateStatus(notification.notificationId(), NotificationStatus.RETRYING,
                    attemptNumber, result.providerError(), null, now);
            return new AttemptOutcome(AttemptState.RETRY_SCHEDULED, notification.notificationId());
        }
        store.updateStatus(notification.notificationId(), NotificationStatus.UNDELIVERED,
                maxRetries, result.providerError(), null, now);
        return new AttemptOutcome(AttemptState.EXHAUSTED_UNDELIVERED, notification.notificationId());
    }

    /** Executes up to (1 + maxRetries) attempts synchronously; used when RabbitMQ is disabled in unit tests. */
    public AttemptState deliverWithRetries(final NotificationEventPayload initialPayload) {
        NotificationEventPayload current = initialPayload;
        while (true) {
            final AttemptOutcome outcome = executeSingleAttempt(current);
            if (outcome.state() != AttemptState.RETRY_SCHEDULED) {
                return outcome.state();
            }
            current = current.nextAttempt();
        }
    }

    public List<NotificationStore.NotificationView> listForUser(final UUID userId) {
        return store.findForUser(userId);
    }

    public List<NotificationStore.NotificationView> listRecent() {
        return store.findRecent();
    }

    public int resolveMaxRetries() {
        if (configService == null) {
            return defaultMaxRetries;
        }
        final int configured = configService.getInt("notification.max_retries", defaultMaxRetries);
        if (configured < 0) {
            return defaultMaxRetries;
        }
        return configured;
    }

    private NotificationStore.StoredNotification getOrCreate(
            final NotificationEventPayload payload, final NotificationChannel channel) {
        final Optional<NotificationStore.StoredNotification> existing =
                store.findByPaymentEventAndChannel(payload.paymentId(), payload.eventType(), channel);
        if (existing.isPresent()) {
            return existing.get();
        }
        final NotificationStore.RecipientContact contact = store.findRecipientContact(payload.customerId());
        final String recipient = resolveRecipient(channel, contact, payload.customerId());
        final String message = templates.render(
                payload.eventType(),
                channel,
                contact.language(),
                payload.billerCode(),
                payload.billAmount(),
                payload.feeAmount(),
                payload.totalAmount(),
                payload.paymentReference(),
                payload.failureReason());
        return store.createNotification(
                payload.customerId(),
                payload.paymentId(),
                payload.eventType(),
                channel,
                recipient,
                message,
                clock.instant());
    }

    private static String resolveRecipient(
            final NotificationChannel channel,
            final NotificationStore.RecipientContact contact,
            final UUID customerId) {
        if (channel == NotificationChannel.EMAIL) {
            if (contact.email() != null && !contact.email().isBlank()) {
                return contact.email();
            }
            return customerId + "@paylink.local";
        }
        if (channel == NotificationChannel.PUSH) {
            return "device:" + customerId;
        }
        if (contact.phone() != null && !contact.phone().isBlank()) {
            return contact.phone();
        }
        return customerId.toString();
    }

    public enum AttemptState {
        DELIVERED,
        RETRY_SCHEDULED,
        EXHAUSTED_UNDELIVERED,
        ALREADY_FINAL
    }

    public record AttemptOutcome(AttemptState state, UUID notificationId) {
    }
}
