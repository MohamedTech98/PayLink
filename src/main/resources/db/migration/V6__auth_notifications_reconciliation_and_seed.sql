-- Member 1 (staff/demo seed), Member 2 (requery lease), and Member 4 (notifications & reconciliation)
-- additive Flyway migration. Existing V1-V5 migrations remain untouched.

-- 1. Member 2 multi-instance lease columns on requery_tasks
IF COL_LENGTH('paylink.requery_tasks', 'claimed_by') IS NULL
BEGIN
    ALTER TABLE paylink.requery_tasks ADD
        claimed_by    NVARCHAR(100) NULL,
        claimed_until DATETIME2     NULL;
END;
GO

-- 2. Member 4 notification fields, attempt history, and message templates
IF COL_LENGTH('paylink.notifications', 'event_type') IS NULL
BEGIN
    ALTER TABLE paylink.notifications ADD
        event_type     NVARCHAR(50)  NULL,
        recipient      NVARCHAR(255) NULL,
        provider_error NVARCHAR(500) NULL;
END;
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'uq_notifications_payment_event_channel'
      AND object_id = OBJECT_ID(N'paylink.notifications')
)
BEGIN
    CREATE UNIQUE INDEX uq_notifications_payment_event_channel
        ON paylink.notifications (payment_id, event_type, channel)
        WHERE payment_id IS NOT NULL AND event_type IS NOT NULL;
END;
GO

IF OBJECT_ID(N'paylink.notification_attempts', N'U') IS NULL
BEGIN
    CREATE TABLE paylink.notification_attempts (
        attempt_id      UNIQUEIDENTIFIER NOT NULL,
        notification_id UNIQUEIDENTIFIER NOT NULL,
        attempt_number  INT              NOT NULL,
        outcome         NVARCHAR(30)     NOT NULL,
        provider_error  NVARCHAR(500)    NULL,
        attempted_at    DATETIME2        NOT NULL,
        CONSTRAINT pk_notification_attempts PRIMARY KEY (attempt_id),
        CONSTRAINT uq_notification_attempts_num UNIQUE (notification_id, attempt_number),
        CONSTRAINT fk_notification_attempts_notification FOREIGN KEY (notification_id)
            REFERENCES paylink.notifications (notification_id)
    );
END;
GO

IF OBJECT_ID(N'paylink.message_templates', N'U') IS NULL
BEGIN
    CREATE TABLE paylink.message_templates (
        template_id UNIQUEIDENTIFIER NOT NULL,
        event_type  NVARCHAR(50)     NOT NULL,
        channel     NVARCHAR(30)     NOT NULL,
        language    NVARCHAR(10)     NOT NULL,
        body        NVARCHAR(1000)   NOT NULL,
        CONSTRAINT pk_message_templates PRIMARY KEY (template_id),
        CONSTRAINT uq_message_templates UNIQUE (event_type, channel, language)
    );
END;
GO

-- 3. Member 4 reconciliation enhancements
IF COL_LENGTH('paylink.settlement_files', 'file_name') IS NULL
BEGIN
    ALTER TABLE paylink.settlement_files ADD
        file_name        NVARCHAR(255) NULL,
        status           NVARCHAR(30)  NOT NULL CONSTRAINT df_settlement_files_status DEFAULT N'COMPLETED',
        matched_count    INT           NOT NULL CONSTRAINT df_settlement_files_matched DEFAULT 0,
        resolved_count   INT           NOT NULL CONSTRAINT df_settlement_files_resolved DEFAULT 0,
        flagged_count    INT           NOT NULL CONSTRAINT df_settlement_files_flagged DEFAULT 0,
        unresolved_count INT           NOT NULL CONSTRAINT df_settlement_files_unresolved DEFAULT 0;
END;
GO

