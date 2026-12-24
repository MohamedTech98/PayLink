# PayLink: Digital Wallet & Bill Payment Platform

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-orange?logo=openjdk" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5.7-6DB33F?logo=springboot" alt="Spring Boot" />
  <img src="https://img.shields.io/badge/Database-SQL%20Server-CC2927?logo=microsoftsqlserver" alt="SQL Server" />
  <img src="https://img.shields.io/badge/Build-Maven-C71A36?logo=apachemaven" alt="Maven" />
  <img src="https://img.shields.io/badge/Containerized-Docker-2496ED?logo=docker" alt="Docker" />
  <img src="https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?logo=githubactions" alt="GitHub Actions" />
</p>

**PayLink lets customers and agents pay utility bills from an EGP wallet.** It is a Phase 2 university software engineering project with a Spring Boot API, a role-based web portal, and three simulated billers. The full stack runs locally; it does not move real money or contact live billers.

[Architecture](#architecture) · [Payment lifecycle](#payment-lifecycle) · [Run locally](#run-locally) · [API](#api) · [Testing and CI](#testing-and-ci)

## The problem PayLink solves

A customer shouldn't have to visit a utility office to pay a bill. Bringing multiple billers into one wallet makes that easier for customers, but it creates a harder problem for the backend: billers speak different protocols and don't always respond when expected.

Suppose the biller accepts a payment, but PayLink times out before it receives the reply. Treating the timeout as a failure could return money that was already sent. Asking the customer to retry as a new payment could charge them twice. PayLink distinguishes an **unconfirmed outcome** from a **confirmed failure** and keeps a record support can investigate.

> **Project status:** **Complete Phase 2 system.** All 8 modules (Accounts & Wallet with JWT/BCrypt RBAC, Biller Catalog, Payment Processing & Idempotency, Biller Integration v2, Fees & Commissions, Fraud Checks, RabbitMQ-backed Notifications with DLQ retries, and Nightly Reconciliation + Refunds + Daily Totals) plus a multi-role Web Portal GUI are implemented and verified.

| Objective | How PayLink addresses it |
| --- | --- |
| Protect wallet funds | Reserve funds before sending a payment, record movements in a ledger, and use idempotency keys to handle repeated requests. |
| Recover from uncertain outcomes | Keep funds on hold while an outcome is unknown; use callbacks, status rechecks, and settlement reconciliation to resolve it. |
| Integrate different billers | Put provider-specific request formats and response handling behind one biller interface. |
| Keep operations traceable | Record payment transitions, biller exchanges, ledger movements, and audit events; expose timelines and reconciliation reports to staff. |
| Keep slow work out of the payment path | Process notification delivery and queued reconciliation separately from wallet and payment updates. |

## What the system does

| Role | Main workflows |
| --- | --- |
| **Customer** | Register and sign in, top up a demo wallet, inquire about a bill, review its fee, pay, and view balances, history, and notifications. |
| **Agent** | Make assisted payments for customers and receive a commission on eligible completed payments. |
| **Support** | Look up payment timelines, investigate unresolved payments and settlement differences, and review refund requests. |
| **Administrator** | Manage billers and services, fees, promotions, and limits; review daily totals and audit records. |

### Biller integrations

| Biller | Service | Integration | Phase 2 status |
| --- | --- | --- | --- |
| ElectroCo | Electricity | Signed REST/JSON requests; the adapter converts EGP to integer piasters | Implemented with a local mock |
| AquaCo | Water | SOAP-style XML over HTTP | Implemented with a local mock |
| TopUpNet | Mobile top-up | REST/JSON with an asynchronous callback | Implemented with a local mock |
| NetCo | Internet | Proposed batch CSV biller adapter | Optional; not active |

**Settlement CSVs are a separate feature.** PayLink can compare its payment records with CSV settlement data and report discrepancies. That does not mean the NetCo payment adapter is implemented.

## Architecture

PayLink is a **hexagonal modular monolith**: the portal and REST API run in one Spring Boot application, with Java module boundaries for the domain and adapters for SQL Server, billers, and messaging. RabbitMQ is a separate service; the notification and reconciliation consumers run in the application, not as separately deployed microservices.

```mermaid
flowchart LR
    Users["Customer · Agent · Support · Admin"]

    subgraph App["PayLink · Spring Boot application"]
        Portal["Web portal"]
        API["REST controllers and role-based access"]
        Core["Payment orchestration"]
        Rules["Catalog · Fees and commissions · Fraud checks"]
        Wallet["Accounts · Wallet · Ledger"]
        Ops["Support · Refunds · Admin"]
        Adapters["Biller adapters"]
        Notify["Notification consumer"]
        Recon["Reconciliation service"]
        Portal --> API
        API --> Core
        API --> Wallet
        API --> Ops
        Core --> Rules
        Core --> Wallet
        Core --> Adapters
        Ops --> Recon
    end

    Users --> Portal
    Adapters --> Billers["ElectroCo · AquaCo · TopUpNet mocks"]
    Billers -.->|TopUpNet callback| API
    Core --> DB[("SQL Server")]
    Wallet --> DB
    Ops --> DB
    Core -->|Payment events after commit| MQ["RabbitMQ"]
    Ops -->|Async reconciliation request| MQ
    MQ --> Notify
    MQ --> Recon
    Notify --> Delivery["Simulated SMS · Email · Push"]
    CSV["Biller settlement CSVs"] --> Recon
    Recon --> DB
```

### Why these boundaries?

- **One database for money movement.** Wallet holds, captures, and releases can be committed with their corresponding payment updates in short SQL Server transactions. Balances come from ledger entries, and money is represented with `BigDecimal`. The biller HTTP call happens outside those database transactions.
- **One interface for billers.** Payment processing works through `BillerPort` and `BillerAdapterFactory`. When ElectroCo moved to a signed API that represents money in piasters, the provider-specific changes stayed in the integration layer instead of changing the wallet or payment lifecycle.
- **A queue for work that can finish later.** Payment notification events are published after commit. Failed delivery goes through a delayed retry queue; exhausted messages go to a dead-letter queue for inspection, without reversing the payment. Reconciliation can also be queued, and a scheduled run checks settlement CSVs.
- **A shared database, not shared ownership of every table.** Modules own their records. Wallet owns balances and ledger entries; payment owns idempotency records and state history; reconciliation stores its own review results. See the [data ownership ADR](docs/adr/ADR-003-data-ownership.md).

| Module | Responsibility |
| --- | --- |
| Accounts & wallet | Authentication, account roles, wallet top-ups, holds, captures, releases, and ledger entries |
| Biller catalog & integration | Discover active services and their required inputs; translate requests and responses at each provider boundary |
| Payment processing | Create payments from inquiries, handle idempotency, enforce state transitions, and process callbacks and rechecks |
| Fees, commissions & fraud checks | Calculate quotes and commissions; check transaction bounds, account status, daily limits, and payment velocity |
| Notifications | Deliver simulated receipts and refund updates with retries and failure history |
| Reconciliation, refunds & admin | Compare settlement records, review discrepancies and refund requests, and report daily totals and audit events |

The [architecture report](docs/adr/paylink_architecture_report.md), [module communication ADR](docs/adr/ADR-002-module-communication.md), and [final report](docs/FINAL_REPORT.md) explain the design trade-offs in more detail.

## Payment lifecycle

1. **Inquire.** PayLink looks up the bill through the provider adapter and returns the bill amount, service fee, and total for review.
2. **Confirm.** The client submits the inquiry ID, expected total, and an `Idempotency-Key`. Reusing the key with the same request returns the existing payment response; using it for a different payment request is rejected.
3. **Hold and send.** After validation and fraud checks, PayLink reserves the funds and sends the request to the biller. If the checks fail or the wallet cannot cover the total, PayLink rejects the payment without sending it.
4. **Resolve.** Confirmed success captures the hold. Confirmed failure releases it. When the biller accepts work for later completion, PayLink can wait for a callback. An uncertain result moves the payment to `UNKNOWN`; the funds stay held while PayLink rechecks the status or investigates through reconciliation.

```mermaid
stateDiagram-v2
    [*] --> INITIATED
    INITIATED --> REJECTED: Checks fail or insufficient funds
    INITIATED --> FUNDS_HELD: Funds reserved
    FUNDS_HELD --> SENT_TO_BILLER: Dispatch request
    SENT_TO_BILLER --> COMPLETED: Confirmed success
    SENT_TO_BILLER --> FAILED: Confirmed failure
    SENT_TO_BILLER --> UNKNOWN: Outcome uncertain
    UNKNOWN --> COMPLETED: Later confirmed success
    UNKNOWN --> FAILED: Later confirmed failure
    FAILED --> REFUNDED: Release hold
    REJECTED --> [*]
    COMPLETED --> [*]
    REFUNDED --> [*]
```

Here, `REFUNDED` means that held funds were released after a confirmed payment failure. A refund requested **after a completed payment** has a separate approval workflow and record.

## Run locally

The project brief defines four biller integration scenarios. Three adapters are currently implemented; NetCo remains optional and is not seeded as an active catalog item until its CSV batch adapter is delivered:

| Biller | Service | Integration Type |
|---|---|---|
| ElectroCo | Electricity | REST / JSON |
| AquaCo | Water | SOAP-style XML over HTTP |
| TopUpNet | Mobile Top-up | REST / JSON with asynchronous callback |
| NetCo | Internet | Daily batch CSV |

These different integration styles are intended to be handled behind a common biller integration boundary.

## Financial & Reliability Principles

PayLink is designed with the following rules in mind:

- **Idempotency:** Repeated payment requests must not result in duplicate charges.
- **Exact Money Handling:** Use `BigDecimal` for monetary values; never use floating-point types for financial calculations.
- **Wallet Consistency:** Concurrent transactions must never cause a wallet balance to become negative.
- **Auditability:** Financial movements must be traceable.
- **Failure Handling:** A biller outage should not prevent payments to other billers.
- **Safe Refunds:** Funds should only be released when the payment outcome is known.
- **Extensibility:** New billers should be added without modifying unrelated business modules.

## Quick Start (Run Everything in Two Commands)

Prerequisites: Docker Desktop (with Docker Compose v2).

1. Configure local environment secrets from the template:
   ```bash
   cp .env.example .env
   ```
2. Start SQL Server, RabbitMQ, Mock Billers, Backend API, and Web GUI:
   ```bash
   docker compose up --build -d
   ```

Once running, open:
- **PayLink Web Portal (GUI):** http://localhost:8080
- **OpenAPI / Swagger UI:** http://localhost:8080/swagger-ui/index.html
- **RabbitMQ Management Console:** http://localhost:15672 (user/pass in `.env`, default `paylink` / `paylink_local_rabbit`)
- **Health Check:** http://localhost:8080/actuator/health

### Seeded Demo Accounts (Password: `PayLink@2026`)
| Role | Phone | Notes |
|---|---|---|
| Verified Customer | `01012345678` | Sara Hassan — 2,500.00 EGP seeded balance (30,000 EGP daily limit) |
| Basic Customer | `01098765432` | Omar Basic — 1,000.00 EGP seeded balance (5,000 EGP daily limit) |
| Agent | `01000000003` | Karim Agent Shop — earns 40% fee commission on assisted payments |
| Support Employee | `01000000002` | Nadia Support — payment timeline search, block/unblock, refunds, reconciliation |
| Administrator | `01000000001` | PayLink Admin — daily totals, catalog, fees/promotions, live config, audit logs, outage lab |

## Getting Started (Detailed)

### Prerequisites

Make sure you have the following installed:

- [Git](https://git-scm.com/)
- [Docker Desktop](https://www.docker.com/products/docker-desktop/) or Docker Engine with Docker Compose
- Java 21 and Maven (only if you want to build or run the application outside Docker)

### 1. Clone the Repository

```bash
git clone https://github.com/MohamedTech98/PayLink.git
cd PayLink
cp .env.example .env
```

On Windows PowerShell, use `Copy-Item .env.example .env`. Review [.env.example](.env.example), set strong local-only secret values in `.env`, and do not commit it. The demo accounts and Compose configuration are for local use only.

```bash
docker compose up --build -d
docker compose ps
```

Compose starts SQL Server, RabbitMQ, the three biller mocks, and the PayLink app. The one-shot `database-init` service is expected to exit successfully after creating the database; Flyway applies the schema when the app starts.

| Resource | URL |
| --- | --- |
| PayLink web portal | [localhost:8080](http://localhost:8080) |
| Swagger UI | [localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html) |
| App health | [localhost:8080/actuator/health](http://localhost:8080/actuator/health) |
| RabbitMQ management | [localhost:15672](http://localhost:15672), using the credentials in `.env` |

### Try a payment in the portal

1. Open the portal and select **Verified Customer** under **One-Click Demo Accounts**.
2. Select a biller, enter the requested account or meter details, and run an inquiry.
3. Check the quoted bill, fee, and total, then confirm the payment. Review the resulting history entry and wallet balance.
4. Select **Test Replay** to resend the same request with the same key. Check that the replay does not create a second debit.

Other seeded roles are selectable from the same sign-in screen. If the app is not ready, run `docker compose logs database-init app`. Stop it with `docker compose down`. Use `docker compose down -v` **only** to delete the persisted database and reset local data.

## API

Use Swagger UI for the full request and response schemas. A typical API client authenticates, finds a biller service, creates an inquiry, and confirms the quoted payment.

| Method and path | What it does |
| --- | --- |
| `POST /api/v1/auth/login` | Signs in and returns a bearer token |
| `GET /api/catalog/billers` | Lists active billers |
| `GET /api/catalog/billers/{billerCode}/services` | Lists active services and their required inputs |
| `POST /api/payments/inquiries` | Looks up the bill and quotes the fee and total |
| `POST /api/payments` | Confirms a quoted payment using an `Idempotency-Key` header |
| `GET /api/payments/{paymentReference}` | Looks up a payment visible to the signed-in user |
| `GET /api/support/payments/{paymentReference}` | Retrieves the support payment timeline |
| `GET /api/admin/daily-totals` | Returns daily operational totals |

## Testing and CI

**Stack:** Java 21, Spring Boot 3.5.7, Spring Security, Spring Data JPA and JDBC, SQL Server 2022, Flyway, RabbitMQ, Maven, and Docker Compose.

Run the standard build and test checks with Java 21 and Maven:

```bash
mvn clean verify
```

To run the opt-in SQL Server integration tests on Windows, configure `.env`, start Docker Desktop, and run this from the repository root:

```powershell
.\scripts\test-sqlserver-docker.ps1
```

This starts SQL Server, RabbitMQ, and the biller mocks and runs `mvn -Pdocker-it clean verify`. See the [integration testing guide](docs/SQLSERVER_DOCKER_INTEGRATION.md) for setup and cleanup. The [GitHub Actions workflow](.github/workflows/ci.yml) runs Checkstyle and Maven verification, enforces the 70% domain line-coverage gate, and builds the app and mock images.

The [Phase 2 final report](docs/FINAL_REPORT.md) records a local mixed-biller run at **28.93 payments per second**. The [requirements](docs/Requirements.md) set a target of **100 payments per second for one minute**; the reported test did not demonstrate that target.

## Repository guide

| Path | Contents |
| --- | --- |
| [src/main/java/com/paylink/](src/main/java/com/paylink/) | Application modules, adapters, and REST controllers |
| [src/main/resources/static/](src/main/resources/static/) | HTML, CSS, and JavaScript for the web portal |
| [src/main/resources/db/migration/](src/main/resources/db/migration/) | Flyway schema migrations and demo data |
| [src/test/](src/test/) | Unit, API, and integration tests |
| [mocks/](mocks/) | Biller simulation server |
| [scripts/](scripts/) | Database setup, integration tests, load testing, and local deployment |
| [docs/](docs/) | Requirements, architectural decisions, and the final report |

For changes, branch from `main`, run `mvn clean verify` for code changes, and open a pull request against `main`.
