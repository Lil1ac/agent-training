# 从项目根目录加载 .env 再启动指定 Spring Boot 服务（解决 Maven 不读 .env 的问题）
# 用法：.\scripts\run-with-env.ps1 -Service service-dify-admin
param(
    [string]$Service = "service-dify-admin"
)

$RootDir = Split-Path -Parent $PSScriptRoot
$EnvFile = Join-Path $RootDir ".env"

if (-not (Test-Path $EnvFile)) {
    Write-Host "未找到 .env，请从 .env.example 复制并填写：Copy-Item .env.example .env"
    exit 1
}

Get-Content $EnvFile -Encoding UTF8 | ForEach-Object {
    $line = $_.Trim()
    if ($line -match '^\s*#' -or [string]::IsNullOrWhiteSpace($line)) { return }
    $idx = $line.IndexOf('=')
    if ($idx -le 0) { return }
    $key = $line.Substring(0, $idx).Trim()
    $value = $line.Substring($idx + 1).Trim()
    if ($value -match '^([^#]+)') { $value = $Matches[1].Trim() }
    [Environment]::SetEnvironmentVariable($key, $value, 'Process')
}

Set-Location (Join-Path $RootDir "agent-training-backend")
& mvn -f "agent-training-service\$Service\pom.xml" spring-boot:run
