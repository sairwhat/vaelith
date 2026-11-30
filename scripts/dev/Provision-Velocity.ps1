[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "Common.ps1")

$root = Get-VaelithRoot
$directory = Join-Path $root "development/velocity"
$version = "4.3.1"
$buildId = 45
$metadataUrl = "https://fill.papermc.io/v3/projects/velocity/versions/$version/builds/$buildId"
$versionsUrl = "https://fill.papermc.io/v3/projects/velocity/versions"
$downloadHost = "fill-data.papermc.io"
$proxyPort = 25567
$backendPort = 25568

$javaCommand = Get-Command java -ErrorAction Stop
$javaStartInfo = [System.Diagnostics.ProcessStartInfo]::new()
$javaStartInfo.FileName = $javaCommand.Source
$javaStartInfo.Arguments = "-version"
$javaStartInfo.UseShellExecute = $false
$javaStartInfo.CreateNoWindow = $true
$javaStartInfo.RedirectStandardOutput = $true
$javaStartInfo.RedirectStandardError = $true
$javaProcess = [System.Diagnostics.Process]::new()
$javaProcess.StartInfo = $javaStartInfo
if (-not $javaProcess.Start()) {
    throw "Could not query the configured Java runtime."
}
$javaStandardOutput = $javaProcess.StandardOutput.ReadToEnd()
$javaStandardError = $javaProcess.StandardError.ReadToEnd()
$javaProcess.WaitForExit()
if ($javaProcess.ExitCode -ne 0) {
    throw "Could not query the configured Java runtime."
}
$javaVersionLine = @("$javaStandardOutput`n$javaStandardError" -split '\r?\n' | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })[0]
$javaVersionMatch = [regex]::Match($javaVersionLine, 'version "([0-9]+)')
if (-not $javaVersionMatch.Success) {
    throw "Could not parse the Java runtime version from: $javaVersionLine"
}
$javaMajor = [int]$javaVersionMatch.Groups[1].Value
if ($javaMajor -lt 25) {
    throw "Velocity $version requires Java 25 or newer; found Java $javaMajor."
}

$headers = @{ "User-Agent" = "Vaelith-DevSetup/0.1 (https://github.com/sairwhat/vaelith)" }
$versions = Invoke-RestMethod -Uri $versionsUrl -Headers $headers
$versionInfo = $versions.versions |
    Where-Object { $_.version.id -eq $version } |
    Select-Object -First 1
if ($null -eq $versionInfo -or $versionInfo.version.support.status -ne "SUPPORTED") {
    throw "Velocity $version is not marked SUPPORTED by the official PaperMC Fill API."
}
if ($versionInfo.version.java.version.minimum -gt $javaMajor) {
    throw "Velocity $version requires Java $($versionInfo.version.java.version.minimum); found Java $javaMajor."
}

$build = Invoke-RestMethod -Uri $metadataUrl -Headers $headers
if ($build.id -ne $buildId -or $build.channel -ne "STABLE") {
    throw "Official metadata did not return the requested stable Velocity $version build $buildId."
}
$download = $build.downloads.'server:default'
if (-not $download.url -or -not $download.checksums.sha256 -or -not $download.size) {
    throw "Official Velocity metadata omitted its download URL, SHA-256, or file size."
}
$uri = [Uri]$download.url
if ($uri.Scheme -ne "https" -or $uri.Host -ne $downloadHost) {
    throw "Unexpected official Velocity download host: $($uri.Host)"
}

$null = New-Item -ItemType Directory -Force -Path $directory
$jarPath = Join-Path $directory $download.name
$configPath = Join-Path $directory "velocity.toml"
$secretPath = Join-Path $directory "forwarding.secret"
$recordPath = Join-Path $directory "build-verification.txt"
$metricsDirectory = Join-Path $directory "plugins/bStats"
$metricsConfigPath = Join-Path $metricsDirectory "config.txt"
foreach ($path in @($configPath, $secretPath, $recordPath, $metricsConfigPath)) {
    if (Test-Path -LiteralPath $path) {
        throw "Refusing to overwrite existing Velocity runtime data: $path"
    }
}

