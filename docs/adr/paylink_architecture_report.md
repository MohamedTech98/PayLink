# Architecture Report & Decision Record (ADR-001): PayLink Backend Architecture

**Role:** Software Architect

**Project:** PayLink — Utility Bill-Payment & Digital Wallet Backend

**Target Stack:** Java 21, Spring Boot 3.5.7, Microsoft SQL Server 2022, Flyway, **RabbitMQ (Message Broker)**, Docker Compose

## 1. Executive Summary & Architectural Style

PayLink adopts a **Hexagonal Modular Monolith** for its core transactional domain, integrated with a **Durable Message Broker (RabbitMQ)** and dedicated asynchronous workers to drive fault-tolerant processing for `Notifications` and `Reconciliation`.

* **Core Transactional Path (Synchronous, ACID):** `Accounts & Wallet`, `Biller Catalog`, `Fraud Checks`, `Fees & Commissions`, and `Payment Processing` run inside a single deployable Spring Boot application (`com.paylink.<module>`) with strict package boundaries and a single SQL Server 2022 database (`paylink` schema).

* **External Biller Boundary (Hexagonal Ports & Adapters):** `Biller Integration` isolates external utility providers (`ElectroCo`, `AquaCo`, `TopUpNet`, `NetCo`) behind a domain port (`BillerGateway`).

* **Downstream Side-Effects (Asynchronous, Broker-Backed Workers):** When a payment transitions to `Completed`, `Failed`, or `Rejected`, the core publishes a durable message to **RabbitMQ**. A dedicated **Notification Worker** pulls messages from the queue and dispatches them to external Email, SMS, and Push providers—using RabbitMQ's **Dead-Letter Queue (DLQ)** retry mechanism whenever a provider is unavailable—while a separate **Reconciliation Subsystem** processes nightly settlement files without ever blocking the payment hot-path.

## 2. System Context & Architecture Diagrams

### 2.1 System Context Diagram (C4 Level 1)

The System Context diagram illustrates how our primary actors (**Customer**, **Agent**, **Admin**, and **Support Employee**) and external systems (**External Billers** and **External Providers**) interact with the PayLink platform.

![PayLink System Context Diagram](../../Diagrems/system_context.jpeg)
*Figure 1: PayLink System Context Diagram (replace the path above with your saved image link).*

### 2.2 High-Level System Architecture

The high-level architecture shows the **Modular Monolith** core, **Microsoft SQL Server 2022**, **RabbitMQ Message Broker**, and external biller integrations.

![PayLink System Architecture Diagram](../../Diagrems/high_level.jpeg)
*Figure 2: PayLink High-Level System Architecture (replace the path above with your saved image link).*

### 2.3 Component System Diagram (C4 Level 3)

The Component diagram breaks the platform down into its internal subsystems, design patterns (`State`, `Chain of Responsibility`, `Strategy`, `Factory`, `Adapter`), and the asynchronous **Notification Worker** + **DLQ** retry flow.

![PayLink Component System Diagram](../../Diagrems/component_system.jpeg)
*Figure 3: PayLink Component System Diagram (replace the path above with your saved image link).*

### 2.4 Textual Architecture Overview

