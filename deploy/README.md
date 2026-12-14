# Quest Forge 本地一键使用指南（Windows）

本目录用于在一台普通 Windows 电脑上通过 Docker Desktop 一键运行 Quest Forge，所有数据库与试卷文件均保存在本机，不会上传到任何第三方服务器。

## 准备工作（仅首次需要）

1. 安装 [Docker Desktop for Windows](https://www.docker.com/products/docker-desktop/) 并打开运行（任务栏右下角出现小鲸鱼图标且处于 Running 状态）。
2. **建议把 Docker 虚拟磁盘改到 D 盘，避免占用 C 盘空间**（约 2 GB 镜像 + 数据库均存放于此）：
   - 打开 Docker Desktop → 点击右上角齿轮 **Settings** → **Resources** → **Advanced**
   - 找到 **Disk image location** → 点 **Browse** 选择 **`D:\DockerData`** → 点击 **Apply & restart**
3. 将整个 `deploy` 文件夹复制到 D 盘固定位置（例如 `D:\QuestForge`，**建议路径中不要包含中文或空格**）；后续上传的试卷原件、图片和备份均保存在此目录下。

## 日常使用

- **首次启动 / 平时开机启动**：双击 **`启动.bat`**
  - 首次运行会自动生成一份包含本机专属随机密钥的 `.env` 文件，并从 GitHub 拉取程序镜像（首次拉取约 2 GB，需要几分钟，请耐心等待）。
  - 启动完成后会自动打开浏览器进入 `http://localhost:8080/ui`。
  - 登录后点击右上角个人中心，填入你自己的 DeepSeek API Key 即可开始使用导入拆题与 AI 命题助手。
- **获取新版更新**：双击 **`更新.bat`**
  - 会自动拉取最新程序镜像并重启容器，**原有题库、试卷、图片和 API Key 会完整保留**。
- **平时不用时关闭**：双击 **`停止.bat`**
  - 仅暂停后台容器释放内存，不会删除任何数据。
- **定期备份数据**：双击 **`备份数据.bat`**
  - 会在当前目录生成 `backups\日期时间\` 文件夹，内含数据库导出文件 `quest_forge.sql`、上传的试卷图片 `files\` 以及 `.env` 密钥文件，可定期拷一份到网盘或 U 盘。

## 注意事项

- 请勿随意修改或删除 `.env` 中的 `APP_CRYPTO_SECRET`，否则数据库中已保存的 DeepSeek API Key 需要重新填写。
- 如需彻底停止并保留数据，请使用 `停止.bat`（或 `docker compose stop`），**切勿执行 `docker compose down -v`**，`-v` 参数会清空数据库卷。
- 默认仅允许本机（`127.0.0.1`）访问，局域网内其他电脑无法连接，可放心在本机使用。
