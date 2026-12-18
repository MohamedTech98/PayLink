
$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot

if (-not (Test-Path ".env")) {
    Copy-Item ".env.example" ".env"
    throw "Created .env from .env.example. Set DB_SA_PASSWORD, ELECTROCO_SIGNING_SECRET and TOPUPNET_CALLBACK_TOKEN, then run this script again."
}

# Load .env variables into the current PowerShell process.
Get-Content ".env" | ForEach-Object {
    $line = $_.Trim()

    if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
        $separator = $line.IndexOf("=")
        $name = $line.Substring(0, $separator).Trim()
        $value = $line.Substring($separator + 1).Trim().Trim('"').Trim("'")

        if ($name) {
            [Environment]::SetEnvironmentVariable($name, $value, "Process")
        }
    }
}

# Validate required secrets.
foreach ($requiredName in @(
    "DB_SA_PASSWORD",
    "ELECTROCO_SIGNING_SECRET",
    "TOPUPNET_CALLBACK_TOKEN"
)) {
    $requiredValue = [Environment]::GetEnvironmentVariable($requiredName, "Process")

    if (
        [string]::IsNullOrWhiteSpace($requiredValue) -or
        $requiredValue.StartsWith("replace-with-") -or
        $requiredValue.StartsWith("ChangeThis_")
    ) {
        throw "$requiredName is missing or still contains the example placeholder in .env."
    }
}

# Use deterministic successful mock responses for integration tests.
$testOverrides = @{
    ELECTROCO_FAULT_MODE = "normal"
    AQUACO_FAULT_MODE = "normal"
    TOPUPNET_FAULT_MODE = "normal"
    TOPUP_FINAL_STATUS = "success"
    TOPUP_STATUS = "pending"
    TOPUP_CALLBACK_DELAY_SECONDS = "600"
}

foreach ($setting in $testOverrides.GetEnumerator()) {
    [Environment]::SetEnvironmentVariable($setting.Key, $setting.Value, "Process")
}

$composeFiles = @("-f", "compose.yaml", "-f", "compose.integration.yaml")

function Wait-ForTcpPort {
    param(
        [Parameter(Mandatory = $true)][string]$HostName,
        [Parameter(Mandatory = $true)][int]$Port,
        [int]$TimeoutSeconds = 90
    )

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)

    while ((Get-Date) -lt $deadline) {
        $client = New-Object System.Net.Sockets.TcpClient

        try {
            $attempt = $client.BeginConnect($HostName, $Port, $null, $null)

            if ($attempt.AsyncWaitHandle.WaitOne(1000, $false)) {
                $client.EndConnect($attempt)
                return
            }
        }
        catch {
            # Retry until the timeout.
        }
        finally {
            $client.Close()
        }

        Start-Sleep -Seconds 1
    }

    throw "Timed out waiting for ${HostName}:$Port. Check Docker Desktop and container logs."
}

# Start SQL Server, RabbitMQ and mock billers.
Write-Host "Starting SQL Server, database initialization, RabbitMQ and the three biller mocks..." -ForegroundColor Cyan

docker compose @composeFiles up -d database database-init rabbitmq electroco-mock aquaco-mock topupnet-mock

if ($LASTEXITCODE -ne 0) {
    throw "Docker Compose failed to start the integration dependencies."
}

# Get database initializer container ID.
$databaseInitId = (docker compose @composeFiles ps --all -q database-init).Trim()

if ([string]::IsNullOrWhiteSpace($databaseInitId)) {
    throw "The database-init container was not created. Run docker compose logs database-init."
}

# Wait for database initialization.
Write-Host "Waiting for the paylink database initialization container..." -ForegroundColor Cyan

$initDeadline = (Get-Date).AddMinutes(2)
$initFinished = $false

while ((Get-Date) -lt $initDeadline) {
    $containerState = (docker inspect --format '{{.State.Status}}' $databaseInitId).Trim()

    if ($LASTEXITCODE -ne 0) {
        throw "Could not inspect the database-init container."
    }

    if ($containerState -eq "exited") {
        $exitCode = [int](docker inspect --format '{{.State.ExitCode}}' $databaseInitId)

        if ($LASTEXITCODE -ne 0) {
            throw "Could not read the database-init exit code."
        }

        if ($exitCode -ne 0) {
            docker compose @composeFiles logs database-init
            throw "The database-init container exited with code $exitCode."
        }

        Write-Host "Database initialization output:" -ForegroundColor Cyan

        docker compose @composeFiles logs --no-color database-init

        if ($LASTEXITCODE -ne 0) {
            throw "Could not read database initialization logs."
        }

        $initFinished = $true
        break
    }

    if ($containerState -eq "dead") {
        docker compose @composeFiles logs database-init
        throw "The database-init container entered the dead state."
    }

    Start-Sleep -Seconds 2
}

if (-not $initFinished) {
    docker compose @composeFiles logs --no-color database-init
    throw "Timed out waiting for the paylink database to be created."
}

# Verify database access.
# sqlcmd exit code is the only success condition; do not parse formatted output.
Write-Host "Verifying that SQL Server can open the paylink database..." -ForegroundColor Cyan

docker exec paylink-database /opt/mssql-tools18/bin/sqlcmd `
    -C -b -S localhost -d paylink -U sa `
    -P $env:DB_SA_PASSWORD `
    -Q "SELECT DB_NAME();"

$checkExitCode = $LASTEXITCODE

if ($checkExitCode -ne 0) {
    throw "SQL Server database verification failed. Check the database login and initializer logs."
}

Write-Host "PayLink database connection verified successfully." -ForegroundColor Green

# Wait for SQL Server and mock biller ports.
Write-Host "Waiting for SQL Server and mock biller ports..." -ForegroundColor Cyan

Wait-ForTcpPort -HostName "localhost" -Port 1433
Wait-ForTcpPort -HostName "localhost" -Port 5672
Wait-ForTcpPort -HostName "localhost" -Port 8081
Wait-ForTcpPort -HostName "localhost" -Port 8082
Wait-ForTcpPort -HostName "localhost" -Port 8083

docker compose @composeFiles ps

# Run Maven verification and integration tests.
Write-Host "Running unit tests and real SQL Server payment integration tests..." -ForegroundColor Cyan

mvn -Pdocker-it clean verify

if ($LASTEXITCODE -ne 0) {
    throw "Maven verification failed. Review target/surefire-reports and target/failsafe-reports."
}

Write-Host "Integration tests passed. SQL Server and mock billers are still running." -ForegroundColor Green

Write-Host "To start the application container:"
Write-Host "docker compose -f compose.yaml -f compose.integration.yaml up -d app"

Write-Host "To inspect database initialization:"
Write-Host "docker compose -f compose.yaml -f compose.integration.yaml logs database-init"