```
+---------------------------------------------------------------------------------------+
|                                   INBOUND ADAPTERS                                    |
|     [ REST API Controllers (OpenAPI) ]          [ TopUpNet Webhook Callback API ]     |
+------------------------------------+------------------------------+-------------------+
                                     |                              |
                                     v                              v
+---------------------------------------------------------------------------------------+
|                   CORE MODULAR MONOLITH (Spring Boot / Java 21)                       |
|                                                                                       |
|  +-----------------------+    +-------------------------+    +---------------------+  |
|  |  Payment Processing   |--->|      Fraud Checks       |    |   Biller Catalog    |  |
|  | (State + Idempotency) |    | (Chain of Resp. Rules)  |    +---------------------+  |
|  +-----------+-----------+    +-------------------------+                             |
|              |                                                                        |
|              +---------------> [ Accounts & Wallet ] (ACID Ledger, Holds, Locks)      |
|              +---------------> [ Fees & Commissions ] (Strategy Pricing + 40% Split)  |
|              |                                                                        |
|              | (Outbound Port)                             (AMQP Publish)             |
+--------------|----------------------------------------------------|-------------------+
               |                                                    |
               v                                                    v
+---------------------------------------+     +-----------------------------------------+
|     BILLER INTEGRATION ADAPTERS       |     |       MESSAGE BROKER (RabbitMQ)         |
|  - ElectroCoAdapter (REST v1 -> v2)   |     |  - Exchange: paylink.events (Topic)     |
|  - AquaCoAdapter (SOAP/XML, 2-4s)     |     |  - Queue: notifications.queue           |
|  - TopUpNetAdapter (Async + Callback) |     |  - Retry / DLQ (TTL -> Resend Later)    |
|  - NetCoAdapter (Batch CSV)           |     |  - Queue: reconciliation.queue          |
+---------------------------------------+     +----------+--------------------+---------+
                                                         |                    |
                                            (Consume /   |                    | (Consume)
                                             NACK->DLQ)  v                    v
                                              +----------------------+ +-------------------------+
                                              | NOTIFICATION WORKER  | | RECONCILIATION WORKER   |
                                              | - Pulls from Queue   | | - SettlementParser      |
                                              | - TemplateEngine     | | - DiscrepancyMatcher    |
                                              | - Max 3 Retries      | | - ReportGenerator       |
                                              +----------+-----------+ +-------------------------+
                                                         |
                                            (If Available: Push)
                                                         v
                                              +----------------------+
                                              |  EXTERNAL PROVIDERS  |
                                              | - SMS Gateway        |
                                              | - Email Service      |
                                              | - Push Notification  |
                                              +----------------------+

```

### Notification Worker & DLQ Retry Flow

