-- Member 2 additive persistence migration.
-- V1/V2 are intentionally left untouched. This migration stores the Payment aggregate,
-- idempotency response, and the support/audit timeline required by Payment Processing.

-- The shared V2 payment-level unique key does not support the required 24-hour idempotency
-- retention/reuse behavior. The active key is uniquely owned by idempotency_keys instead.
IF EXISTS (
    SELECT 1
    FROM sys.key_constraints
    WHERE name = 'uq_payments_customer_idempotency'
      AND parent_object_id = OBJECT_ID('paylink.payments')
)
BEGIN
    ALTER TABLE paylink.payments DROP CONSTRAINT uq_payments_customer_idempotency;
END;
GO

ALTER TABLE paylink.payments ADD
    service_code NVARCHAR(50) NOT NULL CONSTRAINT df_payments_service_code DEFAULT N'',
    customer_reference NVARCHAR(100) NULL,
    biller_inputs_json NVARCHAR(MAX) NULL,
    biller_error_code NVARCHAR(100) NULL,
    callback_deadline DATETIME2 NULL,
    unknown_at DATETIME2 NULL,
    waiting_for_reconciliation BIT NOT NULL
        CONSTRAINT df_payments_waiting_for_reconciliation DEFAULT 0;
GO

ALTER TABLE paylink.bill_inquiries ADD
    biller_reference NVARCHAR(100) NULL,
    customer_reference NVARCHAR(100) NULL,
    biller_inputs_json NVARCHAR(MAX) NULL,
    fee_amount DECIMAL(12, 2) NOT NULL CONSTRAINT df_bill_inquiries_fee_amount DEFAULT 0,
    total_amount DECIMAL(12, 2) NULL,
    currency CHAR(3) NOT NULL CONSTRAINT df_bill_inquiries_currency DEFAULT 'EGP',
    description NVARCHAR(255) NULL;
GO

ALTER TABLE paylink.bill_inquiries ADD CONSTRAINT ck_bill_inquiries_inputs_json
    CHECK (biller_inputs_json IS NULL OR ISJSON(biller_inputs_json) = 1);

ALTER TABLE paylink.payments ADD CONSTRAINT ck_payments_inputs_json
    CHECK (biller_inputs_json IS NULL OR ISJSON(biller_inputs_json) = 1);
GO

CREATE TABLE paylink.idempotency_keys (
    idempotency_id       UNIQUEIDENTIFIER NOT NULL,
    customer_id          UNIQUEIDENTIFIER NOT NULL,
    idempotency_key      NVARCHAR(64)     NOT NULL,
    request_hash         CHAR(64)         NOT NULL,
    payment_id           UNIQUEIDENTIFIER NOT NULL,
    stored_response_json NVARCHAR(MAX)    NULL,
    created_at           DATETIME2        NOT NULL,
    expires_at           DATETIME2        NOT NULL,
    CONSTRAINT pk_idempotency_keys PRIMARY KEY (idempotency_id),
    CONSTRAINT uq_idempotency_customer_key UNIQUE (customer_id, idempotency_key),
    CONSTRAINT uq_idempotency_payment UNIQUE (payment_id),
    CONSTRAINT fk_idempotency_customer FOREIGN KEY (customer_id) REFERENCES paylink.users (user_id),
    CONSTRAINT fk_idempotency_payment FOREIGN KEY (payment_id) REFERENCES paylink.payments (payment_id),
    CONSTRAINT ck_idempotency_request_hash CHECK (LEN(request_hash) = 64),
    CONSTRAINT ck_idempotency_expiry CHECK (expires_at > created_at),
    CONSTRAINT ck_idempotency_response_json CHECK (
        stored_response_json IS NULL OR ISJSON(stored_response_json) = 1
    )
);

CREATE TABLE paylink.payment_state_history (
    state_history_id UNIQUEIDENTIFIER NOT NULL,
    payment_id       UNIQUEIDENTIFIER NOT NULL,
    sequence_no      INT              NOT NULL,
    from_status      NVARCHAR(30)     NULL,
    to_status        NVARCHAR(30)     NOT NULL,
    reason           NVARCHAR(255)    NOT NULL,
    occurred_at      DATETIME2        NOT NULL,
    CONSTRAINT pk_payment_state_history PRIMARY KEY (state_history_id),
    CONSTRAINT uq_payment_state_history_sequence UNIQUE (payment_id, sequence_no),
    CONSTRAINT fk_payment_state_history_payment FOREIGN KEY (payment_id)
        REFERENCES paylink.payments (payment_id)
);

