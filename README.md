# PayLink: Digital Wallet & Bill Payments

PayLink is a university software engineering project that models digital wallets and bill payments in Egypt. It includes a role-based web portal, a REST API, and a local Docker Compose stack for trying the payment flow end to end without contacting real billers.

| Backend | Data and messaging | Build and testing |
| --- | --- | --- |
| Java 21, Spring Boot 3.5.7, Spring Security, OpenAPI | SQL Server 2022, Flyway, RabbitMQ | Maven, JUnit, Checkstyle, JaCoCo, GitHub Actions |

## Run locally

**Prerequisite:** Docker Desktop or Docker Engine with Docker Compose v2 and Linux containers. You don't need Java or Maven installed to start the Compose stack.

```bash
git clone https://github.com/MohamedTech98/PayLink.git
cd PayLink
cp .env.example .env
```

In PowerShell, use `Copy-Item .env.example .env` instead of `cp`. Review [.env.example](.env.example), then set local-only values in `.env` for the SQL Server password, JWT secret, RabbitMQ credentials, ElectroCo signing secret, and TopUpNet callback token. Use a strong SQL Server password. Do not commit `.env`.

```bash
docker compose up --build -d
docker compose ps
```

Compose starts SQL Server, RabbitMQ, three mock billers, and the Spring Boot app that serves both the portal and API. The one-shot `database-init` service creates the database and is expected to exit successfully; Flyway applies the schema migrations when the app starts.

| Resource | Local URL |
| --- | --- |
| PayLink portal | [localhost:8080](http://localhost:8080) |
| Swagger UI | [localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html) |
| App health | [localhost:8080/actuator/health](http://localhost:8080/actuator/health) |
| RabbitMQ management | [localhost:15672](http://localhost:15672), with the credentials in `.env` |

If the portal isn't ready, check the initialization and application logs:

```bash
docker compose logs database-init app
```

Stop the stack with `docker compose down`. Add `-v` only if you intend to delete the persisted SQL Server data and start from a fresh database.

## Try a demo payment

1. Open the portal and select **Verified Customer** under **One-Click Demo Accounts**.
2. Choose a biller, enter the details requested by the form, and review the bill amount and fee.
3. Confirm the payment, then check the wallet balance and payment history in the portal.

The portal also has seeded views for a Basic Customer, Agent, Support Employee, and Administrator. Try the agent view for assisted payments, the support view for payment timelines and refunds, or the admin view for catalog, fee, and reconciliation controls. The seeded accounts and service configuration are for local demos only. Do not expose the demo stack to the public internet.

### Biller coverage

| Biller | Service | Local integration |
| --- | --- | --- |
| ElectroCo | Electricity | REST/JSON mock |
| AquaCo | Water | SOAP-style XML over HTTP mock |
| TopUpNet | Mobile top-up | REST/JSON mock with an asynchronous callback |
| NetCo | Internet | CSV batch scenario in the project scope; no active adapter |

### REST API starting points

| Method and route | Purpose |
| --- | --- |
| `POST /api/v1/auth/login` | Sign in and get a bearer token |
| `GET /api/catalog/billers` | List active billers |
| `GET /api/catalog/billers/{billerCode}/services` | List services for a biller |
| `POST /api/payments/inquiries` | Look up a bill and quote the fee |
| `POST /api/payments` | Submit a payment |

Use Swagger UI for request schemas and authorization requirements.

## How it works

PayLink is a modular monolith: one deployable app with separate modules for accounts and wallets, the biller catalog, payment processing, biller adapters, fees and commissions, fraud checks, notifications, and reconciliation.

- **Wallets and ledger:** Balances come from ledger entries. A payment holds funds before contacting the biller, then captures or releases the hold based on the result.
- **Retries and duplicate requests:** An idempotency key lets a client retry the same payment request without another charge. Reusing the key for a different request is rejected.
- **Uncertain outcomes:** A timeout can leave a payment in `UNKNOWN`. The system checks the biller's status rather than releasing funds before it knows the outcome.
- **Notifications and settlement:** RabbitMQ handles asynchronous work. The demo simulates email, SMS, and push delivery, and reconciliation compares payment records against biller settlement CSVs.

```mermaid
stateDiagram-v2
    [*] --> INITIATED
    INITIATED --> FUNDS_HELD
    INITIATED --> REJECTED
    FUNDS_HELD --> SENT_TO_BILLER
    SENT_TO_BILLER --> COMPLETED
    SENT_TO_BILLER --> FAILED
    SENT_TO_BILLER --> UNKNOWN
    UNKNOWN --> COMPLETED
    UNKNOWN --> FAILED
    FAILED --> REFUNDED: Release hold
    COMPLETED --> [*]
    REJECTED --> [*]
    REFUNDED --> [*]
```

Support-approved refunds for completed payments are tracked separately from the failed-payment flow shown above.

## Run tests

With Java 21 and Maven installed, run the standard build, lint, test, and coverage checks:

```bash
mvn clean verify
```

To run the opt-in SQL Server and Docker integration tests on Windows, configure `.env`, start Docker Desktop, and run this from the repository root:

```powershell
.\scripts\test-sqlserver-docker.ps1
```

The script starts SQL Server, RabbitMQ, and the biller mocks, then runs `mvn -Pdocker-it clean verify`. See the [integration testing guide](docs/SQLSERVER_DOCKER_INTEGRATION.md) for setup and cleanup. The [CI workflow](.github/workflows/ci.yml) runs verification on pushes and pull requests targeting `main`, enforces the configured domain coverage gate, and builds the application and mock images.

## Repository guide

| Path | Contents |
| --- | --- |
| [src/main/java/com/paylink/](src/main/java/com/paylink/) | Application modules and REST controllers |
| [src/main/resources/static/](src/main/resources/static/) | Role-based web portal |
| [src/main/resources/db/migration/](src/main/resources/db/migration/) | Flyway migrations and demo seed data |
| [src/test/](src/test/) | Automated tests |
| [mocks/](mocks/) | Local biller simulators |
| [scripts/](scripts/) | Database setup, integration testing, and local deployment scripts |

For more context, see the [project requirements](docs/Requirements.md), [Phase 2 final report](docs/FINAL_REPORT.md), [architecture overview](docs/adr/paylink_architecture_report.md), [module communication ADR](docs/adr/ADR-002-module-communication.md), and [development prompt log](docs/prompt-log.md).

To contribute, branch from `main`, run `mvn clean verify` for code changes, and open a pull request against `main`.
