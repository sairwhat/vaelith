[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $RuntimeRoot,
    [Parameter(Mandatory)][string] $Component,
    [Parameter(Mandatory)][string] $PipeName
)

$ErrorActionPreference = "Stop"
$RuntimeRoot = (Resolve-Path -LiteralPath $RuntimeRoot).Path
$metadata = Get-Content -LiteralPath (Join-Path $RuntimeRoot "runtime.json") -Raw | ConvertFrom-Json
$workingDirectory = if ($Component -eq "proxy") {
    Join-Path $RuntimeRoot "proxy"
} else {
    Join-Path $RuntimeRoot $Component
}
$backendPlatform = $metadata.backend
$java = (Get-Command java.exe -ErrorAction Stop).Source
$jar = if ($Component -eq "proxy") {
    Join-Path $workingDirectory "velocity-4.3.1-45.jar"
} elseif ($backendPlatform -eq "leaf") {
    Join-Path $workingDirectory "leaf-1.21.11-185.jar"
} else {
    Join-Path $workingDirectory "folia-1.21.11-14.jar"
}
if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) {
    throw "The isolated runtime JAR is missing: $jar"
}

$process = [System.Diagnostics.Process]::new()
$process.StartInfo.FileName = $java
$process.StartInfo.Arguments = if ($Component -eq "proxy") {
    "-Xms256m -Xmx512m -jar `"$jar`""
} else {
    "-Xms512m -Xmx1g -jar `"$jar`" --nogui"
}
$process.StartInfo.WorkingDirectory = $workingDirectory
$process.StartInfo.UseShellExecute = $false
$process.StartInfo.CreateNoWindow = $true
$process.StartInfo.RedirectStandardInput = $true
if (-not $process.Start()) {
    throw "Unable to start the isolated Java runtime."
}
$javaPidPath = Join-Path $RuntimeRoot "$Component.java.pid"
$supervisorPidPath = Join-Path $RuntimeRoot "$Component.supervisor.pid"
Set-Content -LiteralPath $javaPidPath -Value $process.Id -Encoding ascii

try {
    while (-not $process.HasExited) {
        $pipe = [System.IO.Pipes.NamedPipeServerStream]::new(
            $PipeName,
            [System.IO.Pipes.PipeDirection]::InOut,
            1,
            [System.IO.Pipes.PipeTransmissionMode]::Byte,
            [System.IO.Pipes.PipeOptions]::Asynchronous -bor [System.IO.Pipes.PipeOptions]::CurrentUserOnly
        )
        try {
            $connectTask = $pipe.WaitForConnectionAsync()
            while (-not $process.HasExited -and -not $connectTask.IsCompleted) {
                Start-Sleep -Milliseconds 200
            }
            if ($process.HasExited) {
                break
            }
            $connectTask.GetAwaiter().GetResult()
            $reader = [System.IO.StreamReader]::new($pipe)
            try {
                $request = $reader.ReadLine()
            }
            finally {
                $reader.Dispose()
            }
            if ($request -eq "shutdown") {
                $command = if ($Component -eq "proxy") { "end" } else { "stop" }
                $process.StandardInput.WriteLine($command)
                $process.StandardInput.Flush()
                [void]$process.WaitForExit(60000)
            }
        }
        finally {
            $pipe.Dispose()
        }
    }
    $process.WaitForExit()
}
finally {
    $process.Dispose()
    Remove-Item -LiteralPath $javaPidPath -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $supervisorPidPath -ErrorAction SilentlyContinue
}
