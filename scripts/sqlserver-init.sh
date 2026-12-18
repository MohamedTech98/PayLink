#!/usr/bin/env bash
set -Eeuo pipefail

SQLCMD="/opt/mssql-tools18/bin/sqlcmd"

if [[ -z "${MSSQL_SA_PASSWORD:-}" ]]; then
  echo "MSSQL_SA_PASSWORD is not set for the database initializer." >&2
  exit 2
fi

for attempt in $(seq 1 30); do
  if "${SQLCMD}" -C -b -S database -d master -U sa -P "${MSSQL_SA_PASSWORD}" \
      -Q "IF DB_ID(N'paylink') IS NULL CREATE DATABASE [paylink]; IF DB_ID(N'paylink') IS NULL THROW 51000, 'PayLink database was not created.', 1; IF (SELECT is_read_committed_snapshot_on FROM sys.databases WHERE name = N'paylink') = 0 ALTER DATABASE [paylink] SET READ_COMMITTED_SNAPSHOT ON WITH ROLLBACK IMMEDIATE;"; then
    "${SQLCMD}" -C -b -S database -d paylink -U sa -P "${MSSQL_SA_PASSWORD}" \
      -Q "SELECT DB_NAME() AS database_name;"
    echo "PayLink database exists and is accessible."
    exit 0
  fi

  echo "SQL Server is reachable but database initialization is not ready (attempt ${attempt}/30)." >&2
  sleep 2
done

echo "SQL Server did not create an accessible paylink database after 30 attempts." >&2
exit 1
