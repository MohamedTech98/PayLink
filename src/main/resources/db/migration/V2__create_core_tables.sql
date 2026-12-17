-- PayLink Core Schema Migration (Microsoft SQL Server / T-SQL)
-- Source of truth: docs/design/PayLink_Relational_Database_ERD_Phase1.puml + Phase 2 additions

-- 1. USERS
CREATE TABLE paylink.users (
    user_id            UNIQUEIDENTIFIER NOT NULL,
    full_name          NVARCHAR(150)    NOT NULL,
    phone              NVARCHAR(30)     NOT NULL,
    email              NVARCHAR(255)    NULL,
    password_hash      NVARCHAR(255)    NOT NULL,
    role               NVARCHAR(30)     NOT NULL,
    verification_level NVARCHAR(30)     NULL,
    account_status     NVARCHAR(30)     NOT NULL,
    blocked_until      DATETIME2        NULL,
    created_at         DATETIME2        NOT NULL,
    updated_at         DATETIME2        NULL,
    CONSTRAINT pk_users PRIMARY KEY (user_id),
    CONSTRAINT uq_users_phone UNIQUE (phone)
);

CREATE UNIQUE INDEX uq_users_email_not_null
    ON paylink.users (email)
    WHERE email IS NOT NULL;

-- 2. WALLETS
CREATE TABLE paylink.wallets (
    wallet_id  UNIQUEIDENTIFIER NOT NULL,
    user_id    UNIQUEIDENTIFIER NOT NULL,
    currency   CHAR(3)          NOT NULL,
    status     NVARCHAR(30)     NOT NULL,
    version    INT              NOT NULL CONSTRAINT df_wallets_version DEFAULT 0,
    created_at DATETIME2        NOT NULL,
    updated_at DATETIME2        NULL,
    CONSTRAINT pk_wallets PRIMARY KEY (wallet_id),
    CONSTRAINT uq_wallets_user_id UNIQUE (user_id),
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES paylink.users (user_id)
);

-- 3. BILLERS
CREATE TABLE paylink.billers (
    biller_id            UNIQUEIDENTIFIER NOT NULL,
    biller_name          NVARCHAR(150)    NOT NULL,
    biller_code          NVARCHAR(50)     NOT NULL,
    integration_protocol NVARCHAR(30)     NOT NULL,
    status               NVARCHAR(30)     NOT NULL,
    created_at           DATETIME2        NOT NULL,
    updated_at           DATETIME2        NULL,
    CONSTRAINT pk_billers PRIMARY KEY (biller_id),
    CONSTRAINT uq_billers_biller_code UNIQUE (biller_code)
);

-- 4. FEE POLICIES
CREATE TABLE paylink.fee_policies (
    fee_policy_id   UNIQUEIDENTIFIER NOT NULL,
    policy_name     NVARCHAR(150)    NOT NULL,
    fee_type        NVARCHAR(30)     NOT NULL,
    fixed_amount    DECIMAL(12, 2)   NULL,
    percentage_rate DECIMAL(7, 4)    NULL,
    minimum_fee     DECIMAL(12, 2)   NULL,
    maximum_fee     DECIMAL(12, 2)   NULL,
    created_at      DATETIME2        NOT NULL,
    CONSTRAINT pk_fee_policies PRIMARY KEY (fee_policy_id)
);

-- 5. FEE POLICY TIERS
CREATE TABLE paylink.fee_policy_tiers (
    tier_id       UNIQUEIDENTIFIER NOT NULL,
    fee_policy_id UNIQUEIDENTIFIER NOT NULL,
    lower_amount  DECIMAL(12, 2)   NOT NULL,
    upper_amount  DECIMAL(12, 2)   NULL,
    fee_amount    DECIMAL(12, 2)   NOT NULL,
    CONSTRAINT pk_fee_policy_tiers PRIMARY KEY (tier_id),
    CONSTRAINT fk_fee_policy_tiers_policy FOREIGN KEY (fee_policy_id) REFERENCES paylink.fee_policies (fee_policy_id),
    CONSTRAINT ck_fee_policy_tiers_bounds CHECK (upper_amount IS NULL OR lower_amount < upper_amount)
);

