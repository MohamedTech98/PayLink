package com.paylink.fees;

import com.paylink.shared.audit.AuditLogService;
import com.paylink.shared.config.SystemConfigService;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Admin endpoint for validated, live system configuration values stored in paylink.system_configs. */
@RestController
@RequestMapping("/api/admin/config")
public class SystemConfigurationAdminController {

    private static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry("limits.single.min", "5.00"),
            Map.entry("limits.single.max", "10000.00"),
            Map.entry("limits.daily.basic", "5000.00"),
            Map.entry("limits.daily.verified", "30000.00"),
            Map.entry("commission.agent_rate", "0.40"),
            Map.entry("velocity.max_payments", "5"),
            Map.entry("velocity.window_seconds", "60"),
            Map.entry("velocity.block_minutes", "10"),
            Map.entry("biller.timeout_seconds", "10"),
            Map.entry("topupnet.callback_wait_minutes", "30"),
            Map.entry("idempotency.retention_hours", "24"),
            Map.entry("requery.delays_minutes", "1,5,15"),
            Map.entry("auth.token_ttl_minutes", "60"),
            Map.entry("notification.max_retries", "3"),
            Map.entry("notification.retry_delay_seconds", "1"),
            Map.entry("notification.channels.PAYMENT_COMPLETED", "SMS,PUSH"),
            Map.entry("notification.channels.PAYMENT_FAILED", "SMS,PUSH"));
    private static final Set<String> EDITABLE_KEYS = DEFAULTS.keySet();

    private final SystemConfigService config;
    private final AuditLogService audit;
    private final HttpServletRequest request;

    public SystemConfigurationAdminController(
            final SystemConfigService config,
            final AuditLogService audit,
            final HttpServletRequest request) {
        this.config = config;
        this.audit = audit;
        this.request = request;
    }

    @GetMapping
    public java.util.List<ConfigValue> listAll() {
        requireAdmin();
        return EDITABLE_KEYS.stream().sorted()
                .map(key -> new ConfigValue(key, config.getString(key, DEFAULTS.get(key))))
                .toList();
    }

    @GetMapping("/{key}")
    public ConfigValue getValue(@PathVariable final String key) {
        requireAdmin();
        final String defaultValue = DEFAULTS.get(key);
        if (defaultValue == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown editable configuration key");
        }
        return new ConfigValue(key, config.getString(key, defaultValue));
    }

    @PutMapping("/{key}")
    @Transactional
    public ConfigValue updateValue(
            @PathVariable final String key, @RequestBody final ConfigUpdateRequest body) {
        final UUID actorId = requireAdmin();
        if (!EDITABLE_KEYS.contains(key)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown or non-editable configuration key");
        }
        if (body.value() == null || body.value().isBlank()
                || body.reason() == null || body.reason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Both value and reason are required");
        }
        final String oldValue = config.getString(key, DEFAULTS.get(key));
        validateValue(key, body.value().trim());
        config.upsert(key, body.value().trim(), actorId);
        audit.recordAdminAction(actorId, "SYSTEM_CONFIG_UPDATED", "SYSTEM_CONFIG",
                UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)), body.reason().trim(),
                "key=" + key + "; oldValue=" + oldValue + "; newValue=" + body.value().trim());
        return new ConfigValue(key, body.value().trim());
    }

    private void validateValue(final String key, final String rawValue) {
        try {
            switch (key) {
                case "limits.single.min", "limits.single.max", "limits.daily.basic", "limits.daily.verified" -> {
                    final BigDecimal value = new BigDecimal(rawValue);
                    requireDecimal(value, 2, true, key);
                    final String otherKey = switch (key) {
                        case "limits.single.min" -> "limits.single.max";
                        case "limits.single.max" -> "limits.single.min";
                        case "limits.daily.basic" -> "limits.daily.verified";
                        default -> "limits.daily.basic";
                    };
                    final BigDecimal other = new BigDecimal(config.getString(otherKey, DEFAULTS.get(otherKey)));
                    if (key.equals("limits.single.min") && value.compareTo(other) > 0
                            || key.equals("limits.single.max") && value.compareTo(other) < 0
                            || key.equals("limits.daily.basic") && value.compareTo(other) > 0
                            || key.equals("limits.daily.verified") && value.compareTo(other) < 0) {
                        throw new IllegalArgumentException("This value would make the configured range invalid");
                    }
                }
                case "commission.agent_rate" -> {
                    final BigDecimal value = new BigDecimal(rawValue);
                    requireDecimal(value, 4, false, key);
                    if (value.compareTo(BigDecimal.ONE) > 0) {
                        throw new IllegalArgumentException("Commission rate must be between 0 and 1");
                    }
                }
                case "velocity.max_payments" -> requireInteger(rawValue, 1, 1000, key);
                case "velocity.window_seconds" -> requireInteger(rawValue, 1, 3600, key);
                case "velocity.block_minutes" -> requireInteger(rawValue, 1, 1440, key);
                case "biller.timeout_seconds" -> requireInteger(rawValue, 1, 60, key);
                case "topupnet.callback_wait_minutes" -> requireInteger(rawValue, 1, 1440, key);
                case "idempotency.retention_hours" -> requireInteger(rawValue, 1, 168, key);
                case "requery.delays_minutes" -> validateRequeryDelays(rawValue);
                case "auth.token_ttl_minutes" -> requireInteger(rawValue, 1, 1440, key);
                case "notification.max_retries" -> requireInteger(rawValue, 0, 10, key);
                case "notification.retry_delay_seconds" -> requireInteger(rawValue, 0, 300, key);
                case "notification.channels.PAYMENT_COMPLETED",
                        "notification.channels.PAYMENT_FAILED" -> validateChannels(rawValue);
                default -> throw new IllegalArgumentException("Configuration key is not editable");
            }
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Configuration value must be numeric", exception);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage(), exception);
        }
    }

    private static void requireDecimal(
            final BigDecimal value, final int maximumScale, final boolean strictlyPositive, final String key) {
        if (value.scale() > maximumScale || value.signum() < 0
                || strictlyPositive && value.signum() == 0) {
            throw new IllegalArgumentException(key + " must be non-negative and have at most "
                    + maximumScale + " decimal places");
        }
    }

    private static void requireInteger(
            final String rawValue, final int minimum, final int maximum, final String key) {
        final int value = Integer.parseInt(rawValue);
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException(key + " must be between " + minimum + " and " + maximum);
        }
    }

    private static void validateRequeryDelays(final String rawValue) {
        final String[] parts = rawValue.split(",", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("requery.delays_minutes must contain exactly three values");
        }
        int previous = 0;
        for (String part : parts) {
            final int current = Integer.parseInt(part.trim());
            if (current < 1 || current > 1440 || current <= previous) {
                throw new IllegalArgumentException(
                        "requery.delays_minutes must contain three ascending values from 1 to 1440");
            }
            previous = current;
        }
    }

    private static void validateChannels(final String rawValue) {
        final String[] parts = rawValue.split(",", -1);
        for (final String part : parts) {
            final String ch = part.trim().toUpperCase(java.util.Locale.ROOT);
            if (!Set.of("SMS", "PUSH", "EMAIL").contains(ch)) {
                throw new IllegalArgumentException("Notification channels must be a subset of SMS,PUSH,EMAIL");
            }
        }
    }

    private UUID requireAdmin() {
        final Principal principal = request.getUserPrincipal();
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        final UUID actorId;
        try {
            actorId = UUID.fromString(principal.getName());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Authenticated principal name must be the user's UUID", exception);
        }
        if (!request.isUserInRole("ADMIN") && !request.isUserInRole("ROLE_ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator role is required");
        }
        return actorId;
    }

    public record ConfigUpdateRequest(String value, String reason) {
    }

    public record ConfigValue(String key, String value) {
    }
}
