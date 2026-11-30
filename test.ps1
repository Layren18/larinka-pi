$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$mainRoot = Join-Path $projectRoot 'src\main\java'
$testRoot = Join-Path $projectRoot 'src\test\java'
$classesPath = Join-Path $projectRoot 'build\test-classes'
$mainSources = Get-ChildItem -LiteralPath $mainRoot -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$testSources = Get-ChildItem -LiteralPath $testRoot -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName

if (-not $mainSources -or -not $testSources) {
    throw 'Main or test Java source files were not found.'
}

New-Item -ItemType Directory -Path $classesPath -Force | Out-Null
$allSources = $mainSources + $testSources
javac -encoding UTF-8 -d $classesPath $allSources
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

java -cp $classesPath ru.layren.reviews.TestRunner
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
