package com.paylink.shared.config;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paylink")
public record PayLinkProperties(
        Limits limits,
        Fees fees,
        Commission commission,
        Velocity velocity,
        Biller biller,
        Notifications notifications) {

    public record Limits(
            BigDecimal basicDaily,
            BigDecimal verifiedDaily,
            BigDecimal singleMin,
            BigDecimal singleMax) {
    }

    public record Fees(
            BigDecimal electricityWaterFixed,
            BigDecimal mobilePercentage,
            BigDecimal mobileMin,
            BigDecimal internetThreshold,
            BigDecimal internetLow,
            BigDecimal internetHigh) {
    }

    public record Commission(BigDecimal agentRate) {
    }

    public record Velocity(
            int maxPayments,
            int windowSeconds,
            int blockMinutes) {
    }

    public record Biller(
            int timeoutSeconds,
            List<Integer> retryIntervalsMinutes) {

        public Biller {
            if (retryIntervalsMinutes != null) {
                retryIntervalsMinutes = List.copyOf(retryIntervalsMinutes);
            }
        }
    }

    public record Notifications(int maxRetries) {
    }
}
