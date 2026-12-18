package com.paylink.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Catalog use cases. The Spring application uses the SQL Server-backed constructor; the no-arg
 * constructor remains for isolated unit tests that intentionally exercise the domain behavior.
 */
@Service
public class BillerCatalogService {

    private static final TypeReference<List<String>> REQUIRED_FIELDS_TYPE = new TypeReference<>() { };

    private final Map<String, BillerDefinition> inMemoryBillers;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public BillerCatalogService() {
        this.inMemoryBillers = new ConcurrentHashMap<>();
        this.jdbc = null;
        this.objectMapper = null;
        seedDefaults();
    }

    @Autowired(required = false)
    public BillerCatalogService(final JdbcTemplate jdbc, final ObjectMapper objectMapper) {
        this.inMemoryBillers = null;
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<BillerDefinition> listActiveBillers() {
        if (jdbc != null) {
            final List<BillerRow> rows = jdbc.query("""
                    SELECT biller_id, biller_code, biller_name, integration_protocol, status
                    FROM paylink.billers
                    WHERE UPPER(status) = 'ACTIVE'
                    ORDER BY biller_code
                    """, this::mapBillerRow);
            return rows.stream().map(row -> toDefinition(row, true)).toList();
        }
        return inMemoryBillers.values().stream().filter(BillerDefinition::active)
                .map(biller -> new BillerDefinition(biller.code(), biller.name(), biller.protocol(), true,
                        biller.services().stream().filter(BillerServiceDefinition::active).toList()))
                .sorted(Comparator.comparing(BillerDefinition::code)).toList();
    }

    @Transactional(readOnly = true)
    public List<BillerDefinition> listAllBillers() {
        if (jdbc != null) {
            final List<BillerRow> rows = jdbc.query("""
                    SELECT biller_id, biller_code, biller_name, integration_protocol, status
                    FROM paylink.billers
                    ORDER BY biller_code
                    """, this::mapBillerRow);
            return rows.stream().map(row -> toDefinition(row, false)).toList();
        }
        return inMemoryBillers.values().stream()
                .sorted(Comparator.comparing(BillerDefinition::code)).toList();
    }

    @Transactional(readOnly = true)
    public Optional<BillerDefinition> find(final String code) {
        if (jdbc != null) {
            final List<BillerRow> rows = jdbc.query("""
                    SELECT biller_id, biller_code, biller_name, integration_protocol, status
                    FROM paylink.billers WHERE UPPER(biller_code) = UPPER(?)
                    """, this::mapBillerRow, normalize(code));
            return rows.stream().findFirst().map(row -> toDefinition(row, false));
        }
        return Optional.ofNullable(inMemoryBillers.get(normalize(code)));
    }

    /** Returns an active biller or rejects an unknown/disabled biller. */
    public BillerDefinition requireActiveBiller(final String code) {
        return find(code).filter(BillerDefinition::active)
                .orElseThrow(() -> new IllegalArgumentException("Biller is unknown or disabled: " + code));
    }

    /** Lists only enabled services belonging to an enabled biller. */
    public List<BillerServiceDefinition> listActiveServices(final String billerCode) {
        return requireActiveBiller(billerCode).services().stream()
                .filter(BillerServiceDefinition::active)
                .sorted(Comparator.comparing(BillerServiceDefinition::code)).toList();
    }

    @Transactional
    public BillerDefinition addOrReplace(final BillerDefinition biller) {
        validateBiller(biller);
        if (jdbc == null) {
            inMemoryBillers.put(normalize(biller.code()), biller);
            return biller;
        }

        final Instant now = Instant.now();
        final Optional<UUID> existingBillerId = findBillerId(biller.code());
        final boolean exists = existingBillerId.isPresent();
        final UUID billerId = existingBillerId.orElseGet(UUID::randomUUID);
        if (exists) {
            jdbc.update("""
                    UPDATE paylink.billers
                    SET biller_name = ?, integration_protocol = ?, status = ?, updated_at = ?
                    WHERE biller_id = ?
                    """, biller.name(), biller.protocol(), status(biller.active()), timestamp(now), billerId);
        } else {
            jdbc.update("""
                    INSERT INTO paylink.billers
                        (biller_id, biller_name, biller_code, integration_protocol, status, created_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, billerId, biller.name(), normalize(biller.code()), biller.protocol(),
                    status(biller.active()), timestamp(now));
        }

        final List<String> serviceTypes = new ArrayList<>();
        for (BillerServiceDefinition service : biller.services()) {
            final String serviceType = normalize(service.serviceType());
            serviceTypes.add(serviceType);
            persistService(billerId, service, now);
        }
        if (serviceTypes.isEmpty()) {
            jdbc.update("UPDATE paylink.services SET status = ?, updated_at = ? WHERE biller_id = ?",
                    status(false), timestamp(now), billerId);
        } else {
            final String placeholders = String.join(",", serviceTypes.stream().map(ignored -> "?").toList());
            final List<Object> parameters = new ArrayList<>();
            parameters.add(status(false));
            parameters.add(timestamp(now));
            parameters.add(billerId);
            parameters.addAll(serviceTypes);
            jdbc.update("UPDATE paylink.services SET status = ?, updated_at = ? "
                    + "WHERE biller_id = ? AND service_type NOT IN (" + placeholders + ")", parameters.toArray());
        }
        return find(biller.code()).orElseThrow();
    }

    @Transactional
    public BillerDefinition setBillerActive(final String code, final boolean active) {
        if (jdbc == null) {
            return inMemoryBillers.compute(normalize(code), (key, existing) -> {
                if (existing == null) {
                    throw new IllegalArgumentException("Unknown biller: " + code);
                }
                return existing.withActive(active);
            });
        }
        final int changed = jdbc.update("""
                UPDATE paylink.billers SET status = ?, updated_at = ?
                WHERE UPPER(biller_code) = UPPER(?)
                """, status(active), timestamp(Instant.now()), normalize(code));
        if (changed != 1) {
            throw new IllegalArgumentException("Unknown biller: " + code);
        }
        return find(code).orElseThrow();
    }

    @Transactional
    public BillerDefinition setServiceActive(
            final String billerCode, final String serviceCode, final boolean active) {
        if (jdbc == null) {
            return inMemoryBillers.compute(normalize(billerCode), (key, existing) -> {
                if (existing == null) {
                    throw new IllegalArgumentException("Unknown biller: " + billerCode);
                }
                final List<BillerServiceDefinition> updated = existing.services().stream()
                        .map(service -> {
                            if (service.code().equalsIgnoreCase(serviceCode)) {
                                return service.withActive(active);
                            }
                            return service;
                        }).toList();
                if (updated.stream().noneMatch(service -> service.code().equalsIgnoreCase(serviceCode))) {
                    throw new IllegalArgumentException("Unknown service: " + serviceCode);
                }
                return new BillerDefinition(existing.code(), existing.name(), existing.protocol(),
                        existing.active(), updated);
            });
        }
        final int changed = jdbc.update("""
                UPDATE s SET status = ?, updated_at = SYSUTCDATETIME()
                FROM paylink.services s
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE UPPER(b.biller_code) = UPPER(?) AND UPPER(s.service_type) = UPPER(?)
                """, status(active), normalize(billerCode), normalize(serviceCode));
        if (changed != 1) {
            throw new IllegalArgumentException("Unknown biller or service: " + billerCode + "/" + serviceCode);
        }
        return find(billerCode).orElseThrow();
    }

    /** Resolve the database identity for audit records written by the admin controller. */
    public UUID requirePersistentBillerId(final String billerCode) {
        if (jdbc == null) {
            throw new IllegalStateException("Persistent catalog is not configured");
        }
        final List<UUID> ids = jdbc.query("""
                SELECT biller_id FROM paylink.billers WHERE UPPER(biller_code) = UPPER(?)
                """, (rs, rowNum) -> rs.getObject(1, UUID.class), normalize(billerCode));
        return ids.stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown biller: " + billerCode));
    }

    /** Resolve a service identity for audited admin status changes. */
    public UUID requirePersistentServiceId(final String billerCode, final String serviceCode) {
        if (jdbc == null) {
            throw new IllegalStateException("Persistent catalog is not configured");
        }
        final List<UUID> ids = jdbc.query("""
                SELECT s.service_id
                FROM paylink.services s
                JOIN paylink.billers b ON b.biller_id = s.biller_id
                WHERE UPPER(b.biller_code) = UPPER(?) AND UPPER(s.service_type) = UPPER(?)
                """, (rs, rowNum) -> rs.getObject(1, UUID.class),
                normalize(billerCode), normalize(serviceCode));
        return ids.stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown service: " + serviceCode));
    }

    public BillerServiceDefinition requireActiveService(final String billerCode, final String serviceCode) {
        final BillerDefinition biller = requireActiveBiller(billerCode);
        return biller.services().stream()
                .filter(BillerServiceDefinition::active)
                .filter(service -> service.code().equalsIgnoreCase(serviceCode))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Service is unknown or disabled"));
    }

    private BillerDefinition toDefinition(final BillerRow biller, final boolean activeOnly) {
        final List<ServiceRow> services = jdbc.query("""
                SELECT service_name, service_type, minimum_amount, maximum_amount,
                       required_input_fields, status
                FROM paylink.services
                WHERE biller_id = ?
                ORDER BY service_type
                """, (rs, rowNum) -> new ServiceRow(
                rs.getString("service_name"), rs.getString("service_type"),
                rs.getBigDecimal("minimum_amount"), rs.getBigDecimal("maximum_amount"),
                rs.getString("required_input_fields"), "ACTIVE".equalsIgnoreCase(rs.getString("status"))),
                biller.id());
        final List<BillerServiceDefinition> mapped = services.stream()
                .filter(service -> !activeOnly || service.active())
                .map(service -> new BillerServiceDefinition(service.serviceType(), service.name(),
                        service.serviceType(), service.minimumAmount(), service.maximumAmount(),
                        readRequiredFields(service.requiredInputFieldsJson()), service.active()))
                .toList();
        return new BillerDefinition(biller.code(), biller.name(), biller.protocol(),
                "ACTIVE".equalsIgnoreCase(biller.status()), mapped);
    }

    private void persistService(
            final UUID billerId, final BillerServiceDefinition service, final Instant now) {
        final String serviceType = normalize(service.serviceType());
        final UUID serviceId = jdbc.query("""
                SELECT service_id FROM paylink.services
                WHERE biller_id = ? AND UPPER(service_type) = UPPER(?)
                """, rs -> {
                    if (!rs.next()) {
                        return null;
                    }
                    return rs.getObject(1, UUID.class);
                }, billerId, serviceType);
        final UUID feePolicyId = resolveFeePolicyId(serviceType);
        final String fields = writeRequiredFields(service.requiredInputFields());
        if (serviceId == null) {
            jdbc.update("""
                    INSERT INTO paylink.services
                        (service_id, biller_id, fee_policy_id, service_name, service_type,
                         required_input_fields, minimum_amount, maximum_amount, inquiry_supported,
                         status, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)
                    """, UUID.randomUUID(), billerId, feePolicyId, service.name(), serviceType, fields,
                    service.minimumAmount(), service.maximumAmount(), status(service.active()), timestamp(now));
        } else {
            jdbc.update("""
                    UPDATE paylink.services
                    SET fee_policy_id = ?, service_name = ?, required_input_fields = ?,
                        minimum_amount = ?, maximum_amount = ?, status = ?, updated_at = ?
                    WHERE service_id = ?
                    """, feePolicyId, service.name(), fields, service.minimumAmount(),
                    service.maximumAmount(), status(service.active()), timestamp(now), serviceId);
        }
    }

    private UUID resolveFeePolicyId(final String serviceType) {
        final String policyName = switch (serviceType) {
            case "ELECTRICITY" -> "ELECTRICITY_FIXED";
            case "WATER" -> "WATER_FIXED";
            case "MOBILE" -> "MOBILE_PERCENTAGE";
            case "INTERNET" -> "INTERNET_TIERED";
            default -> throw new IllegalArgumentException("Unsupported service type: " + serviceType);
        };
        final List<UUID> ids = jdbc.query("SELECT fee_policy_id FROM paylink.fee_policies WHERE policy_name = ?",
                (rs, rowNum) -> rs.getObject(1, UUID.class), policyName);
        if (ids.isEmpty()) {
            throw new IllegalStateException("Fee policy seed is missing: " + policyName);
        }
        return ids.get(0);
    }

    private Optional<UUID> findBillerId(final String billerCode) {
        final List<UUID> ids = jdbc.query("SELECT biller_id FROM paylink.billers WHERE UPPER(biller_code) = UPPER(?)",
                (rs, rowNum) -> rs.getObject(1, UUID.class), normalize(billerCode));
        return ids.stream().findFirst();
    }

    private BillerRow mapBillerRow(final ResultSet rs, final int rowNum) throws SQLException {
        return new BillerRow(rs.getObject("biller_id", UUID.class), rs.getString("biller_code"),
                rs.getString("biller_name"), rs.getString("integration_protocol"), rs.getString("status"));
    }

    private List<String> readRequiredFields(final String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, REQUIRED_FIELDS_TYPE);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Invalid required_input_fields JSON in catalog", exception);
        }
    }

    private String writeRequiredFields(final List<String> fields) {
        try {
            return objectMapper.writeValueAsString(fields);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize required_input_fields", exception);
        }
    }

    private static void validateBiller(final BillerDefinition biller) {
        if (biller.code().isBlank() || biller.name().isBlank() || biller.protocol().isBlank()) {
            throw new IllegalArgumentException("Biller code, name and protocol are required");
        }
        final long distinct = biller.services().stream().map(service -> normalize(service.code())).distinct().count();
        if (distinct != biller.services().size()) {
            throw new IllegalArgumentException("Service codes must be unique within a biller");
        }
        for (BillerServiceDefinition service : biller.services()) {
            if (service.code().isBlank() || service.name().isBlank() || service.serviceType().isBlank()) {
                throw new IllegalArgumentException("Service code, name and type are required");
            }
            if (service.minimumAmount().compareTo(BigDecimal.ZERO) < 0
                    || service.maximumAmount().compareTo(service.minimumAmount()) < 0) {
                throw new IllegalArgumentException("Invalid service amount range");
            }
            if (service.requiredInputFields().stream().anyMatch(field -> field == null || field.isBlank())) {
                throw new IllegalArgumentException("Required input field names must not be blank");
            }
            if (!normalize(service.code()).equals(normalize(service.serviceType()))) {
                throw new IllegalArgumentException("For the current schema, service code must match service type");
            }
        }
    }

    private void seedDefaults() {
        addOrReplace(new BillerDefinition("ELECTROCO", "ElectroCo", "REST/JSON", true, List.of(
                new BillerServiceDefinition("ELECTRICITY", "Electricity", "ELECTRICITY",
                        new BigDecimal("5.00"), new BigDecimal("10000.00"), List.of("meterNumber"), true))));
        addOrReplace(new BillerDefinition("AQUACO", "AquaCo", "SOAP/XML over HTTP", true, List.of(
                new BillerServiceDefinition("WATER", "Water", "WATER",
                        new BigDecimal("5.00"), new BigDecimal("10000.00"), List.of("accountNumber"), true))));
        addOrReplace(new BillerDefinition("TOPUPNET", "TopUpNet", "REST/JSON async", true, List.of(
                new BillerServiceDefinition("MOBILE", "Mobile Top-up", "MOBILE",
                        new BigDecimal("5.00"), new BigDecimal("5000.00"), List.of("mobileNumber"), true))));
    }

    private static String normalize(final String code) {
        if (code == null) {
            throw new IllegalArgumentException("Catalog code must not be null");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private static String status(final boolean active) {
        if (active) {
            return "ACTIVE";
        }
        return "INACTIVE";
    }

    private static Timestamp timestamp(final Instant instant) {
        return Timestamp.from(instant);
    }

    private record BillerRow(UUID id, String code, String name, String protocol, String status) {
    }

    private record ServiceRow(
            String name, String serviceType, BigDecimal minimumAmount, BigDecimal maximumAmount,
            String requiredInputFieldsJson, boolean active) {
    }
}
