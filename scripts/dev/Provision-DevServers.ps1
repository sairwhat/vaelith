[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "Common.ps1")

$root = Get-VaelithRoot
$headers = @{ "User-Agent" = "Vaelith-DevSetup/0.1 (https://github.com/sairwhat/vaelith)" }
$targets = @(
    @{
        Name = "leaf"
        Directory = Join-Path $root "development/leaf"
        MetadataUrl = "https://dl.leafmc.one/v3/projects/leaf/versions/1.21.11/builds/latest"
        DownloadHost = "dl-data.leafmc.one"
        Port = 25565
        RconPort = 25575
    },
    @{
        Name = "folia"
        Directory = Join-Path $root "development/folia"
        MetadataUrl = "https://fill.papermc.io/v3/projects/folia/versions/1.21.11/builds"
        DownloadHost = "fill-data.papermc.io"
        Port = 25566
        RconPort = 25576
    }
)

function Write-PropertyFile {
    param([string] $Path, [hashtable] $Values)

    $lines = @(
        "# Local Vaelith development server. Keep this file private and out of Git."
        "server-ip=127.0.0.1"
        "server-port=$($Values.Port)"
        "online-mode=true"
        "enable-rcon=true"
        "rcon.port=$($Values.RconPort)"
        "rcon.password=$($Values.Password)"
        "enable-query=false"
        "max-players=2"
        "motd=Vaelith local $($Values.Name) development server"
    )
    [System.IO.File]::WriteAllLines($Path, [string[]]$lines, [System.Text.UTF8Encoding]::new($false))
}

foreach ($target in $targets) {
    $null = New-Item -ItemType Directory -Force -Path $target.Directory
    $propertiesPath = Join-Path $target.Directory "server.properties"
    $eulaPath = Join-Path $target.Directory "eula.txt"

    if ((Test-Path -LiteralPath $propertiesPath) -or (Test-Path -LiteralPath $eulaPath)) {
        throw "Refusing to overwrite existing runtime configuration in $($target.Directory). Inspect it manually before provisioning."
    }

    if ($target.Name -eq "leaf") {
        $build = Invoke-RestMethod -Uri $target.MetadataUrl -Headers $headers
        if ($build.channel -ne "STABLE") {
            throw "Leaf API latest build is not marked STABLE (build $($build.id), channel $($build.channel)); refusing download."
        }
    } else {
        $builds = Invoke-RestMethod -Uri $target.MetadataUrl -Headers $headers
        $build = $builds | Where-Object { $_.channel -eq "STABLE" } | Sort-Object -Property id -Descending | Select-Object -First 1
        if ($null -eq $build) {
            throw "PaperMC has no stable Folia 1.21.11 build available."
        }
    }

    $download = $build.downloads.'server:default'
    if (-not $download.url -or -not $download.checksums.sha256) {
        throw "Official $($target.Name) build metadata omitted its download URL or SHA-256."
    }
    $uri = [Uri] $download.url
    if ($uri.Scheme -ne "https" -or $uri.Host -ne $target.DownloadHost) {
        throw "Unexpected official download host for $($target.Name): $($uri.Host)"
    }

    $finalPath = Join-Path $target.Directory $download.name
    if (Test-Path -LiteralPath $finalPath) {
        throw "Refusing to overwrite existing server binary: $finalPath"
    }
    $partialPath = "$finalPath.partial"
    try {
        Invoke-WebRequest -Uri $download.url -Headers $headers -OutFile $partialPath
        $actualHash = (Get-FileHash -LiteralPath $partialPath -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($actualHash -ne $download.checksums.sha256.ToLowerInvariant()) {
            throw "SHA-256 mismatch for $($download.name): expected $($download.checksums.sha256), got $actualHash."
        }
        if ((Get-Item -LiteralPath $partialPath).Length -ne $download.size) {
            throw "Size mismatch for $($download.name): expected $($download.size) bytes."
        }
        Move-Item -LiteralPath $partialPath -Destination $finalPath
    }
    finally {
        if (Test-Path -LiteralPath $partialPath) {
            Remove-Item -LiteralPath $partialPath
        }
    }

    $passwordBytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $random.GetBytes($passwordBytes)
    } finally {
        $random.Dispose()
    }
    $password = [BitConverter]::ToString($passwordBytes).Replace("-", "").ToLowerInvariant()
    Write-PropertyFile -Path $propertiesPath -Values @{
        Name = $target.Name
        Port = $target.Port
        RconPort = $target.RconPort
        Password = $password
    }
    Set-Content -LiteralPath $eulaPath -Value "eula=false" -Encoding ascii

    $recordPath = Join-Path $target.Directory "build-verification.txt"
    $record = @(
        "Project: $($target.Name)"
        "Minecraft: 1.21.11"
        "Build: $($build.id)"
        "Channel: $($build.channel)"
        "Published: $($build.time)"
        "File: $($download.name)"
        "URL: $($download.url)"
        "Expected SHA-256: $($download.checksums.sha256)"
        "Verified SHA-256: $actualHash"
        "Size: $($download.size) bytes"
        "EULA: not accepted (eula=false)"
    )
    [System.IO.File]::WriteAllLines($recordPath, [string[]]$record, [System.Text.UTF8Encoding]::new($false))

    Write-Host "Installed verified $($target.Name) build $($build.id): $finalPath"
    Write-Host "SHA-256: $actualHash"
    Write-Host "EULA remains unaccepted. Review $eulaPath and accept it yourself before starting."
}

foreach ($name in @("paper", "velocity")) {
    $null = New-Item -ItemType Directory -Force -Path (Join-Path $root "development/$name")
}
