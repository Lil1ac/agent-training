# 本地启动入口。所有服务共用相同的配置读取与凭据隔离逻辑。
param(
    [Parameter(Mandatory=$true)]
    [ValidateSet("gateway", "task", "execution", "lab", "user", "resource", "all")]
    [string]$Service
)
$env:SPRING_PROFILES_ACTIVE = "dev"
$launcher = Join-Path $PSScriptRoot 'run-with-env.ps1'
if ($Service -ne 'all') {
    & $launcher -Service "service-$Service"
    exit $LASTEXITCODE
}

foreach ($name in 'user', 'resource', 'execution', 'task', 'lab', 'gateway') {
    $process = Start-Process -WindowStyle Hidden -FilePath powershell -ArgumentList @(
        '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', ('"{0}"' -f $launcher), '-Service', "service-$name"
    ) -PassThru
    Write-Host "service-$name (PID $($process.Id))"
}
