# 从项目根目录加载 .env 再启动指定 Spring Boot 服务（解决 Maven 不读 .env 的问题）
# 用法 .\scripts\run-with-env.ps1 -Service service-resource
param(
    [ValidateSet("service-gateway", "service-task", "service-execution", "service-lab", "service-user", "service-resource")]
    [string]$Service = "service-resource"
)

$RootDir = Split-Path -Parent $PSScriptRoot
$EnvFile = Join-Path $RootDir ".env"

if (-not (Test-Path $EnvFile)) {
    Write-Host "未找到 .env，请从 .env.example 复制并填写：Copy-Item .env.example .env"
    exit 1
}

$saved = @{}
try {
    Get-Content $EnvFile -Encoding UTF8 | ForEach-Object {
        $line = $_.Trim()
        if ($line -match '^\s*#' -or [string]::IsNullOrWhiteSpace($line)) { return }
        $idx = $line.IndexOf('=')
        if ($idx -le 0) { return }
        $key = $line.Substring(0, $idx).Trim()
        # 分支共用根配置，只读取平台服务实际使用的变量。
        if ($key -notmatch '^(SPRING|GATEWAY|SERVER|NACOS|JWT|SERVICE|INTERNAL|LAB|TASK|USER|WORKFLOW|ECNU|REDIS|RABBITMQ|MANAGEMENT)_') { return }
        $value = $line.Substring($idx + 1).Trim()
        $value = ($value -split '#', 2)[0].Trim()
        if ($key -match '^ECNU_' -and $value -match '^([''"])(.*)\1$') { $value = $Matches[2] }
        if (-not $saved.ContainsKey($key)) {
            $saved[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        }
        [Environment]::SetEnvironmentVariable($key, $value, 'Process')
    }

    # 同时筛选父进程和根配置提供的能力凭据。执行服务令牌不提供给任一 Java 进程。
    foreach ($item in Get-ChildItem Env:) {
        $key = $item.Name
        if ($key -match '^RUNNER_' -or
            ($key -match '^ECNU_' -and $Service -ne 'service-resource') -or
            ($key -match '^TASK_AI_' -and $Service -ne 'service-task') -or
            ($Service -ne 'service-lab' -and $key -match '^WORKFLOW_(SANDBOX|MCP)_') -or
            ($Service -ne 'service-resource' -and $key -match '^WORKFLOW_(MODEL|EMBEDDING|DOCUMENTS|RERANK|STORAGE)_')) {
            if (-not $saved.ContainsKey($key)) { $saved[$key] = $item.Value }
            [Environment]::SetEnvironmentVariable($key, $null, 'Process')
        }
    }

    Push-Location (Join-Path $RootDir 'agent-training-backend')
    try {
        & mvn -f "agent-training-service\$Service\pom.xml" spring-boot:run
    } finally {
        Pop-Location
    }
} finally {
    # 退出后还原调用方的环境，避免同一个终端下一次启动继承当前服务配置。
    foreach ($key in $saved.Keys) {
        [Environment]::SetEnvironmentVariable($key, $saved[$key], 'Process')
    }
}