CREATE INDEX ix_payment_state_history_payment_time
    ON paylink.payment_state_history (payment_id, occurred_at);

CREATE TABLE paylink.biller_exchanges (
    exchange_id        UNIQUEIDENTIFIER NOT NULL,
    payment_id         UNIQUEIDENTIFIER NULL,
    inquiry_id         UNIQUEIDENTIFIER NULL,
    operation          NVARCHAR(30)     NOT NULL,
    request_summary    NVARCHAR(1000)   NULL,
    response_summary   NVARCHAR(1000)   NULL,
    outcome            NVARCHAR(50)     NOT NULL,
    provider_error_code NVARCHAR(100)   NULL,
    occurred_at        DATETIME2        NOT NULL,
    CONSTRAINT pk_biller_exchanges PRIMARY KEY (exchange_id),
    CONSTRAINT fk_biller_exchanges_payment FOREIGN KEY (payment_id)
        REFERENCES paylink.payments (payment_id),
    CONSTRAINT fk_biller_exchanges_inquiry FOREIGN KEY (inquiry_id)
        REFERENCES paylink.bill_inquiries (inquiry_id),
    CONSTRAINT ck_biller_exchanges_owner CHECK (payment_id IS NOT NULL OR inquiry_id IS NOT NULL)
);

CREATE INDEX ix_biller_exchanges_payment_time
    ON paylink.biller_exchanges (payment_id, occurred_at);
CREATE INDEX ix_biller_exchanges_inquiry_time
    ON paylink.biller_exchanges (inquiry_id, occurred_at);

CREATE TABLE paylink.callback_logs (
    callback_id       UNIQUEIDENTIFIER NOT NULL,
    payment_id        UNIQUEIDENTIFIER NULL,
    payment_reference NVARCHAR(100)    NOT NULL,
    biller_code       NVARCHAR(50)     NOT NULL,
    raw_status        NVARCHAR(50)     NULL,
    provider_message  NVARCHAR(500)    NULL,
    handling_result   NVARCHAR(50)     NOT NULL,
    occurred_at       DATETIME2        NOT NULL,
    CONSTRAINT pk_callback_logs PRIMARY KEY (callback_id),
    CONSTRAINT fk_callback_logs_payment FOREIGN KEY (payment_id)
        REFERENCES paylink.payments (payment_id)
);

CREATE INDEX ix_callback_logs_payment_time
    ON paylink.callback_logs (payment_id, occurred_at);
CREATE INDEX ix_callback_logs_reference_time
    ON paylink.callback_logs (payment_reference, occurred_at);

CREATE TABLE paylink.requery_attempts (
    requery_attempt_id UNIQUEIDENTIFIER NOT NULL,
    payment_id         UNIQUEIDENTIFIER NOT NULL,
    attempt_number     INT              NOT NULL,
    result             NVARCHAR(50)     NOT NULL,
    provider_message   NVARCHAR(500)    NULL,
    occurred_at        DATETIME2        NOT NULL,
    CONSTRAINT pk_requery_attempts PRIMARY KEY (requery_attempt_id),
    CONSTRAINT uq_requery_attempts_payment_attempt UNIQUE (payment_id, attempt_number),
    CONSTRAINT fk_requery_attempts_payment FOREIGN KEY (payment_id)
        REFERENCES paylink.payments (payment_id),
    CONSTRAINT ck_requery_attempts_number CHECK (attempt_number BETWEEN 1 AND 3)
);

CREATE TABLE paylink.requery_tasks (
    requery_task_id UNIQUEIDENTIFIER NOT NULL,
    payment_id      UNIQUEIDENTIFIER NOT NULL,
    attempt_number  INT              NOT NULL,
    due_at          DATETIME2        NOT NULL,
    status          NVARCHAR(30)     NOT NULL,
    created_at      DATETIME2        NOT NULL,
    updated_at      DATETIME2        NULL,
    CONSTRAINT pk_requery_tasks PRIMARY KEY (requery_task_id),
    CONSTRAINT uq_requery_tasks_payment_attempt UNIQUE (payment_id, attempt_number),
    CONSTRAINT fk_requery_tasks_payment FOREIGN KEY (payment_id)
        REFERENCES paylink.payments (payment_id),
    CONSTRAINT ck_requery_tasks_attempt CHECK (attempt_number BETWEEN 1 AND 3)
);

CREATE INDEX ix_requery_tasks_due
    ON paylink.requery_tasks (status, due_at);
