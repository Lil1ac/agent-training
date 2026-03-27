# 将 nacos/shared-config.yaml 发布到 Nacos 配置中心
# 用法: .\scripts\init-nacos-config.ps1 [-NacosServer http://127.0.0.1:8848]

param(
    [string]$NacosServer = "http://127.0.0.1:8848"
)

$configFile = Join-Path $PSScriptRoot "..\nacos\shared-config.yaml"
if (-not (Test-Path $configFile)) {
    Write-Error "找不到 $configFile"
    exit 1
}

$content = Get-Content -Raw $configFile

$body = @{
    dataId  = "shared-config.yaml"
    group   = "DEFAULT_GROUP"
    type    = "yaml"
    content = $content
}

try {
    $resp = Invoke-RestMethod -Uri "$NacosServer/nacos/v1/cs/configs" -Method Post -Body $body
    if ($resp -eq "true" -or $resp -eq $true) {
        Write-Host "shared-config.yaml 已发布到 Nacos ($NacosServer)" -ForegroundColor Green
    } else {
        Write-Warning "Nacos 返回: $resp"
    }
} catch {
    Write-Error "发布失败: $_"
    exit 1
}