-- 6. SERVICES
CREATE TABLE paylink.services (
    service_id            UNIQUEIDENTIFIER NOT NULL,
    biller_id             UNIQUEIDENTIFIER NOT NULL,
    fee_policy_id         UNIQUEIDENTIFIER NOT NULL,
    service_name          NVARCHAR(150)    NOT NULL,
    service_type          NVARCHAR(30)     NOT NULL,
    required_input_fields NVARCHAR(MAX)    NOT NULL,
    minimum_amount        DECIMAL(12, 2)   NOT NULL,
    maximum_amount        DECIMAL(12, 2)   NOT NULL,
    inquiry_supported     BIT              NOT NULL,
    status                NVARCHAR(30)     NOT NULL,
    created_at            DATETIME2        NOT NULL,
    updated_at            DATETIME2        NULL,
    CONSTRAINT pk_services PRIMARY KEY (service_id),
    CONSTRAINT fk_services_biller FOREIGN KEY (biller_id) REFERENCES paylink.billers (biller_id),
    CONSTRAINT fk_services_fee_policy FOREIGN KEY (fee_policy_id) REFERENCES paylink.fee_policies (fee_policy_id),
    CONSTRAINT ck_services_required_input_fields_json CHECK (ISJSON(required_input_fields) = 1)
);

-- 7. PROMOTIONS
CREATE TABLE paylink.promotions (
    promotion_id   UNIQUEIDENTIFIER NOT NULL,
    biller_id      UNIQUEIDENTIFIER NOT NULL,
    promotion_code NVARCHAR(50)     NOT NULL,
    promotion_name NVARCHAR(150)    NOT NULL,
    start_at       DATETIME2        NOT NULL,
    end_at         DATETIME2        NOT NULL,
    status         NVARCHAR(30)     NOT NULL,
    created_at     DATETIME2        NOT NULL,
    updated_at     DATETIME2        NULL,
    CONSTRAINT pk_promotions PRIMARY KEY (promotion_id),
    CONSTRAINT uq_promotions_promotion_code UNIQUE (promotion_code),
    CONSTRAINT fk_promotions_biller FOREIGN KEY (biller_id) REFERENCES paylink.billers (biller_id),
    CONSTRAINT ck_promotions_date_range CHECK (start_at < end_at)
);

-- 8. BILL INQUIRIES
CREATE TABLE paylink.bill_inquiries (
    inquiry_id     UNIQUEIDENTIFIER NOT NULL,
    customer_id    UNIQUEIDENTIFIER NOT NULL,
    service_id     UNIQUEIDENTIFIER NOT NULL,
    bill_reference NVARCHAR(100)    NOT NULL,
    bill_amount    DECIMAL(12, 2)   NULL,
    status         NVARCHAR(30)     NOT NULL,
    created_at     DATETIME2        NOT NULL,
    expires_at     DATETIME2        NULL,
    CONSTRAINT pk_bill_inquiries PRIMARY KEY (inquiry_id),
    CONSTRAINT fk_bill_inquiries_customer FOREIGN KEY (customer_id) REFERENCES paylink.users (user_id),
    CONSTRAINT fk_bill_inquiries_service FOREIGN KEY (service_id) REFERENCES paylink.services (service_id)
);