To guarantee resilience when external Email, SMS, or Push providers are down (Hard Case #5), the **Notification Worker** manages delivery using an explicit RabbitMQ acknowledgment and Dead-Letter Queue loop:

1. **Consume:** The Notification Worker pulls payment event messages from `notifications.queue` and renders the message payload via `TemplateEngine`.

2. **Provider Available (`ACK`):** If the external SMS, Email, or Push provider responds successfully, the worker pushes the notification, sends an `ACK` to RabbitMQ, and marks the notification record as `SENT` in SQL Server.

3. **Provider Down (`NACK`** $\rightarrow$ **`DLQ`):** If the external provider is unavailable or times out, the worker rejects the message without immediate requeue (`basic.nack(requeue=false)`). RabbitMQ automatically routes the message to the **Retry / Dead-Letter Queue (DLQ)** with a configured Time-To-Live (TTL) so the worker does not spin in a tight failure loop.

4. **Resend Later & Max 3 Retries:** Once the TTL expires, RabbitMQ dead-letters the message back into `notifications.queue` for the worker to attempt delivery again. After **3 failed attempts**, the worker stops retrying, parks the message in a terminal DLQ for support inspection, and marks the notification as `UNDELIVERED` in the database—ensuring the completed payment itself is never rolled back or delayed.

## 3. Mapping Business Rules & Quality Attributes to the Architecture

Every architectural choice in PayLink is directly derived from the assignment's non-functional requirements (NFRs) and business rules:

| Quality Attribute / Business Rule | Requirement from Brief | Architectural Mechanism in PayLink | 
| ----- | ----- | ----- | 
| **Correctness** (Zero double charges, zero negative balances) | Immutable ledger entries, hold-before-pay, concurrent wallet requests (Hard Case #4), idempotency keys (Hard Case #1), `BigDecimal` only. | **Single SQL Server ACID Transactions** with pessimistic/optimistic locking on wallet rows + unique `idempotency_key` constraint inside the Modular Monolith. | 
| **Performance** (100 TPS sustained for 1 min) | Sustain 100 payments/sec against mock billers without thread starvation. | Fast in-memory inter-module calls for fraud/fees/wallet + **RabbitMQ & Notification Worker** offloading slow SMS/Email/Push I/O and batch reconciliation off the HTTP request threads. | 
| **Resilience** (Fault Isolation & Provider Outages) | SMS/Email provider down must not fail payments; retry 3 times then mark `UNDELIVERED` (Hard Case #5). `AquaCo` outage must not stop `ElectroCo`. | **Notification Worker + RabbitMQ DLQ (TTL)** buffers and retries notifications when external providers are down. Per-biller **10s HTTP/SOAP timeouts & bulkheads** isolate slow/failing billers. | 
| **Modifiability** (New Billers & ElectroCo v2) | Adding a biller or absorbing **ElectroCo v2** (field renames, pounds $\rightarrow$ piasters, HMAC signing) touches *only* `Biller Integration` + config (Hard Case #8). | **Hexagonal Ports & Adapters** (`BillerGateway` interface + Factory). Currency conversion (`EGP` $\leftrightarrow$ piasters) and signing live strictly inside `ElectroCoV2Adapter`. | 
| **State Integrity** (Payment Lifecycle & Unknown Retries) | Strict 8-state machine; `Unknown` is never auto-refunded and is re-queried after 1, 5, and 15 minutes before reconciliation. | **State Pattern** inside `Payment Processing` enforcing legal transitions + scheduled/queued retry jobs for `Unknown` payments + idempotent `TopUpNet` callback handler (Hard Case #6). | 
| **Auditability & Testability** | 100% of money movements & admin actions audited; $\ge 70\%$ line coverage on domain logic in CI. | Atomic audit-log inserts in the same DB transaction as ledger entries; pure domain classes decoupled from Spring/HTTP/SOAP make unit & TDD testing fast. | 

## 4. Key Trade-Off: Message Broker (RabbitMQ) vs. In-Process Event Bus

A critical architectural decision for Phase 2 is how `Payment Processing` communicates with `Notifications` and `Reconciliation`. We evaluated an **In-Process Event Bus** (e.g., Spring's `ApplicationEventPublisher`) against a **Dedicated Message Broker** (**RabbitMQ** running in Docker Compose) paired with a dedicated **Notification Worker**.

| Criterion | **Chosen: Message Broker (RabbitMQ) + Worker** | **Alternative: In-Process Event Bus (Spring Events)** | 
| ----- | ----- | ----- | 
| **External Provider Outage Handling (Hard Case #5)** | **Excellent:** If the SMS/Email/Push provider is down, the worker `NACK`s messages into the durable DLQ so they are automatically redelivered later when the provider recovers. | **Poor:** Events live only in JVM RAM. If the provider is down for an extended period or the app restarts, pending notifications are permanently lost. | 
| **Retry & Dead-Letter Management (3 Retries** $\rightarrow$ **`UNDELIVERED`)** | **Native:** RabbitMQ supports delayed retry queues (via TTL + Dead-Letter Exchanges) and a terminal DLQ to mark messages `UNDELIVERED` after exactly 3 failed attempts. | **Manual & Fragile:** Requires custom in-memory retry loops or polling database tables, consuming application threads and risking duplicate sends on restart. | 
| **Durability & Crash Recovery** | **High:** Persistent queues survive application crashes, deployments, and container restarts with zero message loss. | **None:** Any unhandled crash or rolling restart wipes all in-flight asynchronous events. | 
| **Backpressure & 100 TPS Throughput** | **High:** Decouples producer speed (100 TPS) from slow consumer speed (external SMS/Email APIs). RabbitMQ absorbs traffic spikes smoothly while the worker pulls at a controlled rate. | **Moderate:** Even with `@Async`, a spike in slow SMS calls can saturate the JVM's bounded thread pool and drop tasks or degrade payment latency. | 
| **Independent Deployment / Evolution** | **Ready:** Allows the `Notification Worker` or `Reconciliation` consumer to be extracted into separate containers/services in `docker compose` without changing the core payment code. | **Locked In:** Tightly binds publishers and subscribers to the same JVM process. | 
| **Operational Complexity** | **Moderate:** Adds one lightweight container (`rabbitmq:3-management`) to `compose.yaml` and requires idempotent consumers. | **Very Low:** Zero extra infrastructure; built into Spring Boot. | 

### Decision Rationale

We choose **RabbitMQ (Message Broker) with a dedicated Notification Worker** over an in-process Event Bus. Because PayLink is a financial system where customers **must** receive receipts on completion or failure even when external SMS/Email/Push gateways experience outages, in-memory event buses are too fragile. RabbitMQ + the Notification Worker directly satisfy Hard Case #5, natively model the `NACK` $\rightarrow$ DLQ $\rightarrow$ 3-retry-then-`UNDELIVERED` business rule, protect our 100 TPS target from external I/O lag, and fulfill the Phase 2 architectural evolution requirement cleanly inside Docker Compose.

## 5. Disadvantages (Cons) of Our Chosen Architecture & Mitigations

1. **Risk of Module Boundary Erosion:** Because the core modules share one JVM and repository, developers could accidentally inject another module's JPA repository instead of calling its service interface.

   * *Mitigation:* Enforce package-private repositories and verify module boundaries in PR reviews and tests.

2. **Coarse-Grained Scaling of Core Modules:** `Payment Processing`, `Wallet`, and `Biller Catalog` scale together as one container.

   * *Mitigation:* Stateless core containers can be horizontally scaled behind a load balancer while the Notification Worker and Reconciliation consumers scale independently.

3. **Shared JVM Thread Pool Risk:** Slow synchronous billers (e.g., `AquaCo` taking 2–4 seconds or timing out at 10 seconds) can tie up web worker threads and impact fast `ElectroCo` traffic.

   * *Mitigation:* Configure strict per-biller HTTP/SOAP timeouts (10s max) and isolated connection pools/bulkheads per adapter.

4. **Hexagonal Boilerplate:** Defining ports, DTOs, and per-biller adapters requires more classes than a simple 3-tier CRUD app.

   * *Mitigation:* Worth the upfront cost—it makes adding new billers and applying the ElectroCo v2 change trivial and risk-free.

5. **Broker Operational & Delivery Semantics:** RabbitMQ provides *at-least-once* delivery, meaning the Notification Worker could receive the same message twice during a network blip.

   * *Mitigation:* Make the Notification Worker and Reconciliation consumers **idempotent** by checking `payment_id` / `notification_id` status in SQL Server before dispatching.

## 6. Why This Style Has Fewer Cons Than Alternative Styles

| Dimension | **Chosen: Hexagonal Modular Monolith + RabbitMQ** | **Alternative A: Full Microservices** | **Alternative B: Traditional 3-Tier Monolith** | **Alternative C: Pure Event-Driven (Choreography)** | 
| ----- | ----- | ----- | ----- | ----- | 
| **Financial Consistency (Ledger & Holds)** | **Strong (ACID):** Single-DB atomic transactions prevent negative balances and double charges. | **High Risk:** Requires distributed Sagas and eventual consistency across Wallet and Payment DBs. | **Strong (ACID):** Single-DB transactions, but business rules often leak into controllers. | **Very Complex:** Synchronous balance checks across async streams risk race conditions. | 
| **External Provider Resilience (SMS/Email & Billers)** | **Strong:** Notification Worker + RabbitMQ DLQ buffers notifications during provider outages; Hexagonal adapters isolate billers. | **Strong:** Isolated per service, but adds network hops and circuit-breaker overhead everywhere. | **Poor:** Synchronous SMS/Email retries block HTTP threads and crash 100 TPS performance. | **Strong:** Non-blocking, but hard to trace and enforce strict per-wallet ordering. | 
| **Absorbing ElectroCo v2 Change** | **Optimal:** Contained strictly inside `ElectroCoV2Adapter` + config. | **Good:** Contained in one service, but requires independent service deployment/versioning. | **Poor:** External JSON/XML schemas and piaster units leak into core services. | **Moderate:** Requires event schema versioning across multiple topics. | 
| **CI/CD & Team Velocity** | **High:** Single JAR, single Flyway history, simple `docker compose up` (App + SQL Server + RabbitMQ + Mocks). | **Very Low:** 8+ Dockerfiles, API gateway, service discovery, and distributed tracing overhead. | **High Initially:** Fast start, but degrades rapidly during Phase 2 changes. | **Low:** Steep debugging curve for live lab evaluation. | 

### Final Verdict

The **Hexagonal Modular Monolith + RabbitMQ with dedicated async workers** gives PayLink the exact balance its domain demands: **ACID strictness** where money is moved, **Hexagonal isolation** where external biller APIs change, and **durable Message Broker queuing with DLQ retries** where external notification providers can fail—all without the crippling operational overhead of Full Microservices or the fragility of a 3-Tier Monolith.