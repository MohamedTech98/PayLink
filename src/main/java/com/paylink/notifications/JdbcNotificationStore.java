package com.paylink.notifications;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcNotificationStore implements NotificationStore {

    private final JdbcTemplate jdbc;

    public JdbcNotificationStore(final JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredNotification> findByPaymentEventAndChannel(
            final UUID paymentId, final String eventType, final NotificationChannel channel) {
        if (paymentId == null || eventType == null) {
            return Optional.empty();
        }
        final List<StoredNotification> rows = jdbc.query("""
                SELECT notification_id, user_id, payment_id, event_type, channel,
                       status, retry_count, message
                FROM paylink.notifications
                WHERE payment_id = ? AND UPPER(event_type) = UPPER(?) AND UPPER(channel) = UPPER(?)
                """, this::mapStored, paymentId, eventType, channel.name());
        return rows.stream().findFirst();
    }

    @Override
    @Transactional
    public StoredNotification createNotification(
            final UUID userId,
            final UUID paymentId,
            final String eventType,
            final NotificationChannel channel,
            final String recipient,
            final String message,
            final Instant now) {
        final UUID notificationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO paylink.notifications
                    (notification_id, user_id, payment_id, channel, status, message,
                     retry_count, created_at, updated_at, sent_at, event_type, recipient, provider_error)
                VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, NULL, ?, ?, NULL)
                """, notificationId, userId, paymentId, channel.name(), NotificationStatus.PENDING.name(),
                message, timestamp(now), timestamp(now), eventType, recipient);
        return new StoredNotification(notificationId, userId, paymentId, eventType,
                channel, NotificationStatus.PENDING.name(), 0, message);
    }

    @Override
    @Transactional
    public void recordAttempt(
            final UUID notificationId,
            final int attemptNumber,
            final String outcome,
            final String providerError,
            final Instant attemptedAt) {
        jdbc.update("""
                IF NOT EXISTS (
                    SELECT 1 FROM paylink.notification_attempts
                    WHERE notification_id = ? AND attempt_number = ?
                )
                INSERT INTO paylink.notification_attempts
                    (attempt_id, notification_id, attempt_number, outcome, provider_error, attempted_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, notificationId, attemptNumber, UUID.randomUUID(), notificationId,
                attemptNumber, outcome, providerError, timestamp(attemptedAt));
    }

    @Override
    @Transactional
    public void updateStatus(
            final UUID notificationId,
            final NotificationStatus status,
            final int retryCount,
            final String providerError,
            final Instant sentAt,
            final Instant updatedAt) {
        jdbc.update("""
                UPDATE paylink.notifications
                SET status = ?, retry_count = ?, provider_error = ?, sent_at = ?, updated_at = ?
                WHERE notification_id = ?
                """, status.name(), retryCount, providerError, timestamp(sentAt),
                timestamp(updatedAt), notificationId);
    }

    @Override
    @Transactional(readOnly = true)
    public RecipientContact findRecipientContact(final UUID userId) {
        final List<RecipientContact> rows = jdbc.query("""
                SELECT phone, email FROM paylink.users WHERE user_id = ?
                """, (rs, rowNum) -> new RecipientContact(
                rs.getString("phone"), rs.getString("email"), "en"), userId);
        if (rows.isEmpty()) {
            return new RecipientContact("unknown", null, "en");
        }
        return rows.get(0);
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationView> findForUser(final UUID userId) {
        return jdbc.query("""
                SELECT TOP (100) notification_id, user_id, payment_id, event_type, channel,
                       recipient, status, message, retry_count, provider_error, created_at, sent_at
                FROM paylink.notifications
                WHERE user_id = ?
                ORDER BY created_at DESC
                """, this::mapView, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationView> findRecent() {
        return jdbc.query("""
                SELECT TOP (100) notification_id, user_id, payment_id, event_type, channel,
                       recipient, status, message, retry_count, provider_error, created_at, sent_at
                FROM paylink.notifications
                ORDER BY created_at DESC
                """, this::mapView);
    }

    private StoredNotification mapStored(final ResultSet rs, final int rowNum) throws SQLException {
        return new StoredNotification(
                rs.getObject("notification_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("payment_id", UUID.class),
                rs.getString("event_type"),
                NotificationChannel.valueOf(rs.getString("channel").trim().toUpperCase(java.util.Locale.ROOT)),
                rs.getString("status"),
                rs.getInt("retry_count"),
                rs.getString("message"));
    }

    private NotificationView mapView(final ResultSet rs, final int rowNum) throws SQLException {
        final UUID notificationId = rs.getObject("notification_id", UUID.class);
        final List<NotificationAttemptView> attempts = jdbc.query("""
                SELECT attempt_number, outcome, provider_error, attempted_at
                FROM paylink.notification_attempts
                WHERE notification_id = ?
                ORDER BY attempt_number ASC
                """, (ars, aRow) -> new NotificationAttemptView(
                ars.getInt("attempt_number"),
                ars.getString("outcome"),
                ars.getString("provider_error"),
                instant(ars, "attempted_at")), notificationId);
        return new NotificationView(
                notificationId,
                rs.getObject("user_id", UUID.class),
                rs.getObject("payment_id", UUID.class),
                rs.getString("event_type"),
                rs.getString("channel"),
                rs.getString("recipient"),
                rs.getString("status"),
                rs.getString("message"),
                rs.getInt("retry_count"),
                rs.getString("provider_error"),
                instant(rs, "created_at"),
                instant(rs, "sent_at"),
                attempts);
    }

    private static Timestamp timestamp(final Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.from(instant);
    }

    private static Instant instant(final ResultSet rs, final String column) throws SQLException {
        final Timestamp ts = rs.getTimestamp(column);
        if (ts == null) {
            return null;
        }
        return ts.toInstant();
    }
}