-- 9. PAYMENTS
CREATE TABLE paylink.payments (
    payment_id                   UNIQUEIDENTIFIER NOT NULL,
    payment_reference            NVARCHAR(100)    NOT NULL,
    biller_transaction_reference NVARCHAR(100)    NULL,
    customer_id                  UNIQUEIDENTIFIER NOT NULL,
    agent_id                     UNIQUEIDENTIFIER NULL,
    service_id                   UNIQUEIDENTIFIER NOT NULL,
    inquiry_id                   UNIQUEIDENTIFIER NULL,
    promotion_id                 UNIQUEIDENTIFIER NULL,
    bill_reference               NVARCHAR(100)    NOT NULL,
    bill_amount                  DECIMAL(12, 2)   NOT NULL,
    fee_amount                   DECIMAL(12, 2)   NOT NULL,
    total_amount                 DECIMAL(12, 2)   NOT NULL,
    idempotency_key              NVARCHAR(100)    NOT NULL,
    status                       NVARCHAR(30)     NOT NULL,
    retry_count                  INT              NOT NULL CONSTRAINT df_payments_retry_count DEFAULT 0,
    next_retry_at                DATETIME2        NULL,
    failure_reason               NVARCHAR(255)    NULL,
    created_at                   DATETIME2        NOT NULL,
    updated_at                   DATETIME2        NULL,
    CONSTRAINT pk_payments PRIMARY KEY (payment_id),
    CONSTRAINT uq_payments_payment_reference UNIQUE (payment_reference),
    CONSTRAINT uq_payments_customer_idempotency UNIQUE (customer_id, idempotency_key),
    CONSTRAINT fk_payments_customer FOREIGN KEY (customer_id) REFERENCES paylink.users (user_id),
    CONSTRAINT fk_payments_agent FOREIGN KEY (agent_id) REFERENCES paylink.users (user_id),
    CONSTRAINT fk_payments_service FOREIGN KEY (service_id) REFERENCES paylink.services (service_id),
    CONSTRAINT fk_payments_inquiry FOREIGN KEY (inquiry_id) REFERENCES paylink.bill_inquiries (inquiry_id),
    CONSTRAINT fk_payments_promotion FOREIGN KEY (promotion_id) REFERENCES paylink.promotions (promotion_id),
    CONSTRAINT ck_payments_total_amount CHECK (total_amount = bill_amount + fee_amount)
);

CREATE UNIQUE INDEX uq_payments_inquiry_id_not_null
    ON paylink.payments (inquiry_id)
    WHERE inquiry_id IS NOT NULL;

CREATE NONCLUSTERED INDEX ix_payments_customer_created_at
    ON paylink.payments (customer_id, created_at);

CREATE NONCLUSTERED INDEX ix_payments_status_next_retry_at
    ON paylink.payments (status, next_retry_at);

-- 10. HOLDS
CREATE TABLE paylink.holds (
    hold_id     UNIQUEIDENTIFIER NOT NULL,
    payment_id  UNIQUEIDENTIFIER NOT NULL,
    amount      DECIMAL(12, 2)   NOT NULL,
    status      NVARCHAR(30)     NOT NULL,
    created_at  DATETIME2        NOT NULL,
    updated_at  DATETIME2        NULL,
    released_at DATETIME2        NULL,
    captured_at DATETIME2        NULL,
    CONSTRAINT pk_holds PRIMARY KEY (hold_id),
    CONSTRAINT uq_holds_payment_id UNIQUE (payment_id),
    CONSTRAINT fk_holds_payment FOREIGN KEY (payment_id) REFERENCES paylink.payments (payment_id)
);

-- 11. WALLET TOP-UPS
CREATE TABLE paylink.wallet_topups (
    topup_id              UNIQUEIDENTIFIER NOT NULL,
    wallet_id             UNIQUEIDENTIFIER NOT NULL,
    processed_by_agent_id UNIQUEIDENTIFIER NULL,
    amount                DECIMAL(12, 2)   NOT NULL,
    source                NVARCHAR(30)     NOT NULL,
    status                NVARCHAR(30)     NOT NULL,
    external_reference    NVARCHAR(100)    NULL,
    created_at            DATETIME2        NOT NULL,
    updated_at            DATETIME2        NULL,
    CONSTRAINT pk_wallet_topups PRIMARY KEY (topup_id),
    CONSTRAINT fk_wallet_topups_wallet FOREIGN KEY (wallet_id) REFERENCES paylink.wallets (wallet_id),
    CONSTRAINT fk_wallet_topups_agent FOREIGN KEY (processed_by_agent_id) REFERENCES paylink.users (user_id)
);

CREATE UNIQUE INDEX uq_wallet_topups_external_reference_not_null
    ON paylink.wallet_topups (external_reference)
    WHERE external_reference IS NOT NULL;

