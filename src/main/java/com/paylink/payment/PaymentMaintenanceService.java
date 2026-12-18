package com.paylink.payment;

import java.sql.Timestamp;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Periodic cleanup of expired idempotency records (AMB-07). */
@Service
public class PaymentMaintenanceService {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentMaintenanceService.class);

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public PaymentMaintenanceService(final JdbcTemplate jdbc, final Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${paylink.idempotency.cleanup-interval-ms:3600000}")
    @Transactional
    public int purgeExpiredIdempotencyKeys() {
        final int deleted = jdbc.update(
                "DELETE FROM paylink.idempotency_keys WHERE expires_at <= ?",
                Timestamp.from(clock.instant()));
        if (deleted > 0) {
            LOG.info("Purged {} expired idempotency key rows", deleted);
        }
        return deleted;
    }
}