IF COL_LENGTH('paylink.reconciliation_differences', 'payment_reference') IS NULL
BEGIN
    ALTER TABLE paylink.reconciliation_differences ADD
        payment_reference NVARCHAR(100)    NULL,
        paylink_status    NVARCHAR(30)     NULL,
        file_status       NVARCHAR(30)     NULL,
        paylink_amount    DECIMAL(12, 2)   NULL,
        file_amount       DECIMAL(12, 2)   NULL,
        details           NVARCHAR(500)    NULL,
        reviewed_by       UNIQUEIDENTIFIER NULL,
        reviewed_at       DATETIME2        NULL,
        review_note       NVARCHAR(500)    NULL,
        CONSTRAINT fk_reconciliation_differences_reviewed_by FOREIGN KEY (reviewed_by)
            REFERENCES paylink.users (user_id);
END;
GO

-- 4. Seed default message templates (AMB-23)
IF NOT EXISTS (SELECT 1 FROM paylink.message_templates WHERE event_type = N'PAYMENT_COMPLETED' AND channel = N'SMS' AND language = N'en')
BEGIN
    INSERT INTO paylink.message_templates (template_id, event_type, channel, language, body) VALUES
        ('50000000-0000-0000-0000-000000000001', N'PAYMENT_COMPLETED', N'SMS', N'en',
         N'PayLink receipt: Paid {amount} EGP to {biller} (Fee: {fee} EGP, Total: {total} EGP). Ref: {reference}.'),
        ('50000000-0000-0000-0000-000000000002', N'PAYMENT_COMPLETED', N'PUSH', N'en',
         N'Payment {reference} completed for {biller}: {amount} EGP + {fee} EGP fee (Total {total} EGP).'),
        ('50000000-0000-0000-0000-000000000003', N'PAYMENT_COMPLETED', N'EMAIL', N'en',
         N'Your PayLink payment {reference} to {biller} for {amount} EGP (fee {fee} EGP, total {total} EGP) succeeded.'),
        ('50000000-0000-0000-0000-000000000004', N'PAYMENT_FAILED', N'SMS', N'en',
         N'PayLink notice: Payment {reference} to {biller} ({total} EGP) failed ({reason}). Funds released to your wallet.'),
        ('50000000-0000-0000-0000-000000000005', N'PAYMENT_FAILED', N'PUSH', N'en',
         N'Payment {reference} to {biller} failed: {reason}. Held amount {total} EGP returned.'),
        ('50000000-0000-0000-0000-000000000006', N'PAYMENT_FAILED', N'EMAIL', N'en',
         N'Payment {reference} to {biller} for {total} EGP failed due to {reason}. Any hold was released.'),
        ('50000000-0000-0000-0000-000000000007', N'REFUND_APPROVED', N'SMS', N'en',
         N'PayLink refund approved for payment {reference}: {total} EGP credited to your wallet.'),
        ('50000000-0000-0000-0000-000000000008', N'REFUND_APPROVED', N'PUSH', N'en',
         N'Refund approved for {reference}. {total} EGP has been credited back to your wallet.'),
        ('50000000-0000-0000-0000-000000000009', N'REFUND_REJECTED', N'SMS', N'en',
         N'PayLink refund request for {reference} was rejected: {reason}.'),
        ('50000000-0000-0000-0000-000000000010', N'REFUND_REJECTED', N'PUSH', N'en',
         N'Refund request for {reference} was declined: {reason}.');
END;
GO

