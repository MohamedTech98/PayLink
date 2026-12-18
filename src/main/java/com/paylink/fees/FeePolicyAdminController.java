package com.paylink.fees;

import com.paylink.shared.audit.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.security.Principal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Admin CRUD operations for database-backed fee policies and biller-scoped promotions. */
@RestController
@RequestMapping("/api/admin/fees")
public class FeePolicyAdminController {

    private final JdbcTemplate jdbc;
    private final AuditLogService audit;
    private final HttpServletRequest request;

    public FeePolicyAdminController(
            final JdbcTemplate jdbc, final AuditLogService audit, final HttpServletRequest request) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.request = request;
    }

    @GetMapping("/policies")
    @Transactional(readOnly = true)
    public List<FeePolicyView> listPolicies() {
        requireAdmin();
        final List<PolicyRowWithName> policies = jdbc.query("""
                SELECT fee_policy_id, policy_name, fee_type, fixed_amount,
                       percentage_rate, minimum_fee, maximum_fee
                FROM paylink.fee_policies
                ORDER BY policy_name
                """, (rs, rowNum) -> new PolicyRowWithName(
                rs.getObject("fee_policy_id", UUID.class), rs.getString("policy_name"),
                rs.getString("fee_type"), rs.getBigDecimal("fixed_amount"),
                rs.getBigDecimal("percentage_rate"), rs.getBigDecimal("minimum_fee"),
                rs.getBigDecimal("maximum_fee")));
        return policies.stream().map(policy -> {
            final List<FeeTierUpdate> tiers = jdbc.query("""
                    SELECT lower_amount, upper_amount, fee_amount
                    FROM paylink.fee_policy_tiers
                    WHERE fee_policy_id = ?
                    ORDER BY lower_amount ASC
                    """, (rs, rowNum) -> new FeeTierUpdate(
                    rs.getBigDecimal("lower_amount"), rs.getBigDecimal("upper_amount"),
                    rs.getBigDecimal("fee_amount")), policy.id());
            return new FeePolicyView(policy.name(), policy.type(), policy.fixed(),
                    policy.percentage(), policy.minimum(), policy.maximum(), tiers);
        }).toList();
    }

    @GetMapping("/promotions")
    @Transactional(readOnly = true)
    public List<PromotionView> listPromotions() {
        requireAdmin();
        return jdbc.query("""
                SELECT p.promotion_id, p.promotion_code, b.biller_code, p.promotion_name,
                       p.start_at, p.end_at, p.status
                FROM paylink.promotions p
                JOIN paylink.billers b ON b.biller_id = p.biller_id
                ORDER BY p.start_at DESC
                """, (rs, rowNum) -> new PromotionView(
                rs.getObject("promotion_id", UUID.class),
                rs.getString("promotion_code"),
                rs.getString("biller_code"),
                rs.getString("promotion_name"),
                rs.getTimestamp("start_at").toLocalDateTime().toLocalDate(),
                rs.getTimestamp("end_at").toLocalDateTime().toLocalDate(),
                "ACTIVE".equalsIgnoreCase(rs.getString("status"))));
    }

    @PutMapping("/policies/{policyName}")
    @Transactional
    public FeePolicyView updatePolicy(
            @PathVariable final String policyName, @RequestBody final FeePolicyUpdate body) {
        final UUID actorId = requireAdmin();
        validateReason(body.reason());
        final String normalizedType = normalizeType(body.feeType());
        validatePolicy(body, normalizedType);
        final List<PolicyRow> rows = jdbc.query("""
                SELECT fee_policy_id, fee_type, fixed_amount, percentage_rate, minimum_fee, maximum_fee
                FROM paylink.fee_policies WITH (UPDLOCK, HOLDLOCK)
                WHERE UPPER(policy_name) = UPPER(?)
                """, (rs, rowNum) -> new PolicyRow(rs.getObject("fee_policy_id", UUID.class),
                rs.getString("fee_type"), rs.getBigDecimal("fixed_amount"),
                rs.getBigDecimal("percentage_rate"), rs.getBigDecimal("minimum_fee"),
                rs.getBigDecimal("maximum_fee")), policyName.trim());
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fee policy was not found");
        }
        final PolicyRow old = rows.get(0);
        final String oldDetails = old.toString();
        jdbc.update("""
                UPDATE paylink.fee_policies
                SET fee_type = ?, fixed_amount = ?, percentage_rate = ?, minimum_fee = ?, maximum_fee = ?
                WHERE fee_policy_id = ?
                """, normalizedType, body.fixedAmount(), body.percentageRate(), body.minimumFee(),
                body.maximumFee(), old.id());

        // Remove obsolete tiers even when the policy changes from TIERED to FIXED/PERCENTAGE.
        jdbc.update("DELETE FROM paylink.fee_policy_tiers WHERE fee_policy_id = ?", old.id());
        if ("TIERED".equals(normalizedType)) {
            final List<FeeTierUpdate> tiers = body.tiers().stream()
                    .sorted(Comparator.comparing(FeeTierUpdate::lowerAmount)).toList();
            for (FeeTierUpdate tier : tiers) {
                jdbc.update("""
                        INSERT INTO paylink.fee_policy_tiers
                            (tier_id, fee_policy_id, lower_amount, upper_amount, fee_amount)
                        VALUES (?, ?, ?, ?, ?)
                        """, UUID.randomUUID(), old.id(), tier.lowerAmount(), tier.upperAmount(), tier.feeAmount());
            }
        }

        audit.recordAdminAction(actorId, "FEE_POLICY_UPDATED", "FEE_POLICY", old.id(),
                body.reason().trim(), "old=" + oldDetails + "; newType=" + normalizedType);
        return new FeePolicyView(policyName.trim().toUpperCase(Locale.ROOT), normalizedType,
                body.fixedAmount(), body.percentageRate(), body.minimumFee(), body.maximumFee(), body.tiers());
    }

    @PutMapping("/promotions/{promotionCode}")
    @Transactional
    public PromotionView upsertPromotion(
            @PathVariable final String promotionCode, @RequestBody final PromotionUpdate body) {
        final UUID actorId = requireAdmin();
        validateReason(body.reason());
        if (promotionCode == null || promotionCode.isBlank() || promotionCode.length() > 50
                || body.billerCode() == null || body.billerCode().isBlank()
                || body.promotionName() == null || body.promotionName().isBlank()
                || body.startDate() == null || body.endDate() == null
                || body.endDate().isBefore(body.startDate())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid promotion definition");
        }
        final UUID billerId = findBillerId(body.billerCode());
        final Timestamp start = Timestamp.valueOf(body.startDate().atStartOfDay());
        final Timestamp end = Timestamp.valueOf(body.endDate().atTime(LocalTime.of(23, 59, 59, 999_999_900)));
        final List<UUID> existingIds = jdbc.query("""
                SELECT promotion_id FROM paylink.promotions
                WHERE UPPER(promotion_code) = UPPER(?)
                """, (rs, rowNum) -> rs.getObject(1, UUID.class), promotionCode.trim());
        final UUID promotionId;
        if (existingIds.isEmpty()) {
            promotionId = UUID.randomUUID();
        } else {
            promotionId = existingIds.get(0);
        }
        final String promotionStatus;
        if (body.active()) {
            promotionStatus = "ACTIVE";
        } else {
            promotionStatus = "INACTIVE";
        }

        if (body.active()) {
            final Integer overlaps = jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM paylink.promotions
                    WHERE biller_id = ? AND UPPER(status) = 'ACTIVE'
                      AND promotion_id <> ? AND start_at <= ? AND end_at >= ?
                    """, Integer.class, billerId, promotionId, end, start);
            if (overlaps != null && overlaps > 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "PROMOTION_OVERLAP: another active promotion overlaps these dates");
            }
        }

        final String oldStatus;
        if (existingIds.isEmpty()) {
            jdbc.update("""
                    INSERT INTO paylink.promotions
                        (promotion_id, biller_id, promotion_code, promotion_name, start_at, end_at,
                         status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, SYSUTCDATETIME(), SYSUTCDATETIME())
                    """, promotionId, billerId, promotionCode.trim(), body.promotionName().trim(),
                    start, end, promotionStatus);
            oldStatus = "NEW";
        } else {
            oldStatus = jdbc.queryForObject("SELECT status FROM paylink.promotions WHERE promotion_id = ?",
                    String.class, promotionId);
            jdbc.update("""
                    UPDATE paylink.promotions
                    SET biller_id = ?, promotion_name = ?, start_at = ?, end_at = ?, status = ?,
                        updated_at = SYSUTCDATETIME()
                    WHERE promotion_id = ?
                    """, billerId, body.promotionName().trim(), start, end,
                    promotionStatus, promotionId);
        }

        audit.recordAdminAction(actorId, "PROMOTION_UPSERTED", "PROMOTION", promotionId,
                body.reason().trim(), "biller=" + body.billerCode() + "; oldStatus=" + oldStatus
                        + "; newStatus=" + promotionStatus
                        + "; dates=" + body.startDate() + ".." + body.endDate());
        return new PromotionView(promotionId, promotionCode.trim(), body.billerCode().trim().toUpperCase(Locale.ROOT),
                body.promotionName().trim(), body.startDate(), body.endDate(), body.active());
    }

    private UUID findBillerId(final String billerCode) {
        final List<UUID> ids = jdbc.query("""
                SELECT biller_id FROM paylink.billers WHERE UPPER(biller_code) = UPPER(?)
                """, (rs, rowNum) -> rs.getObject(1, UUID.class), billerCode.trim());
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Biller was not found");
        }
        return ids.get(0);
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

    private static void validateReason(final String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 255) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "A non-empty reason of at most 255 characters is required");
        }
    }

    private static String normalizeType(final String value) {
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "feeType is required");
        }
        final String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!List.of("FIXED", "PERCENTAGE", "TIERED").contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Unsupported feeType");
        }
        return normalized;
    }

    private static void validatePolicy(final FeePolicyUpdate body, final String type) {
        if (body.tiers() == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "tiers must be provided (use [] when empty)");
        }
        if ("FIXED".equals(type)) {
            requireMoney(body.fixedAmount(), "fixedAmount");
            if (body.percentageRate() != null || body.minimumFee() != null || body.maximumFee() != null
                    || !body.tiers().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "FIXED policy accepts only fixedAmount");
            }
        } else if ("PERCENTAGE".equals(type)) {
            if (body.fixedAmount() != null || !body.tiers().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "PERCENTAGE policy cannot contain fixedAmount or tiers");
            }
            if (body.percentageRate() == null || body.percentageRate().signum() < 0
                    || body.percentageRate().compareTo(BigDecimal.ONE) > 0
                    || body.percentageRate().scale() > 4) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "percentageRate must be between 0 and 1 with at most 4 decimals");
            }
            if (body.minimumFee() != null) {
                requireMoney(body.minimumFee(), "minimumFee");
            }
            if (body.maximumFee() != null) {
                requireMoney(body.maximumFee(), "maximumFee");
            }
            if (body.minimumFee() != null && body.maximumFee() != null
                    && body.minimumFee().compareTo(body.maximumFee()) > 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "minimumFee cannot exceed maximumFee");
            }
        } else {
            if (body.fixedAmount() != null || body.percentageRate() != null
                    || body.minimumFee() != null || body.maximumFee() != null || body.tiers().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "TIERED policy requires tiers and no scalar fee fields");
            }
            if (body.tiers().stream().anyMatch(tier -> tier == null || tier.lowerAmount() == null
                    || tier.feeAmount() == null)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Tier lowerAmount and feeAmount are required");
            }
            final List<FeeTierUpdate> sorted = body.tiers().stream()
                    .sorted(Comparator.comparing(FeeTierUpdate::lowerAmount)).toList();
            FeeTierUpdate previous = null;
            for (FeeTierUpdate tier : sorted) {
                if (tier.lowerAmount() == null || tier.feeAmount() == null) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                            "Tier lowerAmount and feeAmount are required");
                }
                requireMoney(tier.lowerAmount(), "tier.lowerAmount");
                requireMoney(tier.feeAmount(), "tier.feeAmount");
                if (tier.upperAmount() != null) {
                    requireMoney(tier.upperAmount(), "tier.upperAmount");
                    if (tier.lowerAmount().compareTo(tier.upperAmount()) >= 0) {
                        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                                "Tier upperAmount must be greater than lowerAmount");
                    }
                }
                if (previous != null && (previous.upperAmount() == null
                        || previous.upperAmount().compareTo(tier.lowerAmount()) >= 0)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                            "Tier ranges must not overlap and only the final tier may be open-ended");
                }
                previous = tier;
            }
            if (sorted.get(sorted.size() - 1).upperAmount() != null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "The final tier must have no upperAmount");
            }
        }
    }

    private static void requireMoney(final BigDecimal value, final String field) {
        if (value == null || value.signum() < 0 || value.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    field + " must be non-negative with at most 2 decimal places");
        }
    }

    public record FeePolicyUpdate(
            String feeType,
            BigDecimal fixedAmount,
            BigDecimal percentageRate,
            BigDecimal minimumFee,
            BigDecimal maximumFee,
            List<FeeTierUpdate> tiers,
            String reason) {
    }

    public record FeeTierUpdate(BigDecimal lowerAmount, BigDecimal upperAmount, BigDecimal feeAmount) {
    }

    public record FeePolicyView(String policyName, String feeType, BigDecimal fixedAmount,
                                BigDecimal percentageRate, BigDecimal minimumFee, BigDecimal maximumFee,
                                List<FeeTierUpdate> tiers) {
    }

    public record PromotionUpdate(String billerCode, String promotionName, LocalDate startDate,
                                  LocalDate endDate, boolean active, String reason) {
    }

    public record PromotionView(UUID promotionId, String promotionCode, String billerCode,
                                String promotionName, LocalDate startDate, LocalDate endDate, boolean active) {
    }

    private record PolicyRow(UUID id, String type, BigDecimal fixed, BigDecimal percentage,
                             BigDecimal minimum, BigDecimal maximum) {
    }

    private record PolicyRowWithName(UUID id, String name, String type, BigDecimal fixed, BigDecimal percentage,
                                     BigDecimal minimum, BigDecimal maximum) {
    }
}
