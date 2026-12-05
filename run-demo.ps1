$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot

$javaCommand = Get-Command java -ErrorAction SilentlyContinue
if (-not $javaCommand) {
    throw "Java 21 is required. Add a JDK 21 installation to PATH before running this script."
}
$javaVersionLine = (& java -version 2>&1 | Select-Object -First 1).ToString()
if ($javaVersionLine -notmatch 'version "(?<major>\d+)') {
    throw "Could not determine the Java version from: $javaVersionLine"
}
if ([int]$Matches.major -ne 21) {
    throw "Java 21 is required; found: $javaVersionLine"
}

$nodeCommand = Get-Command node -ErrorAction SilentlyContinue
$npmCommand = Get-Command npm -ErrorAction SilentlyContinue
if (-not $nodeCommand -or -not $npmCommand) {
    throw "Node.js 22.12.0 or newer and npm are required to build the dashboard."
}
$nodeVersionText = (& node --version) -replace '^v', ''
if ([version]$nodeVersionText -lt [version]"22.12.0") {
    throw "Node.js 22.12.0 or newer is required; found $(& node --version)."
}

Push-Location (Join-Path $PSScriptRoot "web")
try {
    if (-not (Test-Path "node_modules/vite/bin/vite.js")) {
        & npm ci
        if ($LASTEXITCODE -ne 0) { throw "npm ci failed with exit code $LASTEXITCODE." }
    }
    & npm run build
    if ($LASTEXITCODE -ne 0) { throw "Dashboard build failed with exit code $LASTEXITCODE." }
}
finally {
    Pop-Location
}

if (-not $env:AUDIT_DATABASE_URL) {
    $env:AUDIT_DATABASE_URL = "jdbc:h2:file:./data/audit-demo-v2;DB_CLOSE_ON_EXIT=FALSE"
}
if (-not $env:AUDIT_DEMO_SEED) {
    $env:AUDIT_DEMO_SEED = "true"
}

& .\mvnw.cmd spring-boot:run
exit $LASTEXITCODE
