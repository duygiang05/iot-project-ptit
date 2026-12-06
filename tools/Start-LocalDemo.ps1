param(
    [string]$DatabaseName = 'smartcane_v5_agent_20261205',
    [int]$Port = 8082,
    [ValidateSet('SIM', 'REAL')][string]$Mode = 'SIM',
    [string]$BrokerHost = '127.0.0.1',
    [int]$BrokerPort = 1883,
    [string]$BrokerUser = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$backend = Join-Path $root 'backend'
$credentialsPath = Join-Path $root 'tests/.state/auth-test.json'
$jar = Join-Path $backend 'target/smartcane-backend-0.1.0-SNAPSHOT.jar'
$api = "http://127.0.0.1:$Port"

if ($DatabaseName -notmatch '^smartcane_[A-Za-z0-9_]+$' -or $DatabaseName -eq 'smartcane') {
    throw 'Only an isolated smartcane_* demo database is allowed.'
}
if ($Mode -eq 'REAL' -and ($BrokerHost -eq '127.0.0.1' -or !$BrokerUser)) {
    throw 'REAL mode needs the private authenticated LAN broker host and username.'
}
if (-not (Test-Path -LiteralPath $credentialsPath)) {
    throw 'Missing ignored tests/.state/auth-test.json demo credentials.'
}
if (-not (Test-Path -LiteralPath (Join-Path $root '.env'))) {
    throw 'Missing private .env for the local PostgreSQL password.'
}
$credentials = Get-Content -LiteralPath $credentialsPath -Raw | ConvertFrom-Json
if (-not $credentials.login -or -not $credentials.password) {
    throw 'Demo credentials must contain login and password.'
}

function Test-BackendHealth {
    try {
        $health = Invoke-RestMethod -Uri "$api/api/health" -TimeoutSec 2
        return $health.status -eq 'UP'
    } catch { return $false }
}

$compose = Join-Path $root 'infra/compose.yaml'
$docker = Get-Command docker -ErrorAction Stop
$running = @(& $docker.Source ps --format '{{.Names}}')
if ($LASTEXITCODE -ne 0) { throw 'Docker Engine is unavailable. Open Docker Desktop first.' }
if ('infra-postgres-1' -notin $running -or ($Mode -eq 'SIM' -and 'infra-mosquitto-1' -notin $running)) {
    $services = if ($Mode -eq 'SIM') { @('postgres', 'mosquitto') } else { @('postgres') }
    & $docker.Source compose --env-file (Join-Path $root '.env') -f $compose up -d @services
    if ($LASTEXITCODE -ne 0) { throw 'Could not start local PostgreSQL and Mosquitto.' }
}
if ($Mode -eq 'REAL' -and 'smartcane-demo-lan-broker-1' -notin $running) {
    throw 'Authenticated demo LAN broker is not running. Start infra/compose.demo-lan.yaml first.'
}

$startedBackend = $false
if ($Mode -eq 'REAL' -and (Test-BackendHealth)) {
    throw 'An API is already running on this port; verify and stop only that project process before REAL mode, then rerun.'
}
if ($Mode -eq 'REAL' -and -not $env:MQTT_PASSWORD) {
    $privatePassword = Read-Host 'REAL broker backend password' -AsSecureString
    $secretPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($privatePassword)
    try { $env:MQTT_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($secretPointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($secretPointer) }
}
if ($Mode -eq 'REAL' -and -not $env:MQTT_PASSWORD) { throw 'Broker password is required.' }
if (-not (Test-BackendHealth)) {
    if (-not (Test-Path -LiteralPath $jar)) {
        throw 'Backend JAR is missing. Build it from backend/ before starting the demo.'
    }
    $java = (Get-Command java -ErrorAction Stop).Source
    $env:SPRING_PROFILES_ACTIVE = 'prod'
    $env:DB_URL = "jdbc:postgresql://127.0.0.1:5433/$DatabaseName"
    $env:SERVER_PORT = [string]$Port
    $env:SERVER_ADDRESS = '127.0.0.1'
    $env:MQTT_CLIENT_ID = "smartcane-local-demo-$Mode"
    $env:MQTT_URL = "tcp://${BrokerHost}:$BrokerPort"
    $env:MQTT_USERNAME = if ($Mode -eq 'REAL') { $BrokerUser } else { '' }
    if ($Mode -eq 'SIM') { $env:MQTT_PASSWORD = '' }
    $env:SECURITY_ENABLED = 'true'
    $env:NOTIFICATION_PROVIDER = 'fake'
    $env:TELEGRAM_ENABLED = 'false'
    $env:TEST_ACK_ENABLED = 'false'
    $env:DEBUG = 'false'
    $env:LOGGING_LEVEL_ROOT = 'INFO'
    # Windows may report Asia/Saigon; PostgreSQL accepts UTC here.
    $process = Start-Process -FilePath $java -ArgumentList @('-Duser.timezone=UTC', '-jar', $jar) `
        -WorkingDirectory $backend -WindowStyle Hidden -PassThru
    $startedBackend = $true
    $ready = $false
    for ($attempt = 0; $attempt -lt 45; $attempt++) {
        if (Test-BackendHealth) { $ready = $true; break }
        if ($process.HasExited) { break }
        Start-Sleep -Seconds 1
    }
    if (-not $ready) { throw 'Backend did not become healthy. Check Java startup and the isolated database.' }
}

# A weak local-demo password must never be served on a LAN interface.
$publicListener = @(netstat -ano -p tcp | Where-Object {
    $_ -match "^\s*TCP\s+(?:0\.0\.0\.0|\[::\]):$Port\s+\S+\s+LISTENING"
})
if ($publicListener.Count -gt 0) {
    throw "Port $Port is listening on all interfaces. Stop that backend and rerun this local-only launcher."
}

# A successful login and device grant identify the intended demo backend. Logout
# the temporary verification session so this preflight leaves no live token.
$body = @{ login = $credentials.login; password = $credentials.password } | ConvertTo-Json -Compress
try {
    $tokens = Invoke-RestMethod -Uri "$api/api/auth/login" -Method Post -Body $body `
        -ContentType 'application/json' -TimeoutSec 5
    $headers = @{ Authorization = "Bearer $($tokens.accessToken)" }
    try {
        $devices = @(Invoke-RestMethod -Uri "$api/api/devices" -Headers $headers -TimeoutSec 5)
        $expectedDeviceId = if ($Mode -eq 'REAL') { 'cane-connect-01' } else { 'cane-connect-sim-01' }
        if (@($devices | Where-Object { $_.deviceId -eq $expectedDeviceId }).Count -ne 1) {
            throw "The demo account does not have the $Mode device grant."
        }
    } finally {
        Invoke-RestMethod -Uri "$api/api/auth/logout" -Method Post -Body '{}' `
            -ContentType 'application/json' -Headers $headers -TimeoutSec 5 | Out-Null
    }
} catch {
    throw "Demo backend/account check failed: $($_.Exception.Message)"
}

$adbCandidates = @()
if ($env:LOCALAPPDATA) { $adbCandidates += Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe' }
if ($env:ANDROID_HOME) { $adbCandidates += Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe' }
$adb = $adbCandidates | Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -First 1
if (-not $adb) {
    $adbCommand = Get-Command adb -ErrorAction SilentlyContinue
    if ($adbCommand) { $adb = $adbCommand.Source }
}
if (-not $adb) { throw 'ADB not found. Install Android SDK platform-tools.' }
$phoneRows = @(& $adb devices | Where-Object { $_ -match '^\S+\s+device$' })
if ($phoneRows.Count -ne 1) { throw 'Connect and authorize exactly one Android phone with USB debugging.' }
$serial = ($phoneRows[0] -split '\s+')[0]
& $adb -s $serial reverse "tcp:$Port" "tcp:$Port"
if ($LASTEXITCODE -ne 0) { throw 'ADB reverse failed.' }

$package = 'vn.edu.ptit.smartcane.connect'
$installed = & $adb -s $serial shell pm path $package
if (-not $installed) {
    $apk = Join-Path $root 'mobile/android/app/build/outputs/apk/debug/app-debug.apk'
    if (-not (Test-Path -LiteralPath $apk)) { throw 'Debug APK is missing.' }
    & $adb -s $serial install $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK installation failed.' }
}
& $adb -s $serial shell am start -n "$package/.MainActivity" | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not open the Android app.' }

Write-Host "LOCAL DEMO READY: $api, phone $serial, account $($credentials.login)"
Write-Host 'Keep Docker Desktop, the backend process and USB connected.'
if ($Mode -eq 'SIM') { Write-Host 'For synthetic location: python -m simulator.virtual_cane --scenario gps_fix --duration 120' }
if ($startedBackend) { Write-Host "Backend started as process $($process.Id)." }
