package com.paylink.notifications;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class MessageTemplateService {

    private static final Map<String, String> DEFAULT_TEMPLATES = Map.of(
            "PAYMENT_COMPLETED:SMS",
            "PayLink receipt: Paid {amount} EGP to {biller} (Fee: {fee} EGP, Total: {total} EGP). Ref: {reference}.",
            "PAYMENT_COMPLETED:PUSH",
            "Payment {reference} completed for {biller}: {amount} EGP + {fee} EGP fee (Total {total} EGP).",
            "PAYMENT_COMPLETED:EMAIL",
            "Your PayLink payment {reference} to {biller} for {amount} EGP (fee {fee} EGP) succeeded.",
            "PAYMENT_FAILED:SMS",
            "PayLink notice: Payment {reference} to {biller} ({total} EGP) failed ({reason}). Funds released.",
            "PAYMENT_FAILED:PUSH",
            "Payment {reference} to {biller} failed: {reason}. Held amount {total} EGP returned.",
            "PAYMENT_FAILED:EMAIL",
            "Payment {reference} to {biller} for {total} EGP failed ({reason}). Any hold was released.",
            "REFUND_APPROVED:SMS",
            "PayLink refund approved for payment {reference}: {total} EGP credited to your wallet.",
            "REFUND_APPROVED:PUSH",
            "Refund approved for {reference}. {total} EGP has been credited back to your wallet.",
            "REFUND_REJECTED:SMS",
            "PayLink refund request for {reference} was rejected: {reason}.",
            "REFUND_REJECTED:PUSH",
            "Refund request for {reference} was declined: {reason}."
    );

    private final JdbcTemplate jdbc;

    public MessageTemplateService() {
        this.jdbc = null;
    }

    @Autowired(required = false)
    public MessageTemplateService(final JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String render(
            final String eventType,
            final NotificationChannel channel,
            final String language,
            final String billerCode,
            final BigDecimal amount,
            final BigDecimal fee,
            final BigDecimal total,
            final String reference,
            final String reason) {
        final String template = findTemplate(eventType, channel, language);
        return template
                .replace("{biller}", safe(billerCode, "PayLink"))
                .replace("{amount}", money(amount))
                .replace("{fee}", money(fee))
                .replace("{total}", money(total))
                .replace("{reference}", safe(reference, ""))
                .replace("{reason}", safe(reason, "N/A"));
    }

    private String findTemplate(
            final String eventType, final NotificationChannel channel, final String language) {
        if (jdbc != null) {
            final Optional<String> dbTemplate = queryTemplate(eventType, channel.name(), language);
            if (dbTemplate.isPresent()) {
                return dbTemplate.get();
            }
            if (!"en".equalsIgnoreCase(language)) {
                final Optional<String> fallback = queryTemplate(eventType, channel.name(), "en");
                if (fallback.isPresent()) {
                    return fallback.get();
                }
            }
        }
        return DEFAULT_TEMPLATES.getOrDefault(
                eventType + ":" + channel.name(),
                "PayLink update for {reference}: {biller} {total} EGP ({reason})");
    }

    private Optional<String> queryTemplate(
            final String eventType, final String channel, final String language) {
        final List<String> rows = jdbc.query("""
                SELECT TOP (1) body
                FROM paylink.message_templates
                WHERE UPPER(event_type) = UPPER(?)
                  AND UPPER(channel) = UPPER(?)
                  AND LOWER(language) = LOWER(?)
                """, (rs, rowNum) -> rs.getString(1), eventType, channel, language);
        return rows.stream().findFirst();
    }

    private static String safe(final String value, final String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value;
    }

    private static String money(final BigDecimal value) {
        if (value == null) {
            return "0.00";
        }
        return value.toPlainString();
    }
}
