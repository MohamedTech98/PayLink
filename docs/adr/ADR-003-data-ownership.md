# ADR-003: Data Ownership — Module-Owned Tables in Shared SQL Server vs. Separate Databases

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision Owners:** PayLink Engineering Team (Database & Architecture Leads)

## Context
PayLink comprises eight modules across Accounts & Wallet, Biller Catalog, Payment Processing, Biller Integration, Fees & Commissions, Fraud Checks, Notifications, and Reconciliation, backed by Microsoft SQL Server 2022 and Flyway migrations (`V1`–`V6`). We need a data-ownership strategy that satisfies NFR-1 (zero double charges, zero negative balances) and NFR-5 (100% auditability) while preserving modular boundaries.

## Options Considered

### Option A: Database-per-Module (Separate Schemas/Instances + Distributed 2PC / Saga)
Each module owns an isolated database instance (`wallet_db`, `payment_db`, `catalog_db`, `notification_db`).
- **Pros:** Physical storage isolation; teams can deploy separate DBMS engines independently.
- **Cons:** Holding funds (`paylink.holds`, `paylink.ledger_entries`), recording payments (`paylink.payments`), recording idempotency keys (`paylink.idempotency_keys`), and writing financial audit rows (`paylink.audit_log_entries`) would require distributed two-phase commit or Sagas. A crash between releasing a hold and transitioning `Failed -> Refunded` (`TC-94`) could leave funds released without updating payment status.

### Option B (Chosen): Logical Module Ownership Within a Single SQL Server Database (`paylink` Schema)
All tables reside in the `paylink` SQL Server schema managed by sequential Flyway migrations (`V1`–`V6`), with strict write ownership per module and cross-module reads/writes mediated exclusively by Java ports/services (`WalletHoldPort`, `AgentWalletCreditPort`, `PaymentExecutionContextProvider`, `AuditLogService`, `SystemConfigService`).
- **Pros:**
  - Single ACID transaction spans `payments`, `payment_state_history`, `holds`, `ledger_entries`, `commissions`, and `audit_log_entries` (`TC-94`, `TC-101`).
  - Foreign-key integrity enforces `ledger_entries` single-source constraint (`ck_ledger_entries_single_source`), immutable audit linkage (`uq_audit_log_entries_ledger_entry_id_not_null`), and per-customer idempotency uniqueness (`uq_idempotency_customer_key`).
  - Easy schema evolution via Flyway (`V1`–`V6`).
- **Cons:** Discipline is required so one module does not bypass another module's service interface to mutate its tables directly.

## Table Ownership Matrix
| Module | Owned Tables |
|---|---|
| Accounts & Wallet | `users`, `wallets`, `holds`, `wallet_topups`, `ledger_entries`, `refunds` |
| Biller Catalog | `billers`, `services` |
| Fees & Commissions | `fee_policies`, `fee_policy_tiers`, `promotions`, `commissions` |
| Payment Processing & Integration | `bill_inquiries`, `payments`, `idempotency_keys`, `payment_state_history`, `biller_exchanges`, `callback_logs`, `requery_attempts`, `requery_tasks` |
| Notifications | `notifications`, `notification_attempts`, `message_templates` |
| Reconciliation | `settlement_files`, `reconciliation_differences` |
| Shared Cross-Cutting | `audit_log_entries`, `system_configs` |

## Decision
Adopt **Option B** and enforce access through module service interfaces and repository adapters.
