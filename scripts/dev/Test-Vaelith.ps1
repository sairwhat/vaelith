[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidateSet("leaf", "folia")]
    [string] $Server,
    [ValidateRange(5, 300)]
    [int] $StartupTimeoutSeconds = 180
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "Common.ps1")
$target = Get-DevServer -Name $Server
$processId = if (Test-Path -LiteralPath $target.PidPath) {
    [int](Get-Content -LiteralPath $target.PidPath -Raw).Trim()
} else {
    throw "$($target.Name) is not started with Start-DevServer.ps1."
}
if (-not (Get-Process -Id $processId -ErrorAction SilentlyContinue)) {
    throw "$($target.Name) process $processId is not running."
}

$properties = Assert-DevServerConfiguration -Server $target
$deadline = (Get-Date).AddSeconds($StartupTimeoutSeconds)
do {
    try {
        $response = Invoke-DevRcon -Server $target -Command "vaelith"
        break
    } catch [System.Net.Sockets.SocketException] {
        if ((Get-Date) -ge $deadline) {
            throw "$($target.Name) did not become ready within $StartupTimeoutSeconds seconds."
        }
        Start-Sleep -Seconds 1
    }
} while ((Get-Date) -lt $deadline)

$connection = Test-NetConnection -ComputerName 127.0.0.1 -Port $target.Port -WarningAction SilentlyContinue
if (-not $connection.TcpTestSucceeded) {
    throw "$($target.Name) is not accepting connections on 127.0.0.1:$($target.Port)."
}
if ($response -notmatch 'Vaelith\s+0\.1\.0-SNAPSHOT\s+is running') {
    throw "Unexpected /vaelith response from $($target.Name): $response"
}
Write-Host "PASS: $($target.Name) is reachable only through the configured localhost listener on port $($target.Port)."
Write-Host "PASS: Vaelith command response: $response"
