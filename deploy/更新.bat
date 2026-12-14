@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

echo ==================================================
echo   Quest Forge（试题熔炉）一键更新（保留全部数据）
echo ==================================================
echo.

docker info >nul 2>&1
if errorlevel 1 (
    echo [错误] 未检测到正在运行的 Docker Desktop，请先启动 Docker Desktop。
    echo.
    pause
    exit /b 1
)

if not exist ".env" (
    echo [提示] 未找到 .env 配置文件，请先双击「启动.bat」完成首次初始化。
    echo.
    pause
    exit /b 1
)

echo [1/3] 正在拉取最新镜像...
docker compose pull
if errorlevel 1 (
    echo.
    echo [错误] 拉取最新镜像失败，请检查网络连接后重试。
    pause
    exit /b 1
)

echo.
echo [2/3] 正在平滑重启容器（数据库与试卷文件保持不变）...
docker compose up -d
if errorlevel 1 (
    echo.
    echo [错误] 容器重建失败，请检查上方报错信息。
    pause
    exit /b 1
)

echo.
echo [3/3] 正在清理旧版本悬空镜像以释放磁盘空间...
docker image prune -f >nul 2>&1

echo.
echo [完成] Quest Forge 已更新至最新版本！
echo 后端启动后会自动执行数据库增量迁移，稍等片刻刷新浏览器即可使用。
echo.
pause