-- 5. Seed default configuration keys (Requirements.md section 9.5)
INSERT INTO paylink.system_configs (config_key, config_value, updated_at, updated_by)
SELECT v.k, v.val, SYSUTCDATETIME(), NULL
FROM (VALUES
    (N'auth.token_ttl_minutes', N'60'),
    (N'limits.single.min', N'5.00'),
    (N'limits.single.max', N'10000.00'),
    (N'limits.daily.basic', N'5000.00'),
    (N'limits.daily.verified', N'30000.00'),
    (N'commission.agent_rate', N'0.40'),
    (N'velocity.max_payments', N'5'),
    (N'velocity.window_seconds', N'60'),
    (N'velocity.block_minutes', N'10'),
    (N'biller.timeout_seconds', N'10'),
    (N'topupnet.callback_wait_minutes', N'30'),
    (N'idempotency.retention_hours', N'24'),
    (N'requery.delays_minutes', N'1,5,15'),
    (N'notification.max_retries', N'3'),
    (N'notification.retry_delay_seconds', N'1'),
    (N'notification.channels.PAYMENT_COMPLETED', N'SMS,PUSH'),
    (N'notification.channels.PAYMENT_FAILED', N'SMS,PUSH'),
    (N'notification.channels.REFUND_APPROVED', N'SMS,PUSH'),
    (N'notification.channels.REFUND_REJECTED', N'SMS,PUSH'),
    (N'reconciliation.run_time', N'01:00')
) AS v(k, val)
WHERE NOT EXISTS (SELECT 1 FROM paylink.system_configs sc WHERE sc.config_key = v.k);
GO

-- 6. Seed Staff & Demo Users (Password for all demo accounts: PayLink@2026)
-- BCrypt hash generated by Spring Security BCryptPasswordEncoder
DECLARE @DemoPasswordHash NVARCHAR(255) = N'$2a$10$1eyNsSVrDLSBNJL8jcLkx.8KAyRAG5sncTJgm0n8qIN8SP3QjRumK';
DECLARE @AdminId UNIQUEIDENTIFIER = '90000000-0000-0000-0000-000000000001';
DECLARE @SupportId UNIQUEIDENTIFIER = '90000000-0000-0000-0000-000000000002';
DECLARE @AgentId UNIQUEIDENTIFIER = '90000000-0000-0000-0000-000000000003';
DECLARE @SaraId UNIQUEIDENTIFIER = '90000000-0000-0000-0000-000000000004';
DECLARE @OmarId UNIQUEIDENTIFIER = '90000000-0000-0000-0000-000000000005';

IF NOT EXISTS (SELECT 1 FROM paylink.users WHERE phone = N'01000000001')
BEGIN
    INSERT INTO paylink.users (user_id, full_name, phone, email, password_hash, role, verification_level, account_status, blocked_until, created_at)
    VALUES (@AdminId, N'PayLink Admin', N'01000000001', N'admin@paylink.local', @DemoPasswordHash, N'ADMIN', N'VERIFIED', N'ACTIVE', NULL, SYSUTCDATETIME());
    INSERT INTO paylink.wallets (wallet_id, user_id, currency, status, version, created_at)
    VALUES ('91000000-0000-0000-0000-000000000001', @AdminId, 'EGP', N'ACTIVE', 0, SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.users WHERE phone = N'01000000002')
BEGIN
    INSERT INTO paylink.users (user_id, full_name, phone, email, password_hash, role, verification_level, account_status, blocked_until, created_at)
    VALUES (@SupportId, N'Nadia Support', N'01000000002', N'support@paylink.local', @DemoPasswordHash, N'SUPPORT', N'VERIFIED', N'ACTIVE', NULL, SYSUTCDATETIME());
    INSERT INTO paylink.wallets (wallet_id, user_id, currency, status, version, created_at)
    VALUES ('91000000-0000-0000-0000-000000000002', @SupportId, 'EGP', N'ACTIVE', 0, SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.users WHERE phone = N'01000000003')
BEGIN
    INSERT INTO paylink.users (user_id, full_name, phone, email, password_hash, role, verification_level, account_status, blocked_until, created_at)
    VALUES (@AgentId, N'Karim Agent Shop', N'01000000003', N'agent@paylink.local', @DemoPasswordHash, N'AGENT', N'VERIFIED', N'ACTIVE', NULL, SYSUTCDATETIME());
    INSERT INTO paylink.wallets (wallet_id, user_id, currency, status, version, created_at)
    VALUES ('91000000-0000-0000-0000-000000000003', @AgentId, 'EGP', N'ACTIVE', 0, SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.users WHERE phone = N'01012345678')
