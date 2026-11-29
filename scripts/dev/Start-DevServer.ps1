[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidateSet("leaf", "folia")]
    [string] $Server,
    [string] $Java = $(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin/java.exe" } else { "java.exe" })
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "Common.ps1")
$target = Get-DevServer -Name $Server

if (-not (Test-Path -LiteralPath $target.EulaPath) -or (Get-Content $target.EulaPath -Raw) -notmatch '(?m)^\s*eula\s*=\s*true\s*$') {
    throw "EULA is not accepted. Review $($target.EulaPath) and set eula=true yourself; this script will not accept it for you."
}
if (-not (Test-Path -LiteralPath $target.JarPath)) {
    throw "Server JAR is missing: $($target.JarPath). Run scripts/dev/Provision-DevServers.ps1."
}
$null = Assert-DevServerConfiguration -Server $target
$javaPath = (Get-Command $Java -ErrorAction Stop).Source
$javaVersion = (& $env:ComSpec /d /c "`"$javaPath`" -version 2>&1" | Out-String)
if ($javaVersion -notmatch 'version\s+"(?:25|2[6-9])(?:\.|")') {
    throw "Java 25 or newer is required for the local Paper-derived server runtime. Detected: $javaVersion"
}

if (Test-Path -LiteralPath $target.PidPath) {
    $existingId = [int](Get-Content -LiteralPath $target.PidPath -Raw).Trim()
    if (Get-Process -Id $existingId -ErrorAction SilentlyContinue) {
        throw "$($target.Name) is already running with PID $existingId."
    }
    Remove-Item -LiteralPath $target.PidPath
}

$process = Start-Process -FilePath $javaPath `
    -ArgumentList @("-Xms1G", "-Xmx2G", "-jar", "`"$($target.JarPath)`"", "--nogui") `
    -WorkingDirectory $target.Directory `
    -RedirectStandardOutput $target.StdoutPath `
    -RedirectStandardError $target.StderrPath `
    -PassThru -WindowStyle Hidden
Set-Content -LiteralPath $target.PidPath -Value $process.Id -Encoding ascii
Write-Host "Started $($target.Name) (PID $($process.Id)) on 127.0.0.1:$($target.Port)."
Write-Host "Logs: $($target.StdoutPath)"