-- 12. COMMISSIONS
CREATE TABLE paylink.commissions (
    commission_id UNIQUEIDENTIFIER NOT NULL,
    payment_id    UNIQUEIDENTIFIER NOT NULL,
    agent_id      UNIQUEIDENTIFIER NOT NULL,
    amount        DECIMAL(12, 2)   NOT NULL,
    status        NVARCHAR(30)     NOT NULL,
    created_at    DATETIME2        NOT NULL,
    updated_at    DATETIME2        NULL,
    credited_at   DATETIME2        NULL,
    CONSTRAINT pk_commissions PRIMARY KEY (commission_id),
    CONSTRAINT uq_commissions_payment_id UNIQUE (payment_id),
    CONSTRAINT fk_commissions_payment FOREIGN KEY (payment_id) REFERENCES paylink.payments (payment_id),
    CONSTRAINT fk_commissions_agent FOREIGN KEY (agent_id) REFERENCES paylink.users (user_id)
);

-- 13. REFUNDS (created before ledger_entries so ledger_entries.refund_id can reference it)
CREATE TABLE paylink.refunds (
    refund_id    UNIQUEIDENTIFIER NOT NULL,
    payment_id   UNIQUEIDENTIFIER NOT NULL,
    requested_by UNIQUEIDENTIFIER NOT NULL,
    approved_by  UNIQUEIDENTIFIER NULL,
    amount       DECIMAL(12, 2)   NOT NULL,
    reason       NVARCHAR(255)    NOT NULL,
    status       NVARCHAR(30)     NOT NULL,
    created_at   DATETIME2        NOT NULL,
    approved_at  DATETIME2        NULL,
    CONSTRAINT pk_refunds PRIMARY KEY (refund_id),
    CONSTRAINT fk_refunds_payment FOREIGN KEY (payment_id) REFERENCES paylink.payments (payment_id),
    CONSTRAINT fk_refunds_requested_by FOREIGN KEY (requested_by) REFERENCES paylink.users (user_id),
    CONSTRAINT fk_refunds_approved_by FOREIGN KEY (approved_by) REFERENCES paylink.users (user_id)
);

-- 14. LEDGER ENTRIES
CREATE TABLE paylink.ledger_entries (
    entry_id      UNIQUEIDENTIFIER NOT NULL,
    wallet_id     UNIQUEIDENTIFIER NOT NULL,
    hold_id       UNIQUEIDENTIFIER NULL,
    topup_id      UNIQUEIDENTIFIER NULL,
    commission_id UNIQUEIDENTIFIER NULL,
    refund_id     UNIQUEIDENTIFIER NULL,
    movement_type NVARCHAR(50)     NOT NULL,
    amount        DECIMAL(12, 2)   NOT NULL,
    direction     NVARCHAR(20)     NOT NULL,
    bucket        NVARCHAR(20)     NOT NULL,
    created_at    DATETIME2        NOT NULL,
    CONSTRAINT pk_ledger_entries PRIMARY KEY (entry_id),
    CONSTRAINT fk_ledger_entries_wallet FOREIGN KEY (wallet_id) REFERENCES paylink.wallets (wallet_id),
    CONSTRAINT fk_ledger_entries_hold FOREIGN KEY (hold_id) REFERENCES paylink.holds (hold_id),
    CONSTRAINT fk_ledger_entries_topup FOREIGN KEY (topup_id) REFERENCES paylink.wallet_topups (topup_id),
    CONSTRAINT fk_ledger_entries_commission FOREIGN KEY (commission_id) REFERENCES paylink.commissions (commission_id),
    CONSTRAINT fk_ledger_entries_refund FOREIGN KEY (refund_id) REFERENCES paylink.refunds (refund_id),
    CONSTRAINT ck_ledger_entries_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_ledger_entries_single_source CHECK (
        (CASE WHEN hold_id IS NOT NULL THEN 1 ELSE 0 END)
        + (CASE WHEN topup_id IS NOT NULL THEN 1 ELSE 0 END)
        + (CASE WHEN commission_id IS NOT NULL THEN 1 ELSE 0 END)
        + (CASE WHEN refund_id IS NOT NULL THEN 1 ELSE 0 END) = 1
    )
);

CREATE NONCLUSTERED INDEX ix_ledger_entries_wallet_created_at
    ON paylink.ledger_entries (wallet_id, created_at);

