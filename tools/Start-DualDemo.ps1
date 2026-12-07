param(
    [string]$BrokerHost = '127.0.0.1',
    [int]$BrokerPort = 1883,
    [string]$BrokerUser = '',
    [string]$BrokerPassword = '',
    [int]$Port = 8081,
    [string]$DatabaseName = 'smartcane_nhom12'
)

$ErrorActionPreference = 'Continue'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$backend = Join-Path $root 'backend'
$compose = Join-Path $root 'infra/compose.yaml'

if (-not (Test-Path (Join-Path $root '.env'))) {
    throw 'Missing .env in project root. Copy .env.example to .env first.'
}

$docker = Get-Command docker -ErrorAction Stop
$useLocalBroker = ($BrokerHost -eq '127.0.0.1' -or $BrokerHost -eq 'localhost')
Write-Host "[1/3] Starting Docker services (postgres)..."
& $docker.Source compose --env-file (Join-Path $root '.env') -f $compose up -d postgres
if ($LASTEXITCODE -ne 0) { throw 'Docker Compose failed. Ensure Docker Desktop is running.' }

if ($useLocalBroker) {
    # Stop loopback-only mosquitto if running so port 1883 can bind on LAN 0.0.0.0 for ESP32
    & $docker.Source stop infra-mosquitto-1 2>$null | Out-Null
    Write-Host "[1b/3] Starting LAN Mosquitto broker on 0.0.0.0:1883..."
    & $docker.Source compose -f (Join-Path $root 'infra/compose.dual-lan.yaml') up -d
    if ($LASTEXITCODE -ne 0) { throw 'Failed to start LAN Mosquitto broker on port 1883.' }
}

# Ensure isolated DB exists for Team 1.2 without touching midterm DB
$envLines = Get-Content (Join-Path $root '.env') | Where-Object { $_ -match '=' -and $_ -notmatch '^\s*#' }
$pgUser = 'smartcane'
foreach ($line in $envLines) {
    if ($line -match '^POSTGRES_USER=(.+)$') { $pgUser = $Matches[1].Trim() }
}
$dbExists = (& $docker.Source exec infra-postgres-1 psql -U $pgUser -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname = '$DatabaseName'")
if (("$dbExists").Trim() -ne '1') {
    Write-Host "Creating isolated database '$DatabaseName'..."
    & $docker.Source exec infra-postgres-1 psql -U $pgUser -d postgres -c "CREATE DATABASE $DatabaseName;"
    if ($LASTEXITCODE -ne 0) { throw "Failed to create database $DatabaseName." }
}

$lanIp = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.InterfaceAlias -match '^Wi-Fi' -and $_.IPAddress -notmatch '^169\.254\.' } |
    Select-Object -First 1 -ExpandProperty IPAddress)
if (-not $lanIp) {
    $lanIp = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
        Where-Object { $_.IPAddress -notmatch '^127\.|^169\.254\.|^172\.|^26\.' -and $_.InterfaceAlias -notmatch 'VMware|vEthernet|WSL|Radmin|WARP' } |
        Select-Object -First 1 -ExpandProperty IPAddress)
}
if (-not $lanIp) { $lanIp = '<IP-Laptop>' }

Write-Host ""
Write-Host "====================================================="
Write-Host "  SMART CANE CONNECT - NHOM 1.2 LAN DEMO (NO USB)"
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

$pomPath = Join-Path $backend 'pom.xml'
$m2Repo = Join-Path $root '.m2\repository'
mvn -f $pomPath "-Dmaven.repo.local=$m2Repo" spring-boot:run
