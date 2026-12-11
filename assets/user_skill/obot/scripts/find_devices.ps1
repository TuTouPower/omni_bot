# 零依赖发现欧宝设备：mDNS (_obot._tcp, UDP 多播 best-effort) + 同网段 /24 HTTP 探活双通道合并。
# 仅 Windows 10/11 内置 PowerShell 5.1+/7+ 与 .NET 标准库，零外部依赖。
# 用法: .\find_devices.ps1 [-Simulate|--simulate] [-Subnet 192.168.1.0/24] [-Port 8765] [-TimeoutMs 450] [-Cache PATH]

$Simulate = $false
$Subnet = $null
$Port = 8765
$TimeoutMs = 450
$Cache = $null

$argIndex = 0
while ($argIndex -lt $args.Count) {
    $arg = $args[$argIndex]
    switch -Regex ($arg) {
        '^(-Simulate|--simulate)$' { $Simulate = $true }
        '^(-Subnet|--subnet)$' { $argIndex++; $Subnet = $args[$argIndex] }
        '^(-Port|--port)$' { $argIndex++; $Port = [int]$args[$argIndex] }
        '^(-TimeoutMs|--timeout-ms)$' { $argIndex++; $TimeoutMs = [int]$args[$argIndex] }
        '^(-Cache|--cache)$' { $argIndex++; $Cache = $args[$argIndex] }
        default { Write-Warning "unknown arg: $arg" }
    }
    $argIndex++
}

if (-not $Cache) {
    $homeDir = if ($env:USERPROFILE) { $env:USERPROFILE } else { $HOME }
    $Cache = Join-Path $homeDir ".obot\devices.json"
}

function ConvertTo-JsonArray {
    param([object[]]$InputItems)
    if (-not $InputItems -or $InputItems.Count -eq 0) { return "[]" }
    return (ConvertTo-Json -InputObject @($InputItems) -Depth 5)
}

function New-DeviceObject {
    param($Health, [string]$BaseUrl, [string]$Source)
    $boardName = ""
    if ($Health.PSObject.Properties.Name -contains "board_name" -and $Health.board_name) { $boardName = [string]$Health.board_name }
    return [ordered]@{
        device_id = [string]$Health.device_id
        device_name = [string]$Health.device_name
        device_group = [string]$Health.device_group
        base_url = $BaseUrl
        edition = [string]$Health.edition
        busy = [bool]$Health.busy
        peripheral_link = [string]$Health.peripheral_link
        board_name = $boardName
        discovery_source = $Source
    }
}

if ($Simulate) {
    $sample = @(
        @{ device_id = "sample-device-001"; device_name = "MEIZU20-0001"; device_group = "A"; base_url = "http://192.168.1.101:8765"; edition = "standalone"; busy = $false; peripheral_link = "ble_gatt"; board_name = "AI Fei-5B1249"; discovery_source = "simulate" },
        @{ device_id = "sample-device-002"; device_name = "MEIZU20-0002"; device_group = "A"; base_url = "http://192.168.1.102:8765"; edition = "standalone"; busy = $true; peripheral_link = "usb_cdc"; board_name = "AI Fei-5B1250"; discovery_source = "simulate" }
    )
    Write-Output (ConvertTo-JsonArray @($sample))
    return
}

function Get-LocalSubnetBase {
    if ($Subnet) {
        $parts = ($Subnet -split '/')[0] -split '\.'
        return "{0}.{1}.{2}" -f $parts[0], $parts[1], $parts[2]
    }
    try {
        $ip = $null
        $defaultRoute = Get-NetRoute -AddressFamily IPv4 -DestinationPrefix "0.0.0.0/0" -ErrorAction Stop |
            Sort-Object RouteMetric | Select-Object -First 1
        if ($defaultRoute) {
            $ip = Get-NetIPAddress -InterfaceIndex $defaultRoute.InterfaceIndex -AddressFamily IPv4 -ErrorAction Stop |
                Where-Object { $_.IPAddress -notlike "169.254.*" } |
                Select-Object -First 1 -ExpandProperty IPAddress
        }
        if (-not $ip) {
            $ip = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction Stop |
                Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
                Select-Object -First 1 -ExpandProperty IPAddress
        }
        if ($ip) {
            $parts = $ip -split '\.'
            return "{0}.{1}.{2}" -f $parts[0], $parts[1], $parts[2]
        }
    } catch { }
    return "192.168.1"
}

function Read-DnsName {
    param([byte[]]$Data, [ref]$Offset)
    $parts = @()
    $jumped = $false
    $end = $Offset.Value
    while ($true) {
        $length = $Data[$Offset.Value]
        if ($length -eq 0) {
            if (-not $jumped) { $end = $Offset.Value + 1 }
            break
        }
        if (($length -band 0xC0) -eq 0xC0) {
            $pointer = (($length -band 0x3F) -shl 8) -bor $Data[$Offset.Value + 1]
            $sub = Read-DnsName -Data $Data -Offset ([ref]$pointer)
            if ($sub) { $parts += $sub }
            if (-not $jumped) { $end = $Offset.Value + 2 }
            break
        }
        $Offset.Value++
        $parts += [System.Text.Encoding]::UTF8.GetString($Data, $Offset.Value, $length)
        $Offset.Value += $length
    }
    $Offset.Value = $end
    return ($parts -join ".")
}

