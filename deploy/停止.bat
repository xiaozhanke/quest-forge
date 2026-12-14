@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

echo ==================================================
echo   Quest Forge（试题熔炉）停止服务（数据完整保留）
echo ==================================================
echo.

docker info >nul 2>&1
if errorlevel 1 (
    echo [提示] Docker Desktop 未运行，无需停止。
    echo.
    pause
    exit /b 0
)

docker compose stop
if errorlevel 1 (
    echo [错误] 停止服务失败，请检查上方输出。
    pause
    exit /b 1
)

echo.
echo [完成] 所有容器已停止，数据库与试卷文件均完整保留。
echo 下次使用时直接双击「启动.bat」即可。
echo.
pause
