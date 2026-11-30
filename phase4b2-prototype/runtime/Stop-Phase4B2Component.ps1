[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $RuntimeRoot,
    [Parameter(Mandatory)][ValidateSet("proxy", "leaf", "folia", "leaf-next", "folia-next")][string] $Component
)

$ErrorActionPreference = "Stop"
$RuntimeRoot = (Resolve-Path -LiteralPath $RuntimeRoot).Path
$pipePath = Join-Path $RuntimeRoot "$Component.control-pipe"
$javaPidPath = Join-Path $RuntimeRoot "$Component.java.pid"
if (-not (Test-Path -LiteralPath $pipePath) -or -not (Test-Path -LiteralPath $javaPidPath)) {
    throw "No running isolated $Component supervisor is recorded under $RuntimeRoot."
}
$pipeName = (Get-Content -LiteralPath $pipePath -Raw).Trim()
$pipe = [System.IO.Pipes.NamedPipeClientStream]::new(
    ".",
    $pipeName,
    [System.IO.Pipes.PipeDirection]::InOut,
    [System.IO.Pipes.PipeOptions]::None
)
try {
    $pipe.Connect(5000)
    $writer = [System.IO.StreamWriter]::new($pipe)
    $writer.AutoFlush = $true
    $writer.WriteLine("shutdown")
}
finally {
    $pipe.Dispose()
}

$javaId = [int](Get-Content -LiteralPath $javaPidPath -Raw).Trim()
$deadline = [DateTime]::UtcNow.AddSeconds(75)
while ([DateTime]::UtcNow -lt $deadline) {
    if (-not (Get-Process -Id $javaId -ErrorAction SilentlyContinue)) {
        Write-Host "Isolated $Component stopped gracefully."
        return
    }
    Start-Sleep -Milliseconds 250
}
throw "The isolated $Component did not exit after the graceful console command. It was not terminated; inspect its logs."