function Get-MdnsIps {
    $ips = @()
    try {
        $queryName = "_obot._tcp.local"
        $nameBytes = @()
        foreach ($label in $queryName.Split(".")) {
            $nameBytes += [byte]$label.Length
            $nameBytes += [System.Text.Encoding]::ASCII.GetBytes($label)
        }
        $nameBytes += [byte]0
        $packet = [System.Collections.Generic.List[byte]]::new()
        $packet.AddRange([byte[]](0,0, 0,0, 0,1, 0,0, 0,0, 0,0))
        $packet.AddRange($nameBytes)
        $packet.AddRange([byte[]](0,12, 0,1))
        $udp = [System.Net.Sockets.UdpClient]::new()
        $udp.Client.SetSocketOption([System.Net.Sockets.SocketOptionLevel]::Socket, [System.Net.Sockets.SocketOptionName]::ReuseAddress, $true)
        $udp.Client.Bind([System.Net.IPEndPoint]::new([System.Net.IPAddress]::Any, 5353))
        $udp.ReceiveTimeout = 300
        $endpoint = [System.Net.IPEndPoint]::new([System.Net.IPAddress]::Parse("224.0.0.251"), 5353)
        [void]$udp.Send($packet.ToArray(), $packet.Count, $endpoint)
        $deadline = [DateTime]::UtcNow.AddSeconds(1.5)
        $targets = @()
        while ([DateTime]::UtcNow -lt $deadline) {
            try {
                $data = $udp.Receive([ref]$endpoint)
            } catch { continue }
            try {
                $qd = ([int]$data[4] -shl 8) -bor $data[5]
                $an = ([int]$data[6] -shl 8) -bor $data[7]
                $pos = [ref]12
                for ($i = 0; $i -lt $qd; $i++) {
                    [void](Read-DnsName -Data $data -Offset $pos)
                    $pos.Value += 4
                }
                for ($i = 0; $i -lt $an; $i++) {
                    [void](Read-DnsName -Data $data -Offset $pos)
                    $rtype = ([int]$data[$pos.Value] -shl 8) -bor $data[$pos.Value + 1]
                    $rdlen = ([int]$data[$pos.Value + 8] -shl 8) -bor $data[$pos.Value + 9]
                    $pos.Value += 10
                    if ($rtype -eq 12) {
                        $target = Read-DnsName -Data $data -Offset $pos
                        if ($target -and ($targets -notcontains $target)) { $targets += $target }
                    }
                    $pos.Value += $rdlen
                }
            } catch { continue }
        }
        $udp.Close()
        foreach ($target in $targets) {
            try {
                foreach ($addr in [System.Net.Dns]::GetHostAddresses($target)) {
                    if ($addr.AddressFamily -eq [System.Net.Sockets.AddressFamily]::InterNetwork -and $ips -notcontains $addr.ToString()) {
                        $ips += $addr.ToString()
                    }
                }
            } catch { }
        }
    } catch { }
    return $ips
}

$found = [ordered]@{}
function Add-Device {
    param($Device)
    $key = $Device.device_id
    if (-not $key) { $key = $Device.base_url }
    if ($found.Contains($key)) {
        $existing = $found[$key]
        if ($existing.discovery_source -ne $Device.discovery_source) {
            $Device.discovery_source = "mdns+probe"
        }
    }
    $found[$key] = $Device
}

if (-not ('System.Net.Http.HttpClient' -as [type])) {
    Add-Type -AssemblyName System.Net.Http
}

$client = [System.Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromMilliseconds([Math]::Max($TimeoutMs, 50))

function Probe-Ips {
    param([string[]]$Ips, [string]$Source)
    $tasks = @()
    foreach ($ip in $Ips) {
        $tasks += $client.GetStringAsync("http://$ip`:$Port/v1/health")
    }
    foreach ($task in $tasks) {
        $idx = [Array]::IndexOf($tasks, $task)
        try {
            $body = $task.GetAwaiter().GetResult()
            $health = $body | ConvertFrom-Json
            if ($health.service -eq "obot-open-api") {
                Add-Device (New-DeviceObject -Health $health -BaseUrl "http://$($Ips[$idx])`:$Port" -Source $Source)
            }
        } catch { }
    }
}

$mdnsIps = @(Get-MdnsIps)
if ($mdnsIps.Count -gt 0) { Probe-Ips -Ips $mdnsIps -Source "mdns" }

$base = Get-LocalSubnetBase
$allIps = 1..254 | ForEach-Object { "$base.$_" } | Where-Object { $mdnsIps -notcontains $_ }
Probe-Ips -Ips $allIps -Source "probe"

$devices = @($found.Values)
try {
    $cacheDir = Split-Path $Cache -Parent
    if ($cacheDir -and -not (Test-Path $cacheDir)) { New-Item -ItemType Directory -Force -Path $cacheDir | Out-Null }
    $merged = [ordered]@{}
    if (Test-Path $Cache) {
        try {
            foreach ($entry in (Get-Content $Cache -Raw | ConvertFrom-Json)) {
                $k = $entry.device_id
                if (-not $k) { $k = $entry.base_url }
                $merged[$k] = $entry
            }
        } catch { }
    }
    foreach ($device in $devices) {
        $k = $device.device_id
        if (-not $k) { $k = $device.base_url }
        $merged[$k] = $device
    }
    (ConvertTo-JsonArray @($merged.Values)) | Set-Content -Path $Cache -Encoding UTF8
} catch { }

Write-Output (ConvertTo-JsonArray $devices)
$client.Dispose()
