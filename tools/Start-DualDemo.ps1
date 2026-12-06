param(
    [string]$BrokerHost = '127.0.0.1',
    [int]$BrokerPort = 1883,
    [string]$BrokerUser = '',
    [string]$BrokerPassword = '',
    [int]$Port = 8081,
    [string]$DatabaseName = 'smartcane_nhom12'
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$backend = Join-Path $root 'backend'
$compose = Join-Path $root 'infra/compose.yaml'

if (-not (Test-Path (Join-Path $root '.env'))) {
    throw 'Missing .env in project root. Copy .env.example to .env first.'
}

$docker = Get-Command docker -ErrorAction Stop
$services = if ($BrokerHost -eq '127.0.0.1' -or $BrokerHost -eq 'localhost') { @('postgres', 'mosquitto') } else { @('postgres') }
Write-Host "[1/3] Starting Docker services ($($services -join ', '))..."
& $docker.Source compose --env-file (Join-Path $root '.env') -f $compose up -d @services
if ($LASTEXITCODE -ne 0) { throw 'Docker Compose failed. Ensure Docker Desktop is running.' }

# Ensure isolated DB exists for Team 1.2 without touching midterm DB
$envLines = Get-Content (Join-Path $root '.env') | Where-Object { $_ -match '=' -and $_ -notmatch '^\s*#' }
$pgUser = 'smartcane'
foreach ($line in $envLines) {
    if ($line -match '^POSTGRES_USER=(.+)$') { $pgUser = $Matches[1].Trim() }
}
& $docker.Source exec infra-postgres-1 psql -U $pgUser -d postgres -tc "SELECT 1 FROM pg_database WHERE datname = '$DatabaseName'" | Select-String -Quiet '1'
if (-not $?) {
    Write-Host "Creating isolated database '$DatabaseName'..."
    & $docker.Source exec infra-postgres-1 psql -U $pgUser -d postgres -c "CREATE DATABASE $DatabaseName;"
}

$lanIp = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -notmatch '^127\.' -and $_.IPAddress -notmatch '^169\.254\.' -and $_.PrefixOrigin -ne 'WellKnown' } |
    Select-Object -First 1 -ExpandProperty IPAddress)
if (-not $lanIp) { $lanIp = '<IP-Laptop>' }

Write-Host ""
Write-Host "====================================================="
Write-Host "  SMART CANE CONNECT — NHOM 1.2 LAN DEMO (NO USB)"
Write-Host "====================================================="
Write-Host "  MQTT Broker : tcp://${BrokerHost}:${BrokerPort}"
Write-Host "  Device ID   : cane-01"
Write-Host "  App Server  : http://${lanIp}:${Port}"
Write-Host "====================================================="
Write-Host ""
Write-Host "[2/3] Launching Spring Boot backend on 0.0.0.0:${Port}..."

$env:SERVER_PORT = [string]$Port
$env:SERVER_ADDRESS = '0.0.0.0'
$env:DB_URL = "jdbc:postgresql://127.0.0.1:5433/$DatabaseName"
$env:MQTT_URL = "tcp://${BrokerHost}:${BrokerPort}"
$env:MQTT_CLIENT_ID = "smartcane-nhom12-$(Get-Random -Minimum 100 -Maximum 999)"
$env:MQTT_USERNAME = $BrokerUser
$env:MQTT_PASSWORD = $BrokerPassword
$env:SECURITY_ENABLED = 'false'
$env:MAVEN_OPTS = "-Duser.home=$root"

mvn -f (Join-Path $backend 'pom.xml') "-Dmaven.repo.local=$(Join-Path $root '.m2\repository')" spring-boot:run
