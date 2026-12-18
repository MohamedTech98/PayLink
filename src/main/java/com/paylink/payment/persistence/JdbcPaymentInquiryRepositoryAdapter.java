package com.paylink.payment.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.fees.ServiceType;
import com.paylink.payment.PaymentInquiry;
import com.paylink.payment.PaymentInquiryRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** SQL Server implementation for persisted bill inquiry quotes. */
@Repository
public class JdbcPaymentInquiryRepositoryAdapter implements PaymentInquiryRepository {

    private static final TypeReference<Map<String, String>> INPUTS_TYPE = new TypeReference<>() { };
    private static final Duration QUOTE_LIFETIME = Duration.ofMinutes(15);

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcPaymentInquiryRepositoryAdapter(final JdbcTemplate jdbc, final ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public PaymentInquiry save(final PaymentInquiry inquiry) {
        final UUID serviceId = requireServiceId(inquiry.billerCode(), inquiry.serviceType().name());
        final Instant expiresAt = inquiry.createdAt().plus(QUOTE_LIFETIME);
        jdbc.update("""
                INSERT INTO paylink.bill_inquiries
                    (inquiry_id, customer_id, service_id, bill_reference, bill_amount, status,
                     created_at, expires_at, biller_reference, customer_reference, biller_inputs_json,
                     fee_amount, total_amount, currency, description)
                VALUES (?, ?, ?, ?, ?, 'QUOTED', ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, inquiry.id(), inquiry.customerId(), serviceId, inquiry.billerReference(),
                inquiry.billAmount(), timestamp(inquiry.createdAt()), timestamp(expiresAt),
                inquiry.billerReference(), inquiry.customerReference(), writeJson(inquiry.billerInputs()),
                inquiry.feeAmount(), inquiry.totalAmount(), inquiry.currency(), inquiry.description());
        return inquiry;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentInquiry> findByIdAndCustomerId(final UUID inquiryId, final UUID customerId) {
        final List<PaymentInquiry> inquiries = jdbc.query("""
                SELECT i.inquiry_id, i.customer_id, b.biller_code, s.service_type,
                       i.bill_reference, i.biller_reference, i.customer_reference, i.biller_inputs_json,
                       i.bill_amount, i.fee_amount, i.total_amount, i.currency, i.description, i.created_at
                FROM paylink.bill_inquiries i
                JOIN paylink.services s ON s.service_id = i.service_id
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE i.inquiry_id = ? AND i.customer_id = ?
                  AND i.bill_amount IS NOT NULL
                  AND (i.expires_at IS NULL OR i.expires_at > SYSUTCDATETIME())
                """, inquiryRowMapper(), inquiryId, customerId);
        return inquiries.stream().findFirst();
    }

    private RowMapper<PaymentInquiry> inquiryRowMapper() {
        return (rs, rowNum) -> new PaymentInquiry(
                rs.getObject("inquiry_id", UUID.class),
                rs.getObject("customer_id", UUID.class),
                rs.getString("biller_code"),
                rs.getString("service_type"),
                ServiceType.valueOf(rs.getString("service_type").trim().toUpperCase(java.util.Locale.ROOT)),
                nullableOrFallback(rs.getString("biller_reference"), rs.getString("bill_reference")),
                nullableOrFallback(rs.getString("customer_reference"), rs.getString("bill_reference")),
                readInputs(rs.getString("biller_inputs_json")),
                rs.getBigDecimal("bill_amount"),
                rs.getBigDecimal("fee_amount"),
                rs.getBigDecimal("total_amount"),
                rs.getString("currency"),
                rs.getString("description"),
                instant(rs, "created_at"));
    }

    private UUID requireServiceId(final String billerCode, final String serviceType) {
        final List<UUID> ids = jdbc.query("""
                SELECT s.service_id
                FROM paylink.services s
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE UPPER(b.biller_code) = UPPER(?)
                  AND UPPER(s.service_type) = UPPER(?)
                  AND UPPER(b.status) = 'ACTIVE'
                  AND UPPER(s.status) = 'ACTIVE'
                """, (rs, rowNum) -> rs.getObject(1, UUID.class), billerCode, serviceType);
        if (ids.isEmpty()) {
            throw new IllegalStateException("No active database service matches " + billerCode + "/" + serviceType);
        }
        return ids.get(0);
    }

    private String writeJson(final Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize biller inquiry inputs", exception);
        }
    }

    private Map<String, String> readInputs(final String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, INPUTS_TYPE);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Persisted bill inquiry inputs are not valid JSON", exception);
        }
    }

    private static String nullableOrFallback(final String preferred, final String fallback) {
        if (preferred == null || preferred.isBlank()) {
            return fallback;
        }
        return preferred;
    }

    private static Timestamp timestamp(final Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.from(instant);
    }

    private static Instant instant(final ResultSet rs, final String column) throws SQLException {
        final Timestamp value = rs.getTimestamp(column);
        if (value == null) {
            return null;
        }
        return value.toInstant();
    }
}
