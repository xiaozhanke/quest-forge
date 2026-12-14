@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

echo ==================================================
echo   Quest Forge（试题熔炉）一键启动
echo ==================================================
echo.

docker info >nul 2>&1
if errorlevel 1 (
    echo [错误] 未检测到正在运行的 Docker Desktop。
    echo 请先打开 Docker Desktop 并等待左下角变为 Running，再重新双击本脚本。
    echo.
    pause
    exit /b 1
)

if not exist "data\files" (
    mkdir "data\files"
)

if not exist ".env" (
    echo [首次运行] 正在自动生成本机专属密钥配置文件 .env ...
    powershell -NoProfile -Command "$c = Get-Content -Raw -Encoding UTF8 '.env.example'; function GenKey($n){ -join ((48..57 + 65..90 + 97..122) | Get-Random -Count $n | ForEach-Object {[char]$_}) }; $c = $c -replace 'CHANGE_ME_DB_PASSWORD', (GenKey 24); $c = $c -replace 'CHANGE_ME_CRYPTO_SECRET', (GenKey 40); $c = $c -replace 'CHANGE_ME_INTERNAL_TOKEN', (GenKey 32); [System.IO.File]::WriteAllText((Join-Path (Get-Location) '.env'), $c, (New-Object System.Text.UTF8Encoding($false)))"
    if errorlevel 1 (
        echo [错误] 自动生成 .env 失败，请手动复制 .env.example 为 .env 并修改其中密钥。
        pause
        exit /b 1
    )
    echo [完成] 已生成 .env（请妥善保留，后续升级切勿删除或覆盖）。
    echo.
)

echo [1/2] 正在启动服务容器（首次运行需拉取镜像，请耐心等待）...
docker compose up -d
if errorlevel 1 (
    echo.
    echo [错误] 启动失败，请检查上方报错信息或确认网络可访问 ghcr.io。
    pause
    exit /b 1
)

echo.
echo [2/2] 服务已启动！正在读取端口并打开浏览器...
set "APP_PORT=8080"
for /f "usebackq tokens=1,* delims==" %%A in (".env") do (
    if /i "%%A"=="APP_PORT" set "APP_PORT=%%B"
)

echo 访问地址: http://localhost:%APP_PORT%/ui
echo 提示：首次启动后端迁移数据库可能需要等待 15~30 秒，如页面暂未打开请稍后刷新。
start "" "http://localhost:%APP_PORT%/ui"
echo.
pause
