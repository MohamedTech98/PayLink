package com.paylink.integration;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Schedules exactly three status checks at elapsed T+1, T+5 and T+15 minutes.
 * When SQL Server is available, task timestamps are persisted and can be resumed after restart.
 */
public final class UnknownPaymentRetryScheduler {

    private static final List<Duration> DEFAULT_ELAPSED_TIMES = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15));
    private final ScheduledExecutorService executor;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Supplier<List<Duration>> elapsedTimesSupplier;
    private final Set<String> activePayments = ConcurrentHashMap.newKeySet();
    private final String instanceId = java.util.UUID.randomUUID().toString();

    /** Constructor retained for focused unit tests without a database. */
    public UnknownPaymentRetryScheduler(final ScheduledExecutorService executor) {
        this(executor, null, Clock.systemUTC(), () -> DEFAULT_ELAPSED_TIMES);
    }

    public UnknownPaymentRetryScheduler(
            final ScheduledExecutorService executor, final JdbcTemplate jdbc, final Clock clock) {
        this(executor, jdbc, clock, () -> DEFAULT_ELAPSED_TIMES);
    }

    /** Runtime-configured constructor; a fresh schedule is read for each newly Unknown payment. */
    public UnknownPaymentRetryScheduler(
            final ScheduledExecutorService executor,
            final JdbcTemplate jdbc,
            final Clock clock,
            final Supplier<List<Duration>> elapsedTimesSupplier) {
        this.executor = java.util.Objects.requireNonNull(executor, "executor");
        this.jdbc = jdbc;
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.elapsedTimesSupplier = java.util.Objects.requireNonNull(elapsedTimesSupplier, "elapsedTimesSupplier");
    }

    /** Compatibility API for handlers that do not need the persisted attempt number. */
    public void schedule(
            final BillerPort biller, final String paymentReference,
            final Consumer<BillerStatusResponse> resultHandler) {
        scheduleWithAttempts(biller, paymentReference, (attempt, result) -> resultHandler.accept(result));
    }

    /** Schedules pending DB tasks and supplies the stable one-based attempt number to the handler. */
    public void scheduleWithAttempts(
            final BillerPort biller, final String paymentReference,
            final BiConsumer<Integer, BillerStatusResponse> resultHandler) {
        if (!activePayments.add(paymentReference)) {
            return;
        }
        final List<TaskSchedule> tasks;
        try {
            if (jdbc == null) {
                tasks = inMemoryTasks();
            } else {
                tasks = ensureAndLoadPersistedTasks(paymentReference);
            }
            if (tasks.isEmpty()) {
                activePayments.remove(paymentReference);
                return;
            }
            scheduleTasks(biller, paymentReference, resultHandler, tasks);
        } catch (RuntimeException exception) {
            activePayments.remove(paymentReference);
            throw exception;
        }
    }

    private List<TaskSchedule> inMemoryTasks() {
        final java.time.Instant now = clock.instant();
        final List<Duration> elapsedTimes = configuredElapsedTimes();
        final List<TaskSchedule> tasks = new ArrayList<>();
        for (int i = 0; i < elapsedTimes.size(); i++) {
            tasks.add(new TaskSchedule(i + 1, now.plus(elapsedTimes.get(i))));
        }
        return tasks;
    }

    private List<TaskSchedule> ensureAndLoadPersistedTasks(final String paymentReference) {
        final List<java.util.UUID> paymentIds = jdbc.query("""
                SELECT payment_id FROM paylink.payments WHERE payment_reference = ?
                """, (rs, rowNum) -> rs.getObject(1, java.util.UUID.class), paymentReference);
        if (paymentIds.isEmpty()) {
            return List.of();
        }
        final java.util.UUID paymentId = paymentIds.get(0);
        final java.time.Instant scheduledAt = clock.instant();
        final List<Duration> elapsedTimes = configuredElapsedTimes();
        for (int i = 0; i < elapsedTimes.size(); i++) {
            final int attemptNumber = i + 1;
            final java.time.Instant dueAt = scheduledAt.plus(elapsedTimes.get(i));
            jdbc.update("""
                    IF NOT EXISTS (
                        SELECT 1 FROM paylink.requery_tasks
                        WHERE payment_id = ? AND attempt_number = ?
                    )
                    INSERT INTO paylink.requery_tasks
                        (requery_task_id, payment_id, attempt_number, due_at, status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, 'SCHEDULED', ?, NULL)
                    """, paymentId, attemptNumber, java.util.UUID.randomUUID(), paymentId,
                    attemptNumber, Timestamp.from(dueAt), Timestamp.from(scheduledAt));
        }
        return jdbc.query("""
                SELECT attempt_number, due_at
                FROM paylink.requery_tasks
                WHERE payment_id = ? AND status = 'SCHEDULED'
                ORDER BY attempt_number
                """, (rs, rowNum) -> new TaskSchedule(rs.getInt("attempt_number"),
                rs.getTimestamp("due_at").toInstant()), paymentId);
    }

    private List<Duration> configuredElapsedTimes() {
        final List<Duration> configured = List.copyOf(elapsedTimesSupplier.get());
        if (configured.size() != 3 || configured.stream().anyMatch(value -> value == null
                || value.isZero() || value.isNegative())) {
            throw new IllegalStateException("Exactly three positive biller re-query delays must be configured");
        }
        if (!configured.equals(configured.stream().sorted().toList())) {
            throw new IllegalStateException("Biller re-query delays must be in ascending order");
        }
        return configured;
    }

    private void scheduleTasks(
            final BillerPort biller,
            final String paymentReference,
            final BiConsumer<Integer, BillerStatusResponse> resultHandler,
            final List<TaskSchedule> tasks) {
        final AtomicBoolean resolved = new AtomicBoolean(false);
        final AtomicInteger remaining = new AtomicInteger(tasks.size());
        final List<ScheduledFuture<?>> scheduled = new CopyOnWriteArrayList<>();
        try {
            for (TaskSchedule task : tasks.stream().sorted(Comparator.comparingInt(TaskSchedule::attemptNumber)).toList()) {
                final long delay = Math.max(0L, Duration.between(clock.instant(), task.dueAt()).toMillis());
                final PaymentStatusQueryCommand command = new PaymentStatusQueryCommand(
                        biller, paymentReference, result -> {
                            resultHandler.accept(task.attemptNumber(), result);
                            final String taskStatus;
                            if (isFinal(result)) {
                                taskStatus = "RESOLVED";
                            } else {
                                taskStatus = "INCONCLUSIVE";
                            }
                            updateTaskStatus(paymentReference, task.attemptNumber(), taskStatus);
                            if (isFinal(result)) {
                                resolved.set(true);
                                scheduled.forEach(future -> future.cancel(false));
                                cancelOutstandingTasks(paymentReference);
                                activePayments.remove(paymentReference);
                            }
                        });
                final ScheduledFuture<?> future = executor.schedule(() -> {
                    try {
                        if (!resolved.get() && claimTask(paymentReference, task.attemptNumber())) {
                            command.run();
                        }
                    } finally {
                        if (remaining.decrementAndGet() == 0) {
                            activePayments.remove(paymentReference);
                        }
                    }
                }, delay, TimeUnit.MILLISECONDS);
                scheduled.add(future);
            }
        } catch (RuntimeException exception) {
            activePayments.remove(paymentReference);
            scheduled.forEach(future -> future.cancel(false));
            throw exception;
        }
    }

    private boolean claimTask(final String paymentReference, final int attemptNumber) {
        if (jdbc == null) {
            return true;
        }
        final java.time.Instant now = clock.instant();
        final java.time.Instant leaseUntil = now.plusSeconds(60);
        final int claimed = jdbc.update("""
                UPDATE t
                SET claimed_by = ?, claimed_until = ?, updated_at = ?
                FROM paylink.requery_tasks t
                JOIN paylink.payments p ON p.payment_id = t.payment_id
                WHERE p.payment_reference = ?
                  AND t.attempt_number = ?
                  AND t.status = 'SCHEDULED'
                  AND (t.claimed_until IS NULL OR t.claimed_until < ? OR t.claimed_by = ?)
                """, instanceId, Timestamp.from(leaseUntil), Timestamp.from(now),
                paymentReference, attemptNumber, Timestamp.from(now), instanceId);
        return claimed == 1;
    }

    private void updateTaskStatus(final String paymentReference, final int attemptNumber, final String status) {
        if (jdbc == null) {
            return;
        }
        jdbc.update("""
                UPDATE t SET status = ?, updated_at = SYSUTCDATETIME()
                FROM paylink.requery_tasks t
                JOIN paylink.payments p ON p.payment_id = t.payment_id
                WHERE p.payment_reference = ? AND t.attempt_number = ? AND t.status = 'SCHEDULED'
                """, status, paymentReference, attemptNumber);
    }

    private void cancelOutstandingTasks(final String paymentReference) {
        if (jdbc == null) {
            return;
        }
        jdbc.update("""
                UPDATE t SET status = 'CANCELLED', updated_at = SYSUTCDATETIME()
                FROM paylink.requery_tasks t
                JOIN paylink.payments p ON p.payment_id = t.payment_id
                WHERE p.payment_reference = ? AND t.status = 'SCHEDULED'
                """, paymentReference);
    }

    private static boolean isFinal(final BillerStatusResponse result) {
        return result.status() == BillerStatusResponse.Status.SUCCESS
                || result.status() == BillerStatusResponse.Status.FAILED;
    }

    private record TaskSchedule(int attemptNumber, java.time.Instant dueAt) {
    }
}
