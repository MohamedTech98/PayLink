package com.paylink.fraud;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

public class VelocityRule {

    private final int maxAttempts;
    private final Duration window;
    private final Duration blockDuration;
    private final ConcurrentHashMap<String, Deque<Instant>> attemptsByAccount = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> blockedUntilByAccount = new ConcurrentHashMap<>();

    public VelocityRule(final int maxAttempts, final Duration window, final Duration blockDuration) {
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("maxAttempts must be positive");
        }
        if (window == null || window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window must be positive");
        }
        if (blockDuration == null || blockDuration.isNegative() || blockDuration.isZero()) {
            throw new IllegalArgumentException("blockDuration must be positive");
        }
        this.maxAttempts = maxAttempts;
        this.window = window;
        this.blockDuration = blockDuration;
    }

    public VelocityDecision evaluate(final String accountId, final Instant timestamp) {
        if (accountId == null || accountId.isBlank()) {
            throw new IllegalArgumentException("accountId must not be blank");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("timestamp must not be null");
        }
        final Deque<Instant> attempts = attemptsByAccount.computeIfAbsent(accountId, key -> new ArrayDeque<>());
        synchronized (attempts) {
            final Instant blockedUntil = blockedUntilByAccount.get(accountId);
            if (blockedUntil != null) {
                if (timestamp.isBefore(blockedUntil)) {
                    return new VelocityDecision(false, blockedUntil);
                }
                blockedUntilByAccount.remove(accountId);
            }

            final Instant windowStart = timestamp.minus(window);
            while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(windowStart)) {
                attempts.pollFirst();
            }

            if (attempts.size() >= maxAttempts) {
                final Instant newBlockedUntil = timestamp.plus(blockDuration);
                blockedUntilByAccount.put(accountId, newBlockedUntil);
                return new VelocityDecision(false, newBlockedUntil);
            }

            attempts.addLast(timestamp);
            return new VelocityDecision(true, null);
        }
    }
}
