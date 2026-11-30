$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$sourceRoot = Join-Path $projectRoot 'src\main\java'
$classesPath = Join-Path $projectRoot 'build\classes'
$sourceFiles = Get-ChildItem -LiteralPath $sourceRoot -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName

if (-not $sourceFiles) {
    throw 'Java source files were not found.'
}

New-Item -ItemType Directory -Path $classesPath -Force | Out-Null
javac -encoding UTF-8 -d $classesPath $sourceFiles
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

Write-Output 'Build completed.'
