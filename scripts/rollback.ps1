param(
    [Parameter(Mandatory = $false)]
    [string]$PreviousTag = "paylink-app:previous"
)

$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot

Write-Host "Rolling back PayLink application container to $PreviousTag..." -ForegroundColor Yellow

$previousExists = docker images -q $PreviousTag
if ([string]::IsNullOrWhiteSpace($previousExists)) {
    throw "No rollback image '$PreviousTag' found locally. Tag the working image before deploying."
}

docker tag $PreviousTag paylink-app:latest
docker compose up -d --no-build app

$deadline = (Get-Date).AddSeconds(90)
while ((Get-Date) -lt $deadline) {
    try {
        $health = Invoke-RestMethod -Uri "http://localhost:8080/actuator/health" -TimeoutSec 3
        if ($health.status -eq "UP") {
            Write-Host "Rollback verified: http://localhost:8080/actuator/health is UP" -ForegroundColor Green
            exit 0
        }
    } catch {
        Start-Sleep -Seconds 2
    }
}

throw "Rollback health check timed out."
