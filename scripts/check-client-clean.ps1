# 把前端放进单独目录验证干净安装；可对照工作目录、依赖安装和构建命令看项目是否依赖本机已有文件。
$ErrorActionPreference = 'Stop'
$repository = Split-Path $PSScriptRoot -Parent
$target = Join-Path $repository ('.local/client-clean-' + [guid]::NewGuid().ToString('N').Substring(0, 10))
New-Item -ItemType Directory -Path $target | Out-Null
foreach ($name in @('package.json', 'package-lock.json', 'index.html', 'vite.config.js', 'src', 'public')) {
    $source = Join-Path $repository ('client/' + $name)
    if (Test-Path -LiteralPath $source) { Copy-Item -LiteralPath $source -Destination $target -Recurse }
}
$previousNodeOptions = $env:NODE_OPTIONS
try {
    $env:NODE_OPTIONS = '--max-old-space-size=256'
    Push-Location $target
    & npm ci --prefer-offline --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw 'Clean frontend install failed' }
    & node --test --test-concurrency=1 'src/*.test.js'
    if ($LASTEXITCODE -ne 0) { throw 'Clean frontend tests failed' }
    & npm run build
    if ($LASTEXITCODE -ne 0) { throw 'Clean frontend build failed' }
    Write-Output "PASS clean frontend install, serial tests and production build: $target"
} finally {
    Pop-Location
    $env:NODE_OPTIONS = $previousNodeOptions
}
