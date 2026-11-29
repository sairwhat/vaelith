[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidateSet("leaf", "folia")]
    [string] $Server,
    [ValidateRange(5, 300)]
    [int] $TimeoutSeconds = 90
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "Common.ps1")
$target = Get-DevServer -Name $Server
if (-not (Test-Path -LiteralPath $target.PidPath)) {
    throw "No tracked $($target.Name) process found."
}
$processId = [int](Get-Content -LiteralPath $target.PidPath -Raw).Trim()
$process = Get-Process -Id $processId -ErrorAction SilentlyContinue
if ($null -eq $process) {
    Remove-Item -LiteralPath $target.PidPath
    throw "$($target.Name) process $processId is already stopped."
}

$response = Invoke-DevRcon -Server $target -Command "stop"
Write-Host "Stop command response: $response"
try {
    Wait-Process -Id $processId -Timeout $TimeoutSeconds -ErrorAction Stop
} catch {
    throw "$($target.Name) did not stop gracefully within $TimeoutSeconds seconds; process was not force-killed."
}
Remove-Item -LiteralPath $target.PidPath -ErrorAction SilentlyContinue
Write-Host "$($target.Name) shut down gracefully."
