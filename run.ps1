$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
& (Join-Path $projectRoot 'build.ps1')
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
Push-Location $projectRoot
try {
    java -cp (Join-Path $projectRoot 'build\classes') ru.layren.reviews.infrastructure.Main
} finally {
    Pop-Location
}
