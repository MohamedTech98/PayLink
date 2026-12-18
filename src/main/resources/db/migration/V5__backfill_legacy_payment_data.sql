-- Repair V2 payment rows before the Member 2 aggregate is loaded from SQL Server.
-- V3 introduced service_code and payment_state_history, but pre-existing V2 rows
-- have only service_id + final status. This migration synthesizes a documented
-- lifecycle snapshot so those rows remain readable without inventing real event times.

-- The aggregate requires a non-empty service code. The service_type is the canonical
-- code in the V2 catalog and is also what the adapters persist for new payments.
UPDATE p
SET p.service_code = s.service_type
FROM paylink.payments p
JOIN paylink.services s ON s.service_id = p.service_id
WHERE p.service_code IS NULL OR LTRIM(RTRIM(p.service_code)) = N'';

-- Older inquiries used bill_reference for both provider and customer reference.
-- Preserve that known value as a fallback; do not invent customer input JSON.
UPDATE paylink.bill_inquiries
SET biller_reference = COALESCE(NULLIF(biller_reference, N''), bill_reference),
    customer_reference = COALESCE(NULLIF(customer_reference, N''), bill_reference),
    total_amount = COALESCE(total_amount, bill_amount + fee_amount),
    currency = COALESCE(NULLIF(currency, N''), 'EGP');

-- The request body/hash was not retained by the original V2 payment schema. A fixed
-- hash sentinel deliberately makes a still-live legacy key conflict rather than permit
-- a duplicate charge. Once its original 24-hour retention expires, the key can be reused.
INSERT INTO paylink.idempotency_keys
    (idempotency_id, customer_id, idempotency_key, request_hash, payment_id,
     stored_response_json, created_at, expires_at)
SELECT NEWID(), p.customer_id, p.idempotency_key, REPLICATE('0', 64), p.payment_id,
       NULL, p.created_at, DATEADD(HOUR, 24, p.created_at)
FROM paylink.payments p
WHERE LEN(p.idempotency_key) BETWEEN 1 AND 64
  AND NOT EXISTS (
      SELECT 1 FROM paylink.idempotency_keys i
      WHERE i.customer_id = p.customer_id AND i.idempotency_key = p.idempotency_key
  );

