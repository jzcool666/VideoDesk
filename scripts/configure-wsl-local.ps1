# 在 Windows 端获取 WSL 地址并配置本地联调环境，适合追查网页和后端处于不同网络环境时的访问地址。
$ErrorActionPreference = 'Stop'
$repository = Split-Path $PSScriptRoot -Parent
$addressOutput = & wsl -d Ubuntu-22.04 -- hostname -I
if ($LASTEXITCODE -ne 0) { throw 'Cannot read WSL address' }
$localAddress = ($addressOutput.Trim() -split '\s+')[0]
$parsedAddress = $null
if (-not [Net.IPAddress]::TryParse($localAddress, [ref]$parsedAddress)) { throw 'Invalid WSL address' }
$configuration = Join-Path $repository '.env'
$contents = [IO.File]::ReadAllText($configuration)
$updates = @{
    SERVER_ADDRESS = $localAddress
    LOCAL_WSL_HOST = $localAddress
    MINIO_ENDPOINT = "http://${localAddress}:19000"
    VITE_DEV_PROXY_TARGET = "http://${localAddress}:9090"
}
foreach ($entry in $updates.GetEnumerator()) {
    $pattern = '(?m)^' + [regex]::Escape($entry.Key) + '=.*$'
    if ([regex]::IsMatch($contents, $pattern)) {
        $contents = [regex]::Replace($contents, $pattern, ($entry.Key + '=' + $entry.Value))
    } else {
        $contents += "`n$($entry.Key)=$($entry.Value)`n"
    }
}
[IO.File]::WriteAllText($configuration, $contents, [Text.UTF8Encoding]::new($false))
Write-Output 'Local WSL addresses updated; credentials preserved. Restart infrastructure and application processes.'
