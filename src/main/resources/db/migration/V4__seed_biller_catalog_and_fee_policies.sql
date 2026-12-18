-- Member 3 seed data for the three implemented live biller adapters.
-- NetCo is intentionally not seeded: its optional batch adapter is not implemented.

IF NOT EXISTS (SELECT 1 FROM paylink.fee_policies WHERE policy_name = N'ELECTRICITY_FIXED')
BEGIN
    INSERT INTO paylink.fee_policies
        (fee_policy_id, policy_name, fee_type, fixed_amount, percentage_rate, minimum_fee, maximum_fee, created_at)
    VALUES
        ('20000000-0000-0000-0000-000000000001', N'ELECTRICITY_FIXED', N'FIXED', 2.50, NULL, NULL, NULL,
         SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.fee_policies WHERE policy_name = N'WATER_FIXED')
BEGIN
    INSERT INTO paylink.fee_policies
        (fee_policy_id, policy_name, fee_type, fixed_amount, percentage_rate, minimum_fee, maximum_fee, created_at)
    VALUES
        ('20000000-0000-0000-0000-000000000002', N'WATER_FIXED', N'FIXED', 2.50, NULL, NULL, NULL,
         SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.fee_policies WHERE policy_name = N'MOBILE_PERCENTAGE')
BEGIN
    INSERT INTO paylink.fee_policies
        (fee_policy_id, policy_name, fee_type, fixed_amount, percentage_rate, minimum_fee, maximum_fee, created_at)
    VALUES
        ('20000000-0000-0000-0000-000000000003', N'MOBILE_PERCENTAGE', N'PERCENTAGE', NULL, 0.0150, 1.00,
         NULL, SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.fee_policies WHERE policy_name = N'INTERNET_TIERED')
BEGIN
    INSERT INTO paylink.fee_policies
        (fee_policy_id, policy_name, fee_type, fixed_amount, percentage_rate, minimum_fee, maximum_fee, created_at)
    VALUES
        ('20000000-0000-0000-0000-000000000004', N'INTERNET_TIERED', N'TIERED', NULL, NULL, NULL, NULL,
         SYSUTCDATETIME());
END;

IF NOT EXISTS (
    SELECT 1 FROM paylink.fee_policy_tiers
    WHERE fee_policy_id = '20000000-0000-0000-0000-000000000004' AND lower_amount = 0.00
)
BEGIN
    INSERT INTO paylink.fee_policy_tiers (tier_id, fee_policy_id, lower_amount, upper_amount, fee_amount)
    VALUES ('21000000-0000-0000-0000-000000000001',
            '20000000-0000-0000-0000-000000000004', 0.00, 200.00, 2.00);
END;

IF NOT EXISTS (
    SELECT 1 FROM paylink.fee_policy_tiers
    WHERE fee_policy_id = '20000000-0000-0000-0000-000000000004' AND lower_amount = 200.01
)
BEGIN
    INSERT INTO paylink.fee_policy_tiers (tier_id, fee_policy_id, lower_amount, upper_amount, fee_amount)
    VALUES ('21000000-0000-0000-0000-000000000002',
            '20000000-0000-0000-0000-000000000004', 200.01, NULL, 4.00);
END;

IF NOT EXISTS (SELECT 1 FROM paylink.billers WHERE biller_code = N'ELECTROCO')
BEGIN
    INSERT INTO paylink.billers
        (biller_id, biller_name, biller_code, integration_protocol, status, created_at)
    VALUES
        ('10000000-0000-0000-0000-000000000001', N'ElectroCo', N'ELECTROCO', N'REST/JSON', N'ACTIVE',
         SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.billers WHERE biller_code = N'AQUACO')
BEGIN
    INSERT INTO paylink.billers
        (biller_id, biller_name, biller_code, integration_protocol, status, created_at)
    VALUES
        ('10000000-0000-0000-0000-000000000002', N'AquaCo', N'AQUACO', N'SOAP/XML over HTTP', N'ACTIVE',
         SYSUTCDATETIME());
END;

IF NOT EXISTS (SELECT 1 FROM paylink.billers WHERE biller_code = N'TOPUPNET')
BEGIN
    INSERT INTO paylink.billers
        (biller_id, biller_name, biller_code, integration_protocol, status, created_at)
    VALUES
        ('10000000-0000-0000-0000-000000000003', N'TopUpNet', N'TOPUPNET', N'REST/JSON async', N'ACTIVE',
         SYSUTCDATETIME());
END;

IF NOT EXISTS (
    SELECT 1 FROM paylink.services s
    JOIN paylink.billers b ON b.biller_id = s.biller_id
    WHERE b.biller_code = N'ELECTROCO' AND s.service_type = N'ELECTRICITY'
)
BEGIN
    INSERT INTO paylink.services
        (service_id, biller_id, fee_policy_id, service_name, service_type, required_input_fields,
         minimum_amount, maximum_amount, inquiry_supported, status, created_at)
    VALUES
        ('30000000-0000-0000-0000-000000000001',
         (SELECT biller_id FROM paylink.billers WHERE biller_code = N'ELECTROCO'),
         '20000000-0000-0000-0000-000000000001', N'Electricity', N'ELECTRICITY', N'["meterNumber"]',
         5.00, 10000.00, 1, N'ACTIVE', SYSUTCDATETIME());
END;

IF NOT EXISTS (
    SELECT 1 FROM paylink.services s
    JOIN paylink.billers b ON b.biller_id = s.biller_id
    WHERE b.biller_code = N'AQUACO' AND s.service_type = N'WATER'
)
BEGIN
    INSERT INTO paylink.services
        (service_id, biller_id, fee_policy_id, service_name, service_type, required_input_fields,
         minimum_amount, maximum_amount, inquiry_supported, status, created_at)
    VALUES
        ('30000000-0000-0000-0000-000000000002',
         (SELECT biller_id FROM paylink.billers WHERE biller_code = N'AQUACO'),
         '20000000-0000-0000-0000-000000000002', N'Water', N'WATER', N'["accountNumber"]',
         5.00, 10000.00, 1, N'ACTIVE', SYSUTCDATETIME());
END;

IF NOT EXISTS (
    SELECT 1 FROM paylink.services s
    JOIN paylink.billers b ON b.biller_id = s.biller_id
    WHERE b.biller_code = N'TOPUPNET' AND s.service_type = N'MOBILE'
)
BEGIN
    INSERT INTO paylink.services
        (service_id, biller_id, fee_policy_id, service_name, service_type, required_input_fields,
         minimum_amount, maximum_amount, inquiry_supported, status, created_at)
    VALUES
        ('30000000-0000-0000-0000-000000000003',
         (SELECT biller_id FROM paylink.billers WHERE biller_code = N'TOPUPNET'),
         '20000000-0000-0000-0000-000000000003', N'Mobile Top-up', N'MOBILE', N'["mobileNumber"]',
         5.00, 5000.00, 1, N'ACTIVE', SYSUTCDATETIME());
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'uq_services_biller_service_type' AND object_id = OBJECT_ID(N'paylink.services')
)
BEGIN
    CREATE UNIQUE INDEX uq_services_biller_service_type
        ON paylink.services (biller_id, service_type);
END;
