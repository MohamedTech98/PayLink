package com.paylink.integration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.mockito.ArgumentCaptor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class UnknownPaymentRetrySchedulerTest {
    @Test
    void doesNotScheduleDuplicateRetrySequencesForTheSamePayment() {
        final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        final ScheduledFuture<?> future = mock(ScheduledFuture.class);
        doReturn(future).when(executor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
        final UnknownPaymentRetryScheduler scheduler = new UnknownPaymentRetryScheduler(executor);
        final BillerPort biller = new AquaCoAdapter(URI.create("http://localhost:8082"), Duration.ofSeconds(1));

        scheduler.schedule(biller, "PAY-RETRY-1", ignored -> { });
        scheduler.schedule(biller, "PAY-RETRY-1", ignored -> { });

        verify(executor, times(3)).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void usesRuntimeConfiguredRetryDelaysForNewUnknownPayments() {
        final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        final ScheduledFuture<?> future = mock(ScheduledFuture.class);
        doReturn(future).when(executor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
        final List<Duration> configured = List.of(
                Duration.ofMinutes(2), Duration.ofMinutes(4), Duration.ofMinutes(8));
        final UnknownPaymentRetryScheduler scheduler = new UnknownPaymentRetryScheduler(
                executor, null, Clock.fixed(Instant.parse("2026-12-18T08:00:00Z"), ZoneOffset.UTC),
                () -> configured);
        final BillerPort biller = new AquaCoAdapter(URI.create("http://localhost:8082"), Duration.ofSeconds(1));

        scheduler.schedule(biller, "PAY-RETRY-CONFIGURED", ignored -> { });

        final ArgumentCaptor<Long> delays = ArgumentCaptor.forClass(Long.class);
        verify(executor, times(3)).schedule(any(Runnable.class), delays.capture(), eq(TimeUnit.MILLISECONDS));
        assertThat(delays.getAllValues()).containsExactly(120_000L, 240_000L, 480_000L);
    }

}