-- 15. SETTLEMENT FILES
CREATE TABLE paylink.settlement_files (
    settlement_file_id UNIQUEIDENTIFIER NOT NULL,
    biller_id          UNIQUEIDENTIFIER NOT NULL,
    file_date          DATE             NOT NULL,
    received_at        DATETIME2        NOT NULL,
    CONSTRAINT pk_settlement_files PRIMARY KEY (settlement_file_id),
    CONSTRAINT fk_settlement_files_biller FOREIGN KEY (biller_id) REFERENCES paylink.billers (biller_id)
);

-- 16. RECONCILIATION DIFFERENCES
CREATE TABLE paylink.reconciliation_differences (
    difference_id      UNIQUEIDENTIFIER NOT NULL,
    settlement_file_id UNIQUEIDENTIFIER NOT NULL,
    payment_id         UNIQUEIDENTIFIER NULL,
    difference_type    NVARCHAR(50)     NOT NULL,
    reviewed           BIT              NOT NULL CONSTRAINT df_reconciliation_differences_reviewed DEFAULT 0,
    created_at         DATETIME2        NOT NULL,
    CONSTRAINT pk_reconciliation_differences PRIMARY KEY (difference_id),
    CONSTRAINT fk_reconciliation_differences_file FOREIGN KEY (settlement_file_id) REFERENCES paylink.settlement_files (settlement_file_id),
    CONSTRAINT fk_reconciliation_differences_payment FOREIGN KEY (payment_id) REFERENCES paylink.payments (payment_id)
);

-- 17. NOTIFICATIONS
CREATE TABLE paylink.notifications (
    notification_id UNIQUEIDENTIFIER NOT NULL,
    user_id         UNIQUEIDENTIFIER NOT NULL,
    payment_id      UNIQUEIDENTIFIER NULL,
    channel         NVARCHAR(30)     NOT NULL,
    status          NVARCHAR(30)     NOT NULL,
    message         NVARCHAR(MAX)    NOT NULL,
    retry_count     INT              NOT NULL CONSTRAINT df_notifications_retry_count DEFAULT 0,
    created_at      DATETIME2        NOT NULL,
    updated_at      DATETIME2        NULL,
    sent_at         DATETIME2        NULL,
    CONSTRAINT pk_notifications PRIMARY KEY (notification_id),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES paylink.users (user_id),
    CONSTRAINT fk_notifications_payment FOREIGN KEY (payment_id) REFERENCES paylink.payments (payment_id)
);

CREATE NONCLUSTERED INDEX ix_notifications_status_retry_count
    ON paylink.notifications (status, retry_count);

-- 18. AUDIT LOG ENTRIES
CREATE TABLE paylink.audit_log_entries (
    audit_id        UNIQUEIDENTIFIER NOT NULL,
    ledger_entry_id UNIQUEIDENTIFIER NULL,
    actor_id        UNIQUEIDENTIFIER NULL,
    action          NVARCHAR(100)    NOT NULL,
    entity_type     NVARCHAR(100)    NOT NULL,
    entity_id       UNIQUEIDENTIFIER NOT NULL,
    reason          NVARCHAR(255)    NULL,
    details         NVARCHAR(MAX)    NULL,
    created_at      DATETIME2        NOT NULL,
    CONSTRAINT pk_audit_log_entries PRIMARY KEY (audit_id),
    CONSTRAINT fk_audit_log_entries_ledger_entry FOREIGN KEY (ledger_entry_id) REFERENCES paylink.ledger_entries (entry_id),
    CONSTRAINT fk_audit_log_entries_actor FOREIGN KEY (actor_id) REFERENCES paylink.users (user_id)
);

CREATE UNIQUE INDEX uq_audit_log_entries_ledger_entry_id_not_null
    ON paylink.audit_log_entries (ledger_entry_id)
    WHERE ledger_entry_id IS NOT NULL;

-- 19. SYSTEM CONFIGS (FR-24 runtime-editable limits and business rules)
CREATE TABLE paylink.system_configs (
    config_key   NVARCHAR(100)    NOT NULL,
    config_value NVARCHAR(255)    NOT NULL,
    updated_at   DATETIME2        NOT NULL,
    updated_by   UNIQUEIDENTIFIER NULL,
    CONSTRAINT pk_system_configs PRIMARY KEY (config_key),
    CONSTRAINT fk_system_configs_updated_by FOREIGN KEY (updated_by) REFERENCES paylink.users (user_id)
);
