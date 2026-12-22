$ErrorActionPreference = 'Stop'
$pgBin = Join-Path $env:ProgramFiles 'PostgreSQL\18\bin'
$psql = Join-Path $pgBin 'psql.exe'
if (-not (Test-Path -LiteralPath $psql)) {
    $psql = (Get-Command psql.exe).Source
}

$jar = Join-Path $PSScriptRoot 'backend\target\logistics-backend-0.0.1-SNAPSHOT.jar'
if (-not (Test-Path -LiteralPath $jar)) {
    throw 'Build the backend first with mvn -f backend/pom.xml package'
}

$previousPassword = $env:PGPASSWORD
$previousUrl = $env:SPRING_DATASOURCE_URL
$previousUser = $env:SPRING_DATASOURCE_USERNAME
$previousSpringPassword = $env:SPRING_DATASOURCE_PASSWORD
Push-Location -LiteralPath $PSScriptRoot
try {
    $connection = @('-X', '-w', '-h', '127.0.0.1', '-p', '5432', '-U', 'postgres', '-v', 'ON_ERROR_STOP=1')
    do {
        $secret = Read-Host 'Parcelway - local PostgreSQL password for postgres' -AsSecureString
        $credential = [System.Management.Automation.PSCredential]::new('postgres', $secret)
        $env:PGPASSWORD = $credential.GetNetworkCredential().Password
        $exists = & $psql @connection -d postgres -Atc "SELECT 1 FROM pg_database WHERE datname = 'logistics'"
        $connected = $LASTEXITCODE -eq 0
        if (-not $connected -and (Read-Host 'Connection failed. Retry? [y/N]') -ne 'y') { return }
    } until ($connected)

    if ($exists -ne '1') {
        if ((Read-Host 'Database logistics is missing on localhost:5432. Create it? [y/N]') -ne 'y') { return }
        & $psql @connection -d postgres -c 'CREATE DATABASE logistics'
        if ($LASTEXITCODE) { throw 'Could not create logistics.' }
    }
    $connection += @('-d', 'logistics')
    $schemaVersion = & $psql @connection -Atc @'
SELECT CASE
    WHEN to_regclass('public.orders') IS NULL THEN 0
    WHEN to_regclass('public.partner_positions') IS NULL THEN 1
    WHEN to_regclass('public.customer_request_key') IS NULL THEN 2
    ELSE 3 END
'@
    if ($LASTEXITCODE) { throw 'Could not check the logistics schema.' }
    if ([int]$schemaVersion -lt 3) {
        $first = [int]$schemaVersion + 1
        $files = @()
        foreach ($version in $first..3) {
            $migration = Get-Item "backend/src/main/resources/db/migration/V${version}__*.sql"
            Write-Host $migration.Name
            $files += @('-f', $migration.FullName)
        }
        if ((Read-Host 'Apply these migrations to logistics in one transaction? [y/N]') -ne 'y') { return }
        & $psql @connection --single-transaction @files
        if ($LASTEXITCODE) { throw 'Schema update failed. PostgreSQL rolled back the migration.' }
    }

    $env:PGPASSWORD = $previousPassword
    $env:SPRING_DATASOURCE_URL = 'jdbc:postgresql://127.0.0.1:5432/logistics'
    $env:SPRING_DATASOURCE_USERNAME = 'postgres'
    $env:SPRING_DATASOURCE_PASSWORD = $credential.GetNetworkCredential().Password
    Write-Host 'Starting Parcelway on http://127.0.0.1:8080. Keep this terminal open. Press Ctrl+C to stop.'
    & java.exe -jar $jar
} finally {
    $env:PGPASSWORD = $previousPassword
    $env:SPRING_DATASOURCE_PASSWORD = $previousSpringPassword
    $env:SPRING_DATASOURCE_URL = $previousUrl
    $env:SPRING_DATASOURCE_USERNAME = $previousUser
    Pop-Location
}
