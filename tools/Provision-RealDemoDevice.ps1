param(
    [Parameter(Mandatory = $true)][string]$OwnerLogin,
    [string]$DatabaseName = 'smartcane_v5_agent_20261205',
    [string]$Container = 'infra-postgres-1',
    [string]$DatabaseUser = 'smartcane'
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if ($DatabaseName -notmatch '^smartcane_[A-Za-z0-9_]+$' -or $DatabaseName -eq 'smartcane') {
    throw 'Provisioning is restricted to an isolated smartcane_* database.'
}
if ($OwnerLogin -notmatch '^[A-Za-z0-9_-]{1,64}$') { throw 'Invalid owner login.' }
if ($DatabaseUser -notmatch '^[A-Za-z0-9_-]{1,64}$') { throw 'Invalid DB user.' }
if ($Container -notmatch '^[A-Za-z0-9_.-]{1,100}$') { throw 'Invalid container name.' }

function Invoke-DemoSql([string]$query) {
    $result = & docker exec $Container psql -X -v ON_ERROR_STOP=1 -U $DatabaseUser -d $DatabaseName -Atc $query
    if ($LASTEXITCODE -ne 0) { throw 'Demo database query failed; no fallback to the original database.' }
    return @($result)
}

$found = @(Invoke-DemoSql "SELECT id FROM user_account WHERE login = '$OwnerLogin' AND enabled IS TRUE")
if ($found.Count -ne 1 -or $found[0] -notmatch '^\d+$') { throw 'Enabled demo account not found.' }
$userId = [long]$found[0]
$existing = @(Invoke-DemoSql "SELECT type FROM device WHERE device_id = 'cane-connect-01'")
if ($existing.Count -gt 1 -or ($existing.Count -eq 1 -and $existing[0] -ne 'REAL')) {
    throw 'Device ID exists with an incompatible type.'
}
$grant = @(Invoke-DemoSql "SELECT role FROM user_device_access WHERE user_id = $userId AND device_id = 'cane-connect-01'")
if ($grant.Count -gt 1 -or ($grant.Count -eq 1 -and $grant[0] -ne 'OWNER')) {
    throw 'Existing grant has another role; refusing to overwrite it.'
}

$sql = @"
BEGIN;
INSERT INTO device (device_id, display_name, type, enabled, created_at)
VALUES ('cane-connect-01', 'Smart Cane REAL', 'REAL', true, now())
ON CONFLICT (device_id) DO NOTHING;
INSERT INTO user_device_access (user_id, device_id, role)
VALUES ($userId, 'cane-connect-01', 'OWNER')
ON CONFLICT (user_id, device_id) DO NOTHING;
COMMIT;
"@
Invoke-DemoSql $sql | Out-Null
$verified = @(Invoke-DemoSql "SELECT d.type || ':' || g.role FROM device d JOIN user_device_access g ON g.device_id=d.device_id WHERE d.device_id='cane-connect-01' AND g.user_id=$userId AND d.enabled IS TRUE")
if ($verified.Count -ne 1 -or $verified[0] -ne 'REAL:OWNER') { throw 'Provisioning verification failed.' }
Write-Host "REAL device and OWNER grant verified in isolated database $DatabaseName."
