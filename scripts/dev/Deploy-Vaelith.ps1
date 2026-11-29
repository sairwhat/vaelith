[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidateSet("leaf", "folia")]
    [string] $Server
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "Common.ps1")
$target = Get-DevServer -Name $Server
$artifact = Join-Path (Get-VaelithRoot) "build/libs/vaelith-0.1.0-SNAPSHOT.jar"
if (-not (Test-Path -LiteralPath $artifact)) {
    throw "Plugin artifact missing. Run scripts/dev/Build-Vaelith.ps1 first."
}
if (Test-Path -LiteralPath $target.PidPath) {
    $runningId = [int](Get-Content -LiteralPath $target.PidPath -Raw).Trim()
    if (Get-Process -Id $runningId -ErrorAction SilentlyContinue) {
        throw "Stop $($target.Name) before deploying Vaelith."
    }
}
if (-not (Test-Path -LiteralPath $target.Directory)) {
    throw "Server is not provisioned: $($target.Directory). Run scripts/dev/Provision-DevServers.ps1."
}
$eulaContent = if (Test-Path -LiteralPath $target.EulaPath) { Get-Content $target.EulaPath -Raw } else { "" }
if ($eulaContent -notmatch '(?m)^\s*eula\s*=\s*(?:false|true)\s*$') {
    throw "Missing or invalid EULA file; refusing to deploy."
}
$plugins = Join-Path $target.Directory "plugins"
$null = New-Item -ItemType Directory -Force -Path $plugins
Copy-Item -LiteralPath $artifact -Destination (Join-Path $plugins "Vaelith.jar") -Force
Write-Host "Deployed Vaelith to $($target.Name). Stop the server before deploying over a loaded plugin."
