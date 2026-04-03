# 启动指定服务的开发环境
# 用法: .\start-service.ps1 [service-name]
# 示例: .\start-service.ps1 gateway
#        .\start-service.ps1 task
#        .\start-service.ps1 all

param(
    [Parameter(Mandatory=$true)]
    [ValidateSet("gateway", "task", "execution", "lab", "user", "dify-admin", "all")]
    [string]$Service
)

$env:SPRING_PROFILES_ACTIVE = "dev"

$serviceMap = @{
    "gateway" = "service-gateway"
    "task" = "service-task"
    "execution" = "service-execution"
    "lab" = "service-lab"
    "user" = "service-user"
    "dify-admin" = "service-dify-admin"
}

Push-Location $PSScriptRoot\..\agent-training-backend

try {
    if ($Service -eq "all") {
        Write-Host "启动所有服务..." -ForegroundColor Green
        foreach ($svc in $serviceMap.Values) {
            Write-Host "正在启动 $svc ..." -ForegroundColor Cyan
            Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$PWD'; `$env:SPRING_PROFILES_ACTIVE='dev'; mvn -f agent-training-service/$svc/pom.xml spring-boot:run"
            Start-Sleep -Seconds 3
        }
    } else {
        $folder = $serviceMap[$Service]
        Write-Host "启动 $folder (profile: dev)..." -ForegroundColor Green
        mvn -f agent-training-service/$folder/pom.xml spring-boot:run
    }
} finally {
    Pop-Location
}
