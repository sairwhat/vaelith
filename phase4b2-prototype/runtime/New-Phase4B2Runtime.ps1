[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidateSet("leaf", "folia")]
    [string] $Backend,
    [Parameter(Mandatory)]
    [ValidateSet("online", "offline")]
    [string] $Mode
)

$ErrorActionPreference = "Stop"
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot "../..")).Path
$scratchRoot = Join-Path $env:LOCALAPPDATA "Temp/opencode/phase4b2"
$runtimeName = "$Backend-$Mode"
$runtimeRoot = Join-Path $scratchRoot $runtimeName

if (Test-Path -LiteralPath $runtimeRoot) {
    throw "Refusing to overwrite an existing isolated runtime: $runtimeRoot"
}

$portMap = @{
    "leaf-online" = @(25667, 25668, 25669)
    "leaf-offline" = @(25670, 25671, 25672)
    "folia-online" = @(25673, 25674, 25675)
    "folia-offline" = @(25676, 25677, 25678)
}
$ports = $portMap[$runtimeName]
function Assert-PortFree {
    param([Parameter(Mandatory)][int] $Port)
    $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $Port)
    try {
        $listener.Start()
    }
    catch {
        throw "Loopback port $Port is already in use; no runtime was started."
    }
    finally {
        $listener.Stop()
    }
}
foreach ($port in $ports) {
    Assert-PortFree -Port $port
}

$backendSource = Join-Path $repositoryRoot "development/$Backend"
$velocitySource = Join-Path $repositoryRoot "development/velocity"
$backendJarName = if ($Backend -eq "leaf") { "leaf-1.21.11-185.jar" } else { "folia-1.21.11-14.jar" }
$backendJarSource = Join-Path $backendSource $backendJarName
$velocityJarSource = Join-Path $velocitySource "velocity-4.3.1-45.jar"
$proxyPluginSource = Join-Path $repositoryRoot "phase4b2-prototype/build/libs/vaelith-phase4b2-prototype-0.1.0-proxy.jar"
$backendPluginSource = Join-Path $repositoryRoot "phase4b2-prototype/build/libs/vaelith-phase4b2-prototype-0.1.0-backend.jar"

foreach ($path in @($backendJarSource, $velocityJarSource, $proxyPluginSource, $backendPluginSource)) {
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) {
        throw "Required locally provisioned binary is missing: $path"
    }
}
$expectedBackendHash = if ($Backend -eq "leaf") {
    "770de08e38a207e814be0154fd0bea6606b301581338a113bcfc989765977432"
} else {
    "f52c408490a0225611e67907a3ca19f7e6da2c6bc899e715d5f46844e7103c39"
}
$expectedVelocityHash = "0844bcabdcdb4f5b875906fd4c3365bc1bb76918e42bc595ed88ad195258dd75"
$actualBackendHash = (Get-FileHash -LiteralPath $backendJarSource -Algorithm SHA256).Hash.ToLowerInvariant()
$actualVelocityHash = (Get-FileHash -LiteralPath $velocityJarSource -Algorithm SHA256).Hash.ToLowerInvariant()
if ($actualBackendHash -ne $expectedBackendHash -or $actualVelocityHash -ne $expectedVelocityHash) {
    throw "A local runtime JAR does not match its previously verified official checksum."
}
foreach ($sourceDirectory in @("libraries", "cache", "versions")) {
    if (-not (Test-Path -LiteralPath (Join-Path $backendSource $sourceDirectory) -PathType Container)) {
        throw "The local $Backend runtime is missing its $sourceDirectory directory."
    }
}

$null = New-Item -ItemType Directory -Force -Path $runtimeRoot
$proxyDirectory = Join-Path $runtimeRoot "proxy"
$backendDirectory = Join-Path $runtimeRoot $Backend
$backendNextName = "$Backend-next"
$backendNextDirectory = Join-Path $runtimeRoot $backendNextName
$null = New-Item -ItemType Directory -Force -Path $proxyDirectory
$null = New-Item -ItemType Directory -Force -Path $backendDirectory, $backendNextDirectory

