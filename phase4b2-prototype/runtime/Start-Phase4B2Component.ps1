[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string] $RuntimeRoot,
    [Parameter(Mandatory)]
    [ValidateSet("proxy", "leaf", "folia", "leaf-next", "folia-next")]
    [string] $Component
)

$ErrorActionPreference = "Stop"
$RuntimeRoot = (Resolve-Path -LiteralPath $RuntimeRoot).Path
$metadata = Get-Content -LiteralPath (Join-Path $RuntimeRoot "runtime.json") -Raw | ConvertFrom-Json
if ($Component -ne "proxy" -and $Component -notin @($metadata.backend, $metadata.backendNext)) {
    throw "The requested backend does not match this isolated runtime."
}
if ($Component -ne "proxy") {
    $eulaPath = Join-Path $RuntimeRoot "$Component/eula.txt"
    if (-not (Test-Path -LiteralPath $eulaPath) -or (Get-Content -LiteralPath $eulaPath -Raw) -notmatch '(?m)^\s*eula\s*=\s*true\s*$') {
        throw "Review and accept the EULA yourself in $eulaPath before starting the server."
    }
}

$pipePath = Join-Path $RuntimeRoot "$Component.control-pipe"
$javaPidPath = Join-Path $RuntimeRoot "$Component.java.pid"
$supervisorPidPath = Join-Path $RuntimeRoot "$Component.supervisor.pid"
if (Test-Path -LiteralPath $javaPidPath) {
    $oldId = 0
    [void][int]::TryParse((Get-Content -LiteralPath $javaPidPath -Raw).Trim(), [ref]$oldId)
    if ($oldId -gt 0 -and (Get-Process -Id $oldId -ErrorAction SilentlyContinue)) {
        throw "A Java process recorded for this isolated component is still running; refusing to start another."
    }
    throw "A stale Java PID record exists. Inspect it and the runtime before removing it manually: $javaPidPath"
}
if (Test-Path -LiteralPath $supervisorPidPath) {
    throw "A supervisor PID record already exists; inspect this isolated runtime before restarting."
}

$scriptPath = Join-Path $PSScriptRoot "ServerSupervisor.ps1"
$powershell = (Get-Command powershell.exe -ErrorAction Stop).Source
$stdoutPath = Join-Path $RuntimeRoot "$Component.supervisor.out.log"
$stderrPath = Join-Path $RuntimeRoot "$Component.supervisor.err.log"
$argumentList = @(
    "-NoProfile",
    "-ExecutionPolicy", "Bypass",
    "-File", "`"$scriptPath`"",
    "-RuntimeRoot", "`"$RuntimeRoot`"",
    "-Component", $Component,
    "-PipeName", (Get-Content -LiteralPath $pipePath -Raw).Trim()
)
$supervisor = Start-Process -FilePath $powershell -ArgumentList $argumentList `
    -WorkingDirectory $RuntimeRoot -RedirectStandardOutput $stdoutPath `
    -RedirectStandardError $stderrPath -WindowStyle Hidden -PassThru
Set-Content -LiteralPath $supervisorPidPath -Value $supervisor.Id -Encoding ascii
Write-Host "Started isolated $Component supervisor (PID $($supervisor.Id)). Logs are under $RuntimeRoot."
