# PayLink SQL Server + Docker payment integration tests

This is an opt-in integration suite for the Member 1/2/3 modules. It uses the real SQL Server
container and the three biller HTTP mock containers defined by Compose. The ordinary Maven build
remains independent of Docker.

## What the integration suite checks

`PayLinkSqlServerPaymentIT` currently contains 13 executable integration scenarios:

1. Public biller catalog route is available while payment inquiry fails closed with HTTP 401
   until Member 1 provides real login/JWT authentication.
2. Database-backed catalog status changes persist; an active biller remains visible when all its
   services are disabled, while disabled billers are hidden.
3. A database promotion waives the fee only during its configured active date range.
4. A fee-policy update in SQL Server is picked up by the next calculation without restarting.
5. Two concurrent requests with the same customer/idempotency key create one payment, one biller
   PAY exchange, and one wallet debit.
6. Database-configured callback wait and idempotency-retention periods apply to new payments.
7. ElectroCo electricity inquiry/payment persists the payment, four state transitions, biller
   exchanges, hold/capture ledger rows, support timeline and current idempotent replay response.
8. AquaCo SOAP/XML water payment persists its inquiry, payment, captured hold and final balance.
9. Reusing an idempotency key with a different inquiry returns `IDEMPOTENCY_CONFLICT` without a
   second payment or biller payment request.
10. TopUpNet `ACCEPTED` payment rejects an invalid callback token, completes through the actual
    callback HTTP endpoint, ignores a duplicate callback and refreshes the idempotent replay result.
11. Restart recovery expires an accepted payment whose persisted callback deadline has passed and
    creates its three persisted status re-query tasks.
12. A failed TopUpNet callback transitions the payment through failure/refund, releases the hold,
    restores the wallet balance and refreshes the idempotent replay result.
13. Agent-assisted payment persists a commission, credits the agent wallet through one ledger
    movement, and prevents a second credit on replay or duplicate credit request.

The tests use the real SQL Server, Flyway migrations, Spring/JDBC/JPA repositories, and the three
biller mock containers over HTTP. They also exercise the embedded Spring callback and public catalog
HTTP endpoints. All test rows use random customer/payment identifiers; the test code restores any
fee/promotion/configuration values it temporarily changes.

The integration tests invoke the real Spring service beans and real JDBC/JPA repositories. Biller
requests use the local Docker mock servers over HTTP. The callback scenarios call the actual callback
HTTP controller with a valid or invalid shared token.

These tests deliberately verify that payment inquiry fails closed without authentication; they do not yet verify successful JWT/customer login because the project still needs Member 1's authentication and authorization implementation. The customer and agent test fixtures are created
through the account/user persistence services directly.

## Prerequisites on Windows

- JDK 21.
- Maven 3.9 or newer available as `mvn` in PowerShell.
- Docker Desktop running Linux containers.
- Docker Compose v2 (`docker compose version`).
- Ports 1433, 8081, 8082, and 8083 available on localhost.

## First-time setup

From the project root:

```powershell
Copy-Item .env.example .env
notepad .env
```

Set strong local-only values for:

```dotenv
DB_SA_PASSWORD=Your_Strong_Local_SQL_Server_Password_123!
ELECTROCO_SIGNING_SECRET=your-local-electroco-signing-secret
TOPUPNET_CALLBACK_TOKEN=your-local-topupnet-callback-token
```

Do not commit `.env`. The repository ignores it. These values are for local testing only.

## Run the full test suite plus SQL Server/Docker integration tests

From PowerShell at the project root:

```powershell
.\scripts\test-sqlserver-docker.ps1
```

The script:

1. Loads `.env` into the current PowerShell process so Maven can read the same secrets as Compose.
2. Forces the mock billers into deterministic normal modes for this test run (without changing `.env`).
3. Starts SQL Server and the three biller mocks.
4. Runs `scripts/sqlserver-init.sh` inside the one-shot `database-init` container. The script
   connects to `master`, creates `paylink` if needed, connects directly to `paylink`, and exits
   non-zero if either SQL operation fails. The script is mounted as a file rather than embedded
   in a folded YAML command scalar, so Bash receives the complete script as one file.
5. Verifies `paylink` by invoking `sqlcmd` directly with `docker exec` (without an intermediate Bash command, avoiding nested quote parsing), then waits for all four host ports to accept connections.
6. Runs `mvn -Pdocker-it clean verify`.

The `docker-it` Maven profile adds Failsafe and runs `*IT.java` tests during `integration-test` and
`verify`. A normal `mvn clean verify` continues to run only the standard Surefire unit tests.

Integration test reports are written to:

- `target/surefire-reports` – unit tests.
- `target/failsafe-reports` – SQL Server/Docker integration tests.

## Run the SQL Server/Docker integration test class

Start the dependencies first (the PowerShell helper above is preferred because it also waits for
SQL Server database initialization):

```powershell
docker compose -f compose.yaml -f compose.integration.yaml up -d database database-init electroco-mock aquaco-mock topupnet-mock
```

Then run:

```powershell
mvn -Pdocker-it -Dit.test=PayLinkSqlServerPaymentIT verify
```

This runs the normal Surefire unit tests plus the selected Failsafe integration-test class. The test process runs on the host and connects to SQL Server at `localhost:1433` and the biller
mocks at `localhost:8081`, `localhost:8082`, and `localhost:8083`.