foreach ($targetDirectory in @($backendDirectory, $backendNextDirectory)) {
    Copy-Item -LiteralPath $backendJarSource -Destination (Join-Path $targetDirectory $backendJarName)
    Copy-Item -LiteralPath (Join-Path $backendSource "libraries") -Destination $targetDirectory -Recurse
    Copy-Item -LiteralPath (Join-Path $backendSource "cache") -Destination $targetDirectory -Recurse
    Copy-Item -LiteralPath (Join-Path $backendSource "versions") -Destination $targetDirectory -Recurse
}
Copy-Item -LiteralPath $velocityJarSource -Destination (Join-Path $proxyDirectory "velocity-4.3.1-45.jar")

$forwardingBytes = [byte[]]::new(32)
$assertionBytesA = [byte[]]::new(32)
$assertionBytesB = [byte[]]::new(32)
$random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $random.GetBytes($forwardingBytes)
    $random.GetBytes($assertionBytesA)
    $random.GetBytes($assertionBytesB)
}
finally {
    $random.Dispose()
}
$forwardingSecret = [BitConverter]::ToString($forwardingBytes).Replace("-", "").ToLowerInvariant()
$assertionKeyA = [Convert]::ToBase64String($assertionBytesA)
$assertionKeyB = [Convert]::ToBase64String($assertionBytesB)
[Array]::Clear($forwardingBytes, 0, $forwardingBytes.Length)
[Array]::Clear($assertionBytesA, 0, $assertionBytesA.Length)
[Array]::Clear($assertionBytesB, 0, $assertionBytesB.Length)

$velocityJar = Join-Path $proxyDirectory "velocity-4.3.1-45.jar"
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($velocityJar)
try {
    $entries = @($archive.Entries | Where-Object { $_.FullName -match '(^|/)default-velocity\.toml$' })
    if ($entries.Count -ne 1) {
        throw "Expected one bundled default Velocity configuration."
    }
    $reader = [System.IO.StreamReader]::new($entries[0].Open())
    try {
        $velocityConfiguration = $reader.ReadToEnd()
    }
    finally {
        $reader.Dispose()
    }
}
finally {
    $archive.Dispose()
}

function Set-TomlProperty {
    param([string] $Text, [string] $Name, [string] $Value)
    $pattern = "(?m)^$([regex]::Escape($Name))\s*=\s*.*$"
    if ([regex]::Matches($Text, $pattern).Count -ne 1) {
        throw "Velocity's bundled config did not contain one '$Name' setting."
    }
    return [regex]::Replace($Text, $pattern, "$Name = $Value", 1)
}

$isOnline = $Mode -eq "online"
$onlineText = if ($isOnline) { "true" } else { "false" }
$velocityConfiguration = Set-TomlProperty $velocityConfiguration "bind" "`"127.0.0.1:$($ports[0])`""
$velocityConfiguration = Set-TomlProperty $velocityConfiguration "online-mode" $onlineText
$velocityConfiguration = Set-TomlProperty $velocityConfiguration "force-key-authentication" $onlineText
$velocityConfiguration = Set-TomlProperty $velocityConfiguration "player-info-forwarding-mode" '"modern"'
$velocityConfiguration = Set-TomlProperty $velocityConfiguration "forwarding-secret-file" '"forwarding.secret"'
$lobbyPattern = '(?m)^lobby\s*=\s*"[^"]*"$'
if ([regex]::Matches($velocityConfiguration, $lobbyPattern).Count -ne 1) {
    throw "Velocity's bundled config did not contain exactly one lobby server."
}
$velocityConfiguration = [regex]::Replace(
    $velocityConfiguration,
    $lobbyPattern,
    "lobby = `"127.0.0.1:$($ports[1])`"",
    1
)
$velocityConfiguration = [regex]::Replace(
    $velocityConfiguration,
    $lobbyPattern,
    "lobby = `"127.0.0.1:$($ports[1])`"`r`nlobby-next = `"127.0.0.1:$($ports[2])`"",
    1
)
[IO.File]::WriteAllText(
    (Join-Path $proxyDirectory "velocity.toml"),
    $velocityConfiguration,
    [Text.UTF8Encoding]::new($false)
)
[IO.File]::WriteAllText(
    (Join-Path $proxyDirectory "forwarding.secret"),
    $forwardingSecret,
    [Text.UTF8Encoding]::new($false)
)

