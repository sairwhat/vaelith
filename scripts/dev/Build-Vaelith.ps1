[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$root = (Resolve-Path (Join-Path $PSScriptRoot "../..")).Path
& (Join-Path $root "gradlew.bat") -p $root clean build
if ($LASTEXITCODE -ne 0) {
    throw "Vaelith Gradle build failed with exit code $LASTEXITCODE."
}
