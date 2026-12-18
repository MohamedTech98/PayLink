package com.paylink.notifications;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Simulated SMS, Push, and Email provider with runtime outage/fault injection
 * for demonstrating and testing Hard Case #5 and FR-23 retry behavior.
 */
@Component
public class SimulatedNotificationProvider implements NotificationProviderPort {

    private static final Logger LOG = LoggerFactory.getLogger(SimulatedNotificationProvider.class);

    private final Map<NotificationChannel, AtomicBoolean> channelDown = new EnumMap<>(NotificationChannel.class);
    private final Map<NotificationChannel, AtomicInteger> failNextCount = new EnumMap<>(NotificationChannel.class);
    private final List<SentMessage> sentHistory = new CopyOnWriteArrayList<>();

    public SimulatedNotificationProvider() {
        for (final NotificationChannel channel : NotificationChannel.values()) {
            channelDown.put(channel, new AtomicBoolean(false));
            failNextCount.put(channel, new AtomicInteger(0));
        }
    }

    @Override
    public DeliveryResult send(
            final NotificationChannel channel, final String recipient, final String message) {
        if (channelDown.get(channel).get()) {
            LOG.warn("Simulated {} provider outage: failing delivery to {}", channel, recipient);
            return DeliveryResult.failed(channel.name() + "_PROVIDER_UNAVAILABLE");
        }
        final int remainingFailures = failNextCount.get(channel).getAndUpdate(v -> Math.max(0, v - 1));
        if (remainingFailures > 0) {
            LOG.warn("Simulated transient {} failure ({} remaining) for {}",
                    channel, remainingFailures - 1, recipient);
            return DeliveryResult.failed(channel.name() + "_TRANSIENT_FAILURE");
        }
        sentHistory.add(new SentMessage(channel, recipient, message));
        LOG.info("Dispatched {} notification to {}: {}", channel, recipient, message);
        return DeliveryResult.ok();
    }

    public void setChannelDown(final NotificationChannel channel, final boolean down) {
        channelDown.get(channel).set(down);
    }

    public boolean isChannelDown(final NotificationChannel channel) {
        return channelDown.get(channel).get();
    }

    public void failNextAttempts(final NotificationChannel channel, final int failures) {
        failNextCount.get(channel).set(Math.max(0, failures));
    }

    public Map<String, Boolean> statusSnapshot() {
        final Map<String, Boolean> status = new java.util.LinkedHashMap<>();
        for (final NotificationChannel channel : NotificationChannel.values()) {
            status.put(channel.name(), channelDown.get(channel).get());
        }
        return status;
    }

    public List<SentMessage> sentHistory() {
        return List.copyOf(sentHistory);
    }

    public void reset() {
        for (final NotificationChannel channel : NotificationChannel.values()) {
            channelDown.get(channel).set(false);
            failNextCount.get(channel).set(0);
        }
        sentHistory.clear();
    }

    public record SentMessage(NotificationChannel channel, String recipient, String message) {
    }
}