$backendId = "${Backend}-test"
$backendNextId = "${Backend}-next-test"
$assertionKeyId = "${Backend}-key-1"
$assertionNextKeyId = "${Backend}-next-key-1"
$proxyPluginData = Join-Path $proxyDirectory "plugins/vaelith-p4b2-proxy"
$backendPluginDirectory = Join-Path $backendDirectory "plugins"
$backendPluginData = Join-Path $backendPluginDirectory "VaelithPhase4B2Prototype"
$backendNextPluginData = Join-Path $backendNextDirectory "plugins/VaelithPhase4B2Prototype"
$null = New-Item -ItemType Directory -Force -Path $proxyPluginData, $backendPluginDirectory, $backendPluginData, $backendNextPluginData
Copy-Item -LiteralPath $proxyPluginSource -Destination (Join-Path $proxyDirectory "plugins")
Copy-Item -LiteralPath $backendPluginSource -Destination $backendPluginDirectory
Copy-Item -LiteralPath $backendPluginSource -Destination (Join-Path $backendNextDirectory "plugins")

$proxyConfig = @(
    "proxy.id=phase4b2-proxy"
    "backend.count=2"
    "backend.0.server-name=lobby"
    "backend.0.backend-id=$backendId"
    "backend.0.tenant-id=tenant-test"
    "backend.0.network-id=network-test"
    "backend.0.scope-kind=LOCAL"
    "backend.0.scope-id=$backendId"
    "backend.0.key-id=$assertionKeyId"
    "backend.0.key-base64=$assertionKeyA"
    "backend.0.premium-only=true"
    "backend.1.server-name=lobby-next"
    "backend.1.backend-id=$backendNextId"
    "backend.1.tenant-id=tenant-test"
    "backend.1.network-id=network-test"
    "backend.1.scope-kind=LOCAL"
    "backend.1.scope-id=$backendNextId"
    "backend.1.key-id=$assertionNextKeyId"
    "backend.1.key-base64=$assertionKeyB"
    "backend.1.premium-only=true"
)
$backendConfigA = @(
    "proxy.id=phase4b2-proxy"
    "backend.id=$backendId"
    "tenant-id=tenant-test"
    "network-id=network-test"
    "scope-kind=LOCAL"
    "scope-id=$backendId"
    "key.count=1"
    "key.active-id=$assertionKeyId"
    "key.0.id=$assertionKeyId"
    "key.0.base64=$assertionKeyA"
    "key.0.valid-until-ms=9223372036854775807"
    "max-pending=128"
    "challenge-ttl-ms=15000"
)
$backendConfigB = @(
    "proxy.id=phase4b2-proxy"
    "backend.id=$backendNextId"
    "tenant-id=tenant-test"
    "network-id=network-test"
    "scope-kind=LOCAL"
    "scope-id=$backendNextId"
    "key.count=1"
    "key.active-id=$assertionNextKeyId"
    "key.0.id=$assertionNextKeyId"
    "key.0.base64=$assertionKeyB"
    "key.0.valid-until-ms=9223372036854775807"
    "max-pending=128"
    "challenge-ttl-ms=15000"
)
[IO.File]::WriteAllLines((Join-Path $proxyPluginData "config.properties"), [string[]]$proxyConfig, [Text.UTF8Encoding]::new($false))
[IO.File]::WriteAllLines((Join-Path $backendPluginData "config.properties"), [string[]]$backendConfigA, [Text.UTF8Encoding]::new($false))
[IO.File]::WriteAllLines((Join-Path $backendNextPluginData "config.properties"), [string[]]$backendConfigB, [Text.UTF8Encoding]::new($false))

