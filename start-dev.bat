@echo off
chcp 65001 >nul
echo ==========================================
echo Agent Training Platform - 开发环境启动工具
echo ==========================================
echo.
echo 可用服务:
echo   1. gateway    (网关 8080)
echo   2. task       (任务服务 8081)
echo   3. execution  (执行服务 8083)
echo   4. lab        (实验室服务 8084)
echo   5. user       (用户服务 8086)
echo   6. dify-admin (Dify管理服务 8088)
echo   7. all        (启动所有服务)
echo.
set /p choice="请输入服务名 (如: gateway): "

powershell -ExecutionPolicy Bypass -File scripts\start-service.ps1 %choice%

pause