-- Add the initial state for all old payment rows. The source schema stored only the
-- current state, so the migration timestamp is a snapshot, not the original transition time.
INSERT INTO paylink.payment_state_history
    (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
SELECT NEWID(), p.payment_id, 1, NULL, N'INITIATED', N'MIGRATED_INITIAL_STATE',
       COALESCE(p.created_at, p.updated_at, SYSUTCDATETIME())
FROM paylink.payments p
WHERE NOT EXISTS (
    SELECT 1 FROM paylink.payment_state_history h
    WHERE h.payment_id = p.payment_id AND h.sequence_no = 1
);

-- INITIATED -> FUNDS_HELD / REJECTED.
INSERT INTO paylink.payment_state_history
    (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
SELECT NEWID(), p.payment_id, 2, N'INITIATED', p.status, N'MIGRATED_STATE_SNAPSHOT',
       COALESCE(p.updated_at, p.created_at, SYSUTCDATETIME())
FROM paylink.payments p
WHERE UPPER(p.status) IN (N'FUNDS_HELD', N'REJECTED')
  AND NOT EXISTS (
      SELECT 1 FROM paylink.payment_state_history h
      WHERE h.payment_id = p.payment_id AND h.sequence_no = 2
  );

-- INITIATED -> FUNDS_HELD -> SENT_TO_BILLER for every later biller outcome.
INSERT INTO paylink.payment_state_history
    (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
SELECT NEWID(), p.payment_id, 2, N'INITIATED', N'FUNDS_HELD', N'MIGRATED_STATE_SNAPSHOT',
       COALESCE(p.updated_at, p.created_at, SYSUTCDATETIME())
FROM paylink.payments p
WHERE UPPER(p.status) IN (N'SENT_TO_BILLER', N'COMPLETED', N'FAILED', N'UNKNOWN', N'REFUNDED')
  AND NOT EXISTS (
      SELECT 1 FROM paylink.payment_state_history h
      WHERE h.payment_id = p.payment_id AND h.sequence_no = 2
  );

INSERT INTO paylink.payment_state_history
    (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
SELECT NEWID(), p.payment_id, 3, N'FUNDS_HELD', N'SENT_TO_BILLER', N'MIGRATED_STATE_SNAPSHOT',
       COALESCE(p.updated_at, p.created_at, SYSUTCDATETIME())
FROM paylink.payments p
WHERE UPPER(p.status) IN (N'SENT_TO_BILLER', N'COMPLETED', N'FAILED', N'UNKNOWN', N'REFUNDED')
  AND NOT EXISTS (
      SELECT 1 FROM paylink.payment_state_history h
      WHERE h.payment_id = p.payment_id AND h.sequence_no = 3
  );

-- The fourth state is the terminal biller response, except REFUNDED, which has an
-- additional FAILED -> REFUNDED transition under the current PaymentStateMachine.
INSERT INTO paylink.payment_state_history
    (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
SELECT NEWID(), p.payment_id, 4, N'SENT_TO_BILLER', p.status, N'MIGRATED_STATE_SNAPSHOT',
       COALESCE(p.updated_at, p.created_at, SYSUTCDATETIME())
FROM paylink.payments p
WHERE UPPER(p.status) IN (N'COMPLETED', N'FAILED', N'UNKNOWN')
  AND NOT EXISTS (
      SELECT 1 FROM paylink.payment_state_history h
      WHERE h.payment_id = p.payment_id AND h.sequence_no = 4
  );

INSERT INTO paylink.payment_state_history
    (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
SELECT NEWID(), p.payment_id, 4, N'SENT_TO_BILLER', N'FAILED', N'MIGRATED_STATE_SNAPSHOT',
       COALESCE(p.updated_at, p.created_at, SYSUTCDATETIME())
FROM paylink.payments p
WHERE UPPER(p.status) = N'REFUNDED'
  AND NOT EXISTS (
      SELECT 1 FROM paylink.payment_state_history h
      WHERE h.payment_id = p.payment_id AND h.sequence_no = 4
  );

INSERT INTO paylink.payment_state_history
    (state_history_id, payment_id, sequence_no, from_status, to_status, reason, occurred_at)
SELECT NEWID(), p.payment_id, 5, N'FAILED', N'REFUNDED', N'MIGRATED_STATE_SNAPSHOT',
       COALESCE(p.updated_at, p.created_at, SYSUTCDATETIME())
FROM paylink.payments p
WHERE UPPER(p.status) = N'REFUNDED'
  AND NOT EXISTS (
      SELECT 1 FROM paylink.payment_state_history h
      WHERE h.payment_id = p.payment_id AND h.sequence_no = 5
  );

-- Fail the migration rather than leave a row that cannot be rehydrated by Payment.restore.
IF EXISTS (
    SELECT 1
    FROM paylink.payments p
    LEFT JOIN paylink.services s ON s.service_id = p.service_id
    WHERE s.service_type IS NULL OR p.service_code IS NULL OR LTRIM(RTRIM(p.service_code)) = N''
       OR LEN(p.idempotency_key) NOT BETWEEN 1 AND 64
)
BEGIN
    ;THROW 51005, 'Legacy payment rows need manual service/idempotency-key repair before PayLink can start.', 1;
END;

IF EXISTS (
    SELECT 1
    FROM paylink.payments p
    OUTER APPLY (
        SELECT TOP (1) h.to_status
        FROM paylink.payment_state_history h
        WHERE h.payment_id = p.payment_id
        ORDER BY h.sequence_no DESC
    ) latest
    WHERE latest.to_status IS NULL OR UPPER(latest.to_status) <> UPPER(p.status)
)
BEGIN
    ;THROW 51006, 'Payment state-history backfill did not produce the current payment status.', 1;
END;