foreach ($target in @(
        @{ Directory = $backendDirectory; Port = $ports[1] }
        @{ Directory = $backendNextDirectory; Port = $ports[2] }
    )) {
    $serverProperties = @(
        "server-ip=127.0.0.1"
        "server-port=$($target.Port)"
        "online-mode=false"
        "motd=Private Phase 4B.2 feasibility runtime"
        "max-players=8"
        "view-distance=4"
        "simulation-distance=4"
        "spawn-protection=0"
        "enable-rcon=false"
        "enable-query=false"
        "white-list=false"
        "level-name=world"
    )
    [IO.File]::WriteAllLines(
        (Join-Path $target.Directory "server.properties"),
        [string[]]$serverProperties,
        [Text.UTF8Encoding]::new($false)
    )
    [IO.File]::WriteAllText(
        (Join-Path $target.Directory "eula.txt"),
        "eula=false`n",
        [Text.UTF8Encoding]::new($false)
    )
    $null = New-Item -ItemType Directory -Force -Path (Join-Path $target.Directory "config")
    $paperGlobal = @(
        "proxies:"
        "  velocity:"
        "    enabled: true"
        "    online-mode: $onlineText"
        "    secret: `"$forwardingSecret`""
    )
    [IO.File]::WriteAllLines(
        (Join-Path $target.Directory "config/paper-global.yml"),
        [string[]]$paperGlobal,
        [Text.UTF8Encoding]::new($false)
    )
}

$metricsDirectory = Join-Path $proxyDirectory "plugins/bStats"
$null = New-Item -ItemType Directory -Force -Path $metricsDirectory
$metrics = @(
    "enabled=false"
    "server-uuid=$([Guid]::NewGuid().ToString())"
    "log-errors=false"
    "log-sent-data=false"
    "log-response-status-text=false"
)
[IO.File]::WriteAllLines(
    (Join-Path $metricsDirectory "config.txt"),
    [string[]]$metrics,
    [Text.UTF8Encoding]::new($false)
)

foreach ($component in @("proxy", $Backend, $backendNextName)) {
    [IO.File]::WriteAllText(
        (Join-Path $runtimeRoot "$component.control-pipe"),
        "vaelith-p4b2-" + [Guid]::NewGuid().ToString("N"),
        [Text.UTF8Encoding]::new($false)
    )
}
$runtimeMetadata = [ordered]@{
    backend = $Backend
    backendNext = $backendNextName
    mode = $Mode
    proxyPort = $ports[0]
    backendPort = $ports[1]
    backendNextPort = $ports[2]
    proxyJarSha256 = (Get-FileHash -LiteralPath $velocityJar -Algorithm SHA256).Hash.ToLowerInvariant()
    backendJarSha256 = (Get-FileHash -LiteralPath (Join-Path $backendDirectory $backendJarName) -Algorithm SHA256).Hash.ToLowerInvariant()
}
$runtimeMetadata | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $runtimeRoot "runtime.json") -Encoding utf8

Write-Host "Created isolated $Backend/$Mode runtime at $runtimeRoot."
Write-Host "Loopback only: Velocity $($ports[0]); backends $($ports[1]) and $($ports[2])."
Write-Host "Only verified server binaries, libraries, cache, and version metadata were copied; no worlds, plugin data, configs, EULA acceptance, or databases were copied."
Write-Host "Review and accept the Minecraft EULA yourself in both backend eula.txt files before starting either backend."