## Start the application container after the integration tests

The integration tests use an embedded Spring Boot server on a random host port. To start the
separate application container for manual health/API checks:

```powershell
docker compose -f compose.yaml -f compose.integration.yaml up -d app
```

Check the health endpoint:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

OpenAPI UI, when the app is running:

```text
http://localhost:8080/swagger-ui/index.html
```

The payment controller relies on an authenticated servlet `Principal` with a UUID name and a
recognized `CUSTOMER`, `AGENT`, `SUPPORT`, or `ADMIN` role. Until Member 1 completes login/JWT and
role mapping, normal payment API requests should fail closed with HTTP 401. Do not work around this
by accepting customer IDs or roles from arbitrary request headers/body.

The TopUpNet callback endpoint is independently authenticated with `X-PayLink-Callback-Token` and
is covered by the integration test.

## Useful SQL Server checks

Connect to database `paylink` and run:

```sql
SELECT version, description, installed_on, success
FROM flyway_schema_history
ORDER BY installed_rank;

SELECT status, COUNT(*) AS payment_count
FROM paylink.payments
GROUP BY status;

SELECT COUNT(*) AS idempotency_rows FROM paylink.idempotency_keys;
SELECT COUNT(*) AS state_history_rows FROM paylink.payment_state_history;
SELECT COUNT(*) AS biller_exchange_rows FROM paylink.biller_exchanges;
SELECT COUNT(*) AS callback_log_rows FROM paylink.callback_logs;
SELECT COUNT(*) AS requery_task_rows FROM paylink.requery_tasks;
SELECT COUNT(*) AS commission_rows FROM paylink.commissions;
```

For one payment, substitute its payment UUID:

```sql
SELECT sequence_no, from_status, to_status, reason, occurred_at
FROM paylink.payment_state_history
WHERE payment_id = 'PUT-PAYMENT-UUID-HERE'
ORDER BY sequence_no;

SELECT operation, outcome, provider_error_code, occurred_at
FROM paylink.biller_exchanges
WHERE payment_id = 'PUT-PAYMENT-UUID-HERE'
ORDER BY occurred_at;

SELECT status, amount, credited_at
FROM paylink.commissions
WHERE payment_id = 'PUT-PAYMENT-UUID-HERE';
```

## Stop containers

Stop containers and keep the SQL Server data volume:

```powershell
docker compose -f compose.yaml -f compose.integration.yaml down
```

To delete the local SQL Server database volume and all test data as well, use this destructive
command only when you intentionally want a completely fresh database:

```powershell
docker compose -f compose.yaml -f compose.integration.yaml down -v
```

## Migration note for existing databases

V5 backfills legacy V2 payment records into the new Member 2 persistence model. Because V2 did not
retain the original request hash or full state-transition timeline, the migration uses a sentinel
hash for still-live legacy idempotency keys and creates a documented state-history snapshot using
available created/updated timestamps. It fails rather than silently migrating a legacy payment with
an unsupported state, missing service mapping, or an idempotency key longer than the current 64
character contract. Back up any non-disposable database before applying new migrations.

## Work still outside this integration suite

- Member 1: implement and test authentication/JWT and role assignment; test production account/wallet
  concurrency and database failure behavior.
- Member 2: add durable event/outbox publishing only after Member 4 supplies the event contract;
  add expiry cleanup for retained idempotency records if the agreed retention policy requires physical
  deletion; continue converting the remaining pending test templates into assertion-based tests. The
  SQL Server suite covers payment persistence, idempotency, wallet operations, callback recovery and
  support history.
- Member 3: add authenticated SQL integration tests for catalog/fee admin mutations and commission
  policy changes once Member 1 supplies JWT/ADMIN role mapping; implement NetCo only if the team decides
  to include its batch adapter.
- Member 4: RabbitMQ event consumers, notifications, settlement/reconciliation workflows, and
  after-commit event delivery.

A successful `mvn -Pdocker-it clean verify` is evidence for the scenarios above; it is not proof that
all Phase 2 requirements are complete.

## Troubleshooting: SQL Server reports that database `paylink` cannot be opened

The integration Compose overlay creates `paylink` before Maven starts. The initializer
uses `sqlcmd -b` so SQL errors produce a non-zero container exit status, and it
verifies a second connection with `-d paylink`. The PowerShell runner prints the
initializer logs and performs an additional `SELECT DB_NAME()` check before Maven runs.

If the preflight check fails, inspect the initializer directly:

```powershell
docker compose -f compose.yaml -f compose.integration.yaml logs --no-color database-init
docker compose -f compose.yaml -f compose.integration.yaml ps -a
```

Check the database list from the SQL Server container without putting the password in
the command line:

```powershell
docker exec paylink-database /bin/bash -lc '/opt/mssql-tools18/bin/sqlcmd -C -b -S localhost -d master -U sa -P "$MSSQL_SA_PASSWORD" -Q "SELECT name, state_desc FROM sys.databases;"'
```

If the SQL Server volume was initialized with a different `DB_SA_PASSWORD`, changing
`.env` does not reset the existing `sa` password. Keep the original password, or (only
for disposable local test data) remove the Compose volume with `docker compose down -v`
and rerun the integration script. **That command permanently deletes the local SQL
Server volume and all data in it.**

