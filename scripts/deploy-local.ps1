$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot

if (-not (Test-Path ".env")) {
    Copy-Item ".env.example" ".env"
    Write-Host "Created .env from .env.example for local/CI deployment." -ForegroundColor Yellow
}

# Preserve previous working app image for rollback
$currentId = docker images -q paylink-app:latest
if (-not [string]::IsNullOrWhiteSpace($currentId)) {
    docker tag paylink-app:latest paylink-app:previous
}

Write-Host "Building and starting PayLink full stack (SQL Server + RabbitMQ + Mocks + App + UI)..." -ForegroundColor Cyan
docker compose up -d --build
if ($LASTEXITCODE -ne 0) {
    throw "docker compose up failed with exit code $LASTEXITCODE"
}

$deadline = (Get-Date).AddSeconds(120)
while ((Get-Date) -lt $deadline) {
    try {
        $health = Invoke-RestMethod -Uri "http://localhost:8080/actuator/health" -TimeoutSec 3
        if ($health.status -eq "UP") {
            Write-Host "PayLink is UP! Frontend: http://localhost:8080 | OpenAPI: http://localhost:8080/swagger-ui/index.html" -ForegroundColor Green
            exit 0
        }
    } catch {
        Start-Sleep -Seconds 2
    }
}

Write-Host "Health check timed out. Inspect logs with: docker compose logs app" -ForegroundColor Red
exit 1
