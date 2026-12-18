package com.paylink.shared.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.shared.config.SystemConfigService;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final byte[] secretBytes;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final SystemConfigService configService;
    private final int defaultTtlMinutes;

    @Autowired
    public JwtTokenService(
            @Value("${paylink.auth.jwt-secret:paylink-local-dev-jwt-secret-key-at-least-32-bytes-long}")
            final String secret,
            @Value("${paylink.auth.token-ttl-minutes:60}") final int defaultTtlMinutes,
            final ObjectMapper objectMapper,
            final Clock clock,
            final SystemConfigService configService) {
        if (secret == null || secret.trim().length() < 16) {
            throw new IllegalArgumentException("paylink.auth.jwt-secret must be at least 16 characters");
        }
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.defaultTtlMinutes = defaultTtlMinutes;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.configService = configService;
    }

    public JwtTokenService(
            final String secret,
            final int ttlMinutes,
            final ObjectMapper objectMapper,
            final Clock clock) {
        this(secret, ttlMinutes, objectMapper, clock, null);
    }

    public IssuedToken issueToken(
            final UUID userId, final String role, final String phone, final String fullName) {
        final Instant now = clock.instant();
        final int ttlMinutes = resolveTtlMinutes();
        final Instant expiresAt = now.plusSeconds((long) ttlMinutes * 60L);

        final Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", userId.toString());
        payload.put("role", role);
        payload.put("phone", phone);
        payload.put("fullName", fullName);
        payload.put("iat", now.getEpochSecond());
        payload.put("exp", expiresAt.getEpochSecond());

        final String encodedHeader = encodeJson(header);
        final String encodedPayload = encodeJson(payload);
        final String signingInput = encodedHeader + "." + encodedPayload;
        final String signature = sign(signingInput);
        return new IssuedToken(signingInput + "." + signature, expiresAt);
    }

    public Optional<TokenClaims> verify(final String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        final String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        final String signingInput = parts[0] + "." + parts[1];
        final String expectedSignature = sign(signingInput);
        if (!MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        try {
            final byte[] decoded = URL_DECODER.decode(parts[1]);
            final Map<String, Object> claims = objectMapper.readValue(decoded, MAP_TYPE);
            final Object subObj = claims.get("sub");
            final Object roleObj = claims.get("role");
            final Object expObj = claims.get("exp");
            if (subObj == null || roleObj == null || !(expObj instanceof Number expNum)) {
                return Optional.empty();
            }
            final Instant expiresAt = Instant.ofEpochSecond(expNum.longValue());
            if (!expiresAt.isAfter(clock.instant())) {
                return Optional.empty();
            }
            final UUID userId = UUID.fromString(subObj.toString());
            final String phone = asString(claims.get("phone"));
            final String fullName = asString(claims.get("fullName"));
            return Optional.of(new TokenClaims(userId, roleObj.toString(), phone, fullName, expiresAt));
        } catch (IllegalArgumentException | java.io.IOException exception) {
            return Optional.empty();
        }
    }

    private int resolveTtlMinutes() {
        if (configService == null) {
            return defaultTtlMinutes;
        }
        final int configured = configService.getInt("auth.token_ttl_minutes", defaultTtlMinutes);
        if (configured <= 0) {
            return defaultTtlMinutes;
        }
        return configured;
    }

    private String encodeJson(final Map<String, Object> value) {
        try {
            return URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(value));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Failed to serialize JWT segment", exception);
        }
    }

    private String sign(final String signingInput) {
        try {
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            return URL_ENCODER.encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HmacSHA256 algorithm unavailable", exception);
        }
    }

    private static String asString(final Object value) {
        if (value == null) {
            return "";
        }
        return value.toString();
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }

    public record TokenClaims(UUID userId, String role, String phone, String fullName, Instant expiresAt) {
    }
}
