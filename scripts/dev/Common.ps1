Set-StrictMode -Version Latest

$script:DevServerDefinitions = @{
    leaf = @{
        Directory = "leaf"
        JarPattern = "leaf-1.21.11-*.jar"
        Port = 25565
        RconPort = 25575
    }
    folia = @{
        Directory = "folia"
        JarPattern = "folia-1.21.11-*.jar"
        Port = 25566
        RconPort = 25576
    }
}

function Get-VaelithRoot {
    return (Resolve-Path (Join-Path $PSScriptRoot "../..")).Path
}

function Get-DevServer {
    param(
        [Parameter(Mandatory)]
        [ValidateSet("leaf", "folia")]
        [string] $Name
    )

    $definition = $script:DevServerDefinitions[$Name]
    $root = Get-VaelithRoot
    $directory = Join-Path $root "development/$($definition.Directory)"
    $jars = @(Get-ChildItem -LiteralPath $directory -Filter $definition.JarPattern -File -ErrorAction SilentlyContinue)
    if ($jars.Count -gt 1) {
        throw "More than one $Name server JAR is present in $directory. Keep only the selected build."
    }
    $jarPath = if ($jars.Count -eq 1) { $jars[0].FullName } else { Join-Path $directory $definition.JarPattern }
    return @{
        Name = $Name
        Directory = $directory
        JarPath = $jarPath
        Port = $definition.Port
        RconPort = $definition.RconPort
        PropertiesPath = Join-Path $root "development/$($definition.Directory)/server.properties"
        EulaPath = Join-Path $root "development/$($definition.Directory)/eula.txt"
        PidPath = Join-Path $root "development/$($definition.Directory)/.server.pid"
        StdoutPath = Join-Path $root "development/$($definition.Directory)/console.out.log"
        StderrPath = Join-Path $root "development/$($definition.Directory)/console.err.log"
    }
}

function Read-ServerProperties {
    param([Parameter(Mandatory)][string] $Path)

    $properties = @{}
    if (-not (Test-Path -LiteralPath $Path)) {
        throw "Missing server.properties: $Path"
    }
    foreach ($line in Get-Content -LiteralPath $Path) {
        if ($line -match '^\s*([^#\s][^=]*)=(.*)$') {
            $properties[$matches[1].Trim()] = $matches[2].Trim()
        }
    }
    return $properties
}

function Assert-DevServerConfiguration {
    param([Parameter(Mandatory)][hashtable] $Server)

    $properties = Read-ServerProperties -Path $Server.PropertiesPath
    if ($properties["server-ip"] -ne "127.0.0.1") {
        throw "$($Server.Name) must bind to 127.0.0.1; refusing to start."
    }
    if ($properties["server-port"] -ne "$($Server.Port)") {
        throw "$($Server.Name) must use port $($Server.Port); refusing to start."
    }
    if ($properties["enable-rcon"] -ne "true" -or $properties["rcon.port"] -ne "$($Server.RconPort)") {
        throw "$($Server.Name) must have local RCON enabled on port $($Server.RconPort)."
    }
    if ([string]::IsNullOrWhiteSpace($properties["rcon.password"])) {
        throw "$($Server.Name) has no RCON password configured."
    }
    return $properties
}

function Read-ExactBytes {
    param(
        [Parameter(Mandatory)][System.IO.Stream] $Stream,
        [Parameter(Mandatory)][int] $Count
    )

    $buffer = [byte[]]::new($Count)
    $offset = 0
    while ($offset -lt $Count) {
        $read = $Stream.Read($buffer, $offset, $Count - $offset)
        if ($read -le 0) {
            throw "Unexpected close while reading an RCON response."
        }
        $offset += $read
    }
    return ,$buffer
}

function Send-RconPacket {
    param(
        [Parameter(Mandatory)][System.IO.Stream] $Stream,
        [Parameter(Mandatory)][int] $Id,
        [Parameter(Mandatory)][int] $Type,
        [Parameter(Mandatory)][string] $Payload
    )

    $payloadBytes = [System.Text.Encoding]::UTF8.GetBytes($Payload)
    $bodyLength = 4 + 4 + $payloadBytes.Length + 2
    $packet = [byte[]]::new(4 + $bodyLength)
    [BitConverter]::GetBytes($bodyLength).CopyTo($packet, 0)
    [BitConverter]::GetBytes($Id).CopyTo($packet, 4)
    [BitConverter]::GetBytes($Type).CopyTo($packet, 8)
    $payloadBytes.CopyTo($packet, 12)
    $packet[$packet.Length - 2] = 0
    $packet[$packet.Length - 1] = 0
    $Stream.Write($packet, 0, $packet.Length)
    $Stream.Flush()
}

function Receive-RconPacket {
    param([Parameter(Mandatory)][System.IO.Stream] $Stream)

    $lengthBytes = Read-ExactBytes -Stream $Stream -Count 4
    $length = [BitConverter]::ToInt32($lengthBytes, 0)
    if ($length -lt 10 -or $length -gt 65536) {
        throw "Invalid RCON response packet length: $length"
    }
    $body = Read-ExactBytes -Stream $Stream -Count $length
    return @{
        Id = [BitConverter]::ToInt32($body, 0)
        Type = [BitConverter]::ToInt32($body, 4)
        Payload = [System.Text.Encoding]::UTF8.GetString($body, 8, $length - 10)
    }
}

function Invoke-DevRcon {
    param(
        [Parameter(Mandatory)][hashtable] $Server,
        [Parameter(Mandatory)][string] $Command
    )

    $properties = Assert-DevServerConfiguration -Server $Server
    $client = [System.Net.Sockets.TcpClient]::new()
    $client.ReceiveTimeout = 5000
    $client.SendTimeout = 5000
    try {
        $client.Connect("127.0.0.1", $Server.RconPort)
        $stream = $client.GetStream()
        Send-RconPacket -Stream $stream -Id 100 -Type 3 -Payload $properties["rcon.password"]
        $auth = Receive-RconPacket -Stream $stream
        if ($auth.Id -eq -1 -or $auth.Id -ne 100) {
            throw "RCON authentication failed for $($Server.Name)."
        }

        Send-RconPacket -Stream $stream -Id 101 -Type 2 -Payload $Command
        $response = Receive-RconPacket -Stream $stream
        if ($response.Id -ne 101) {
            throw "Unexpected RCON response for $($Server.Name)."
        }
        return $response.Payload.Trim()
    }
    finally {
        $client.Dispose()
    }
}