BEGIN
    INSERT INTO paylink.users (user_id, full_name, phone, email, password_hash, role, verification_level, account_status, blocked_until, created_at)
    VALUES (@SaraId, N'Sara Hassan', N'01012345678', N'sara@paylink.local', @DemoPasswordHash, N'CUSTOMER', N'VERIFIED', N'ACTIVE', NULL, SYSUTCDATETIME());
    INSERT INTO paylink.wallets (wallet_id, user_id, currency, status, version, created_at)
    VALUES ('91000000-0000-0000-0000-000000000004', @SaraId, 'EGP', N'ACTIVE', 0, SYSUTCDATETIME());
    INSERT INTO paylink.wallet_topups (topup_id, wallet_id, processed_by_agent_id, amount, source, status, external_reference, created_at)
    VALUES ('92000000-0000-0000-0000-000000000004', '91000000-0000-0000-0000-000000000004', NULL, 2500.00, N'SIMULATED_CARD', N'COMPLETED', N'SEED-SARA-TOPUP-001', SYSUTCDATETIME());
    INSERT INTO paylink.ledger_entries (entry_id, wallet_id, hold_id, topup_id, commission_id, refund_id, movement_type, amount, direction, bucket, created_at)
    VALUES ('93000000-0000-0000-0000-000000000004', '91000000-0000-0000-0000-000000000004', NULL, '92000000-0000-0000-0000-000000000004', NULL, NULL, N'TOP_UP', 2500.00, N'CREDIT', N'AVAILABLE', SYSUTCDATETIME());
    INSERT INTO paylink.audit_log_entries (audit_id, ledger_entry_id, actor_id, action, entity_type, entity_id, reason, details, created_at)
    VALUES ('94000000-0000-0000-0000-000000000004', '93000000-0000-0000-0000-000000000004', @SaraId, N'WALLET_TOP_UP', N'WALLET', '91000000-0000-0000-0000-000000000004', N'Initial seeded balance via SIMULATED_CARD', NULL, SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.users WHERE phone = N'01098765432')
BEGIN
    INSERT INTO paylink.users (user_id, full_name, phone, email, password_hash, role, verification_level, account_status, blocked_until, created_at)
    VALUES (@OmarId, N'Omar Basic', N'01098765432', N'omar@paylink.local', @DemoPasswordHash, N'CUSTOMER', N'BASIC', N'ACTIVE', NULL, SYSUTCDATETIME());
    INSERT INTO paylink.wallets (wallet_id, user_id, currency, status, version, created_at)
    VALUES ('91000000-0000-0000-0000-000000000005', @OmarId, 'EGP', N'ACTIVE', 0, SYSUTCDATETIME());
    INSERT INTO paylink.wallet_topups (topup_id, wallet_id, processed_by_agent_id, amount, source, status, external_reference, created_at)
    VALUES ('92000000-0000-0000-0000-000000000005', '91000000-0000-0000-0000-000000000005', NULL, 1000.00, N'SIMULATED_CARD', N'COMPLETED', N'SEED-OMAR-TOPUP-001', SYSUTCDATETIME());
    INSERT INTO paylink.ledger_entries (entry_id, wallet_id, hold_id, topup_id, commission_id, refund_id, movement_type, amount, direction, bucket, created_at)
    VALUES ('93000000-0000-0000-0000-000000000005', '91000000-0000-0000-0000-000000000005', NULL, '92000000-0000-0000-0000-000000000005', NULL, NULL, N'TOP_UP', 1000.00, N'CREDIT', N'AVAILABLE', SYSUTCDATETIME());
    INSERT INTO paylink.audit_log_entries (audit_id, ledger_entry_id, actor_id, action, entity_type, entity_id, reason, details, created_at)
    VALUES ('94000000-0000-0000-0000-000000000005', '93000000-0000-0000-0000-000000000005', @OmarId, N'WALLET_TOP_UP', N'WALLET', '91000000-0000-0000-0000-000000000005', N'Initial seeded balance via SIMULATED_CARD', NULL, SYSUTCDATETIME());
END;
GO
