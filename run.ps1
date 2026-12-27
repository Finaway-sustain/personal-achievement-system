param(
    [string]$Database,
    [string]$Screenshot
)

$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot
$workspace = (Resolve-Path (Join-Path $projectRoot '..')).Path

# JDK 25 LTS is the project baseline. Prefer the workspace-local copy used for
# validation; a normally installed JDK 25 via JAVA_HOME also works.
$localJdk = Join-Path $workspace '.tools\jdk-25'
if (Test-Path -LiteralPath (Join-Path $localJdk 'bin\java.exe')) {
    $env:JAVA_HOME = $localJdk
    $env:PATH = "$(Join-Path $localJdk 'bin');$env:PATH"
    Write-Host "Using project-local JDK 25 at $localJdk"
}

$mvnCommand = Get-Command mvn.cmd -ErrorAction SilentlyContinue
if ($mvnCommand) {
    $mvn = $mvnCommand.Source
} else {
    $fallback = Join-Path $workspace '.tools\apache-maven-3.9.16\bin\mvn.cmd'
    if (-not (Test-Path -LiteralPath $fallback)) {
        throw 'Maven was not found on PATH and the local Maven download is missing.'
    }
    $mvn = $fallback
}

if ($Database) {
    $env:ACHIEVEMENT_DB = $Database
}
if ($Screenshot) {
    $env:ACHIEVEMENT_SCREENSHOT = $Screenshot
}

Push-Location $projectRoot
try {
    & $mvn -q javafx:run
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }
} finally {
    Pop-Location
}
