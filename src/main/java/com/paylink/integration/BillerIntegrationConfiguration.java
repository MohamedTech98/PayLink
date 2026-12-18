package com.paylink.integration;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.paylink.shared.config.SystemConfigService;

@Configuration
public class BillerIntegrationConfiguration {
    @Bean
    public BillerAdapterFactory billerAdapterFactory(
            final SystemConfigService config,
            @Value("${paylink.biller.timeout-seconds:10}") final int timeoutSeconds,
            @Value("${paylink.billers.electroco.url:http://localhost:8081}") final URI electroUrl,
            @Value("${paylink.billers.aquaco.url:http://localhost:8082}") final URI aquaUrl,
            @Value("${paylink.billers.topupnet.url:http://localhost:8083}") final URI topupUrl,
            @Value("${ELECTROCO_SIGNING_SECRET:${paylink.billers.electroco.signing-secret:}}")
                    final String signingSecret) {
        final Supplier<Duration> timeout = () -> Duration.ofSeconds(
                config.getInt("biller.timeout_seconds", timeoutSeconds));
        return new BillerAdapterFactory(Map.of(
                "ELECTROCO", new ElectroCoAdapter(electroUrl, timeout, signingSecret),
                "AQUACO", new AquaCoAdapter(aquaUrl, timeout),
                "TOPUPNET", new TopUpNetAdapter(topupUrl, timeout)));
    }

    @Bean(destroyMethod = "shutdown")
    public ScheduledExecutorService billerRetryExecutor() {
        return Executors.newScheduledThreadPool(2);
    }

    @Bean
    public UnknownPaymentRetryScheduler unknownPaymentRetryScheduler(
            final ScheduledExecutorService billerRetryExecutor,
            final org.springframework.jdbc.core.JdbcTemplate jdbc,
            final java.time.Clock clock,
            final SystemConfigService config) {
        return new UnknownPaymentRetryScheduler(billerRetryExecutor, jdbc, clock,
                () -> parseRequeryDelays(config.getString("requery.delays_minutes", "1,5,15")));
    }

    private static List<Duration> parseRequeryDelays(final String configured) {
        try {
            final List<Duration> values = java.util.Arrays.stream(configured.split(","))
                    .map(String::trim).map(Long::parseLong).map(Duration::ofMinutes).toList();
            if (values.size() != 3 || values.stream().anyMatch(value -> value.isZero() || value.isNegative())
                    || !values.equals(values.stream().sorted().toList())) {
                throw new IllegalStateException("requery.delays_minutes must contain three ascending positive values");
            }
            return values;
        } catch (NumberFormatException | NullPointerException exception) {
            throw new IllegalStateException("requery.delays_minutes must be a comma-separated list of three integers",
                    exception);
        }
    }
}