$actualHash = $null
if (Test-Path -LiteralPath $jarPath) {
    $actualHash = (Get-FileHash -LiteralPath $jarPath -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualHash -ne $download.checksums.sha256.ToLowerInvariant() -or
        (Get-Item -LiteralPath $jarPath).Length -ne $download.size) {
        throw "Existing Velocity JAR does not match the official build metadata; refusing to overwrite it."
    }
}
else {
    $partialPath = "$jarPath.partial"
    try {
        Invoke-WebRequest -Uri $download.url -Headers $headers -OutFile $partialPath
        $actualHash = (Get-FileHash -LiteralPath $partialPath -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($actualHash -ne $download.checksums.sha256.ToLowerInvariant()) {
            throw "SHA-256 mismatch for $($download.name): expected $($download.checksums.sha256), got $actualHash."
        }
        if ((Get-Item -LiteralPath $partialPath).Length -ne $download.size) {
            throw "Size mismatch for $($download.name): expected $($download.size) bytes."
        }
        Move-Item -LiteralPath $partialPath -Destination $jarPath
    }
    finally {
        if (Test-Path -LiteralPath $partialPath) {
            Remove-Item -LiteralPath $partialPath
        }
    }
}

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($jarPath)
try {
    $entries = @($archive.Entries | Where-Object { $_.FullName -match '(^|/)default-velocity\.toml$' })
    if ($entries.Count -ne 1) {
        throw "Expected one bundled default-velocity.toml in the verified Velocity JAR; found $($entries.Count)."
    }
    $reader = [System.IO.StreamReader]::new($entries[0].Open())
    try {
        $configuration = $reader.ReadToEnd()
    }
    finally {
        $reader.Dispose()
    }
}
finally {
    $archive.Dispose()
}

function Set-TomlProperty {
    param(
        [string]$Text,
        [string]$Name,
        [string]$Value
    )

    $pattern = "(?m)^$([regex]::Escape($Name))\s*=\s*.*$"
    if ([regex]::Matches($Text, $pattern).Count -ne 1) {
        throw "Expected exactly one top-level '$Name' setting in Velocity's bundled configuration."
    }
    return [regex]::Replace($Text, $pattern, "$Name = $Value", 1)
}

$configuration = Set-TomlProperty -Text $configuration -Name "bind" -Value "`"127.0.0.1:$proxyPort`""
$configuration = Set-TomlProperty -Text $configuration -Name "online-mode" -Value "true"
$configuration = Set-TomlProperty -Text $configuration -Name "player-info-forwarding-mode" -Value "`"modern`""
$configuration = Set-TomlProperty -Text $configuration -Name "forwarding-secret-file" -Value "`"forwarding.secret`""

$lobbyPattern = '(?m)^lobby\s*=\s*"[^"]*"$'
if ([regex]::Matches($configuration, $lobbyPattern).Count -ne 1) {
    throw "Expected exactly one lobby server in Velocity's bundled configuration."
}
$configuration = [regex]::Replace($configuration, $lobbyPattern, "lobby = `"127.0.0.1:$backendPort`"", 1)

$secretBytes = New-Object byte[] 32
$random = [Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $random.GetBytes($secretBytes)
}
finally {
    $random.Dispose()
}
$forwardingSecret = [BitConverter]::ToString($secretBytes).Replace("-", "").ToLowerInvariant()
[System.IO.File]::WriteAllText($secretPath, $forwardingSecret, [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllText($configPath, $configuration, [System.Text.UTF8Encoding]::new($false))
$null = New-Item -ItemType Directory -Force -Path $metricsDirectory
$metricsConfig = @(
    "# bStats telemetry is disabled for this local feasibility runtime."
    "enabled=false"
    "server-uuid=$([Guid]::NewGuid().ToString())"
    "log-errors=false"
    "log-sent-data=false"
    "log-response-status-text=false"
)
[System.IO.File]::WriteAllLines($metricsConfigPath, [string[]]$metricsConfig, [System.Text.UTF8Encoding]::new($false))

$record = @(
    "Project: Velocity"
    "Version: $version"
    "Support status: $($versionInfo.version.support.status)"
    "Build: $($build.id)"
    "Channel: $($build.channel)"
    "Published: $($build.time)"
    "Java minimum from official metadata: $($versionInfo.version.java.version.minimum)"
    "Java used for provisioning: $javaVersionLine"
    "File: $($download.name)"
    "URL: $($download.url)"
    "Expected SHA-256: $($download.checksums.sha256)"
    "Verified SHA-256: $actualHash"
    "Size: $($download.size) bytes"
    "Proxy bind: 127.0.0.1:$proxyPort"
    "Forwarding: modern; generated secret stored locally"
    "Backend target: 127.0.0.1:$backendPort"
    "bStats telemetry: disabled"
    "Started by provisioner: no"
)
[System.IO.File]::WriteAllLines($recordPath, [string[]]$record, [System.Text.UTF8Encoding]::new($false))

Write-Host "Installed verified Velocity $version build ${buildId}: $jarPath"
Write-Host "SHA-256: $actualHash"
Write-Host "Local configuration binds only to 127.0.0.1:$proxyPort; backend target is 127.0.0.1:$backendPort."
Write-Host "A 256-bit forwarding secret was generated locally and was not printed."
Write-Host "Velocity was not started. Runtime files are excluded from Git."
