# ADR-004: Architecture Style Selection & Quality Attribute Analysis

- **Status:** Accepted (Phase 2 Evolution)
- **Date:** 2026-12-18
- **Decision Owners:** PayLink Engineering Team

## 1. Architectural Style Decision: Layered Modular Monolith vs. Hexagonal Modular Monolith + Broker Workers

### Option A: Traditional Layered Modular Monolith
Controllers -> Services -> Repositories inside Spring Boot with shared DTOs and direct `RestTemplate`/`HttpClient` calls inside services.
- **Trade-offs:** Simple initial wiring, but external biller formats (`ElectroCo` v2 piasters/HMAC, `AquaCo` SOAP/XML, `TopUpNet` async webhooks) easily leak into core domain services, violating NFR-4.

### Option B (Chosen): Hexagonal Modular Monolith + RabbitMQ Async Workers
Core modules expose domain ports (`BillerPort`, `WalletHoldPort`, `PaymentRepository`, `PaymentInquiryRepository`, `PaymentHistoryRepository`, `AgentWalletCreditPort`, `NotificationProviderPort`, `ReconciliationRepository`) while adapters isolate SQL Server persistence, external biller protocols, and notification/reconciliation delivery over RabbitMQ.

---

## 2. One-Page Quality Attribute Analysis (Performance, Availability, Modifiability)

### Performance (NFR-2: 100 Payments/sec Sustained for 1 Minute)
- **Hot-Path Lock Minimization:** `PaymentProcessingService` explicitly executes external biller HTTP/SOAP calls *outside* database transactions (`PaymentTransactionService` opens short transactions for `createIdempotently`, `placeHold`, `markSentToBiller`, and `complete`/`fail`). SQL Server row locks (`UPDLOCK, HOLDLOCK`) on `wallets` and `payments` are held for milliseconds rather than waiting 2–4 seconds on `AquaCo` or 10 seconds on a timeout.
- **Async Offloading:** SMS, Push, and Email rendering, network delivery, and 3-attempt retry loops run asynchronously through RabbitMQ (`notifications.queue` / `notifications.retry.queue`), keeping HTTP payment worker threads free to sustain 100+ TPS.
- **Scalability Path:** Stateless application replicas share SQL Server with optimistic locking (`wallets.version`) and DB lease claims (`requery_tasks.claimed_by`, `claimed_until`), avoiding duplicate status re-queries under horizontal scaling.

### Availability & Resilience (NFR-3: Biller Outage Isolation & Graceful Degradation)
- **Per-Biller Timeouts & Bulkhead Isolation:** `AbstractHttpBillerAdapter` enforces dynamic per-request connect and read timeouts (`biller.timeout_seconds = 10`, editable live via `/api/admin/config`). If `ElectroCo` stalls for 12s, `ElectroCo` payments transition safely to `UNKNOWN` (preserving holds for 1/5/15m re-queries and nightly reconciliation), while `AquaCo` and `TopUpNet` continue serving payments unimpeded (`TC-74`).
- **Notification Provider Outages (Hard Case #5):** `NotificationEventConsumer` decouples notification delivery from payment finality. Total SMS/Push provider failure routes messages to `notifications.retry.queue` (TTL DLX) and terminal `notifications.dlq` after 3 retries (`UNDELIVERED`), never failing or rolling back completed payments.
- **Restart Recovery:** `PaymentResolutionService.resumePendingPaymentsAfterRestart()` reloads persisted `UNKNOWN` payments and pending `SENT_TO_BILLER` callback deadlines on `ApplicationReadyEvent`, eliminating timer loss across restarts.

### Modifiability (NFR-4: Adding New Billers & Absorbing ElectroCo v2)
- **Hexagonal Biller Boundary:** `BillInquiryService`, `PaymentProcessingService`, `PaymentTransactionService`, `WalletService`, `FraudCheckChain`, `FeeCalculator`, `NotificationService`, and `ReconciliationService` depend exclusively on `BillerPort` and `BillerAdapterFactory`.
- **Change Isolation Proof (ElectroCo v2 & NewCo):**
  - Moving `ElectroCo` from v1 to v2 (`meter_id`, `amount_piasters`, `payment_ref`, `X-PayLink-Signature` HMAC-SHA256) modified **only** `ElectroCoAdapter` and `BillerIntegrationConfiguration` / environment config.
  - Adding a brand-new biller (`NewCo` in `TC-105`) requires only implementing `BillerPort`, registering it in `BillerAdapterFactory` / config, and inserting catalog configuration—verified by automated source-scan assertions in `ExtensibilityPendingTest`.
