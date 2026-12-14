@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

echo ==================================================
echo   Quest Forge（试题熔炉）一键备份数据
echo ==================================================
echo.

docker info >nul 2>&1
if errorlevel 1 (
    echo [错误] 未检测到正在运行的 Docker Desktop，请先启动服务后再执行备份。
    echo.
    pause
    exit /b 1
)

set "DB_NAME=quest_forge"
set "DB_USERNAME=quest_forge"
if exist ".env" (
    for /f "usebackq tokens=1,* delims==" %%A in (".env") do (
        if /i "%%A"=="DB_NAME" set "DB_NAME=%%B"
        if /i "%%A"=="DB_USERNAME" set "DB_USERNAME=%%B"
    )
)

for /f %%I in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd_HHmmss"') do set "TS=%%I"
set "BACKUP_DIR=backups\%TS%"
mkdir "%BACKUP_DIR%"

echo [1/3] 正在导出 PostgreSQL 数据库到 %BACKUP_DIR%\quest_forge.sql ...
docker compose exec -T postgres pg_dump -U %DB_USERNAME% -d %DB_NAME% > "%BACKUP_DIR%\quest_forge.sql"
if errorlevel 1 (
    echo [错误] 数据库导出失败，请确认已通过「启动.bat」启动服务。
    pause
    exit /b 1
)

echo [2/3] 正在备份上传的试卷与图片文件...
if exist "data\files" (
    xcopy /E /I /Q /Y "data\files" "%BACKUP_DIR%\files" >nul
)

echo [3/3] 正在备份本机密钥配置 .env ...
if exist ".env" (
    copy /Y ".env" "%BACKUP_DIR%\.env" >nul
)

echo.
echo [完成] 备份已保存到: %CD%\%BACKUP_DIR%
echo 提示：可将此文件夹拷至 U 盘或网盘留存，换电脑时可完整恢复。
echo.
pause
