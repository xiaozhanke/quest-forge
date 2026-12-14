<p align="center">
  <img src="./frontend/src/assets/images/logo.png" alt="Quest Forge Logo" width="72" />
</p>

<h1 align="center">Quest Forge（试题熔炉）</h1>

<p align="center">
  面向中学教研与教师的试题数字化解析、多维标注与细目表驱动组卷系统。
</p>

---

Quest Forge 针对日常整理 Word/PDF 试卷、手动拆题录库和按考试规格编制多维细目表的重复工作，将原始试卷导入、Markdown 人工校对、AI 结构化拆题、题库管理、细目表组卷以及规范排版导出串成一条完整链路，重点适配上海市高中合格考/等级考中常见的“真实情境综合大题 + 多题型混排”场景。

## 核心能力

- **高保真导入与人工校对**：DOCX 经无头 LibreOffice 固定分页转 PDF 后直连 DeepSeek OCR，Java 侧通过 PDFBox 按版面坐标自动裁切插图并落盘；解析稿先进入 CodeMirror Markdown 编辑器人工复核，再执行拆题入库。
- **多模态整卷拆题与标注**：后端基于 DeepSeek Responses API 携带插图对整卷执行结构化拆题，支持情境题组与子小题解耦，自动结合知识点树与学科核心素养词表生成多维预标注。
- **母题题库与试卷管理**：按学科、知识点树、题型、难度、认知水平与核心素养多维检索，支持在线编辑、公式与表格渲染及试卷关联管理。
- **细目表驱动组卷与 AI 命题助手**：在组卷画布中按考试蓝图实时统计总分、难度梯度、预估难度值与素养覆盖度；内置基于 SSE 的 AI 命题助手，支持在画布上以写时复制（Copy-on-Write）方式审查并采纳改题/命题提案。
- **标准三件套导出**：一键生成符合上海 A4 排版规范的试卷与参考答案（`.docx` / 无头 Chromium + 离线 KaTeX 渲染的 `.pdf`）以及多维细目表（`.xlsx`）。

## 项目结构

采用前后端分离 + 无状态文档 Worker 的三进程架构，所有业务逻辑、权限会话与大模型编排集中在 Java 后端：

| 目录 | 默认端口 | 技术栈 | 职责 |
| :--- | :--- | :--- | :--- |
| `backend/` | `6060` | Java 21 / Spring Boot 4.2 / Spring Security 7.2 / PostgreSQL 16 / Flyway | 业务核心、Session Cookie + CSRF 认证、LLM 编排、细目表校验、文件存储 |
| `frontend/` | `5173` | Vue 3 / TypeScript / Vite / Element Plus / TailwindCSS v4 / Pinia | 独立部署 SPA（开发路径 `/ui`，代理 `/api` 至后端） |
| `doc-worker/` | `6061` | Python 3.12 / FastAPI / `python-docx` / LibreOffice / Chromium | 纯无状态文档 I/O Worker（DOCX 转 PDF、Word/PDF 排版导出） |

其余目录：`deploy/` 为 Docker 一键部署包与 Windows 快捷脚本，`docker/postgres/` 为本地数据库初始化脚本，`docs/` 存放领域标准，`scripts/` 为质量门禁脚本。

## Docker 一键运行

如果只想直接运行（无需在本机安装 Java、Node、Python、LibreOffice 和 Chromium），安装 Docker Desktop 后直接使用 [deploy/](./deploy/) 目录即可一键启动，镜像由 GitHub Actions 自动构建发布至 GHCR（支持 `linux/amd64` 与 `linux/arm64`）：

- Windows 用户：复制 `deploy/` 目录后直接双击 `启动.bat`（自动生成本机随机密钥、启动容器并打开 `http://localhost:8080/ui`）；后续升级双击 `更新.bat`，数据库与上传文件均持久化保留。详细步骤见 [deploy/README.md](./deploy/README.md)。
- macOS / Linux 用户：在 `deploy/` 目录下复制 `.env.example` 为 `.env` 并修改密钥后执行 `docker compose up -d`。

## 本地开发启动

### 环境要求

- **必需**：Java 21、Node.js `^20.19.0 || >=22.12.0`、Python `3.12+`、Docker（或本地 PostgreSQL 16+）
- **按需（供 `doc-worker` 调用）**：
  - LibreOffice：上传 `.docx` 试卷转 PDF 时需要
  - Chrome / Chromium：导出排版 `.pdf` 试卷时需要
  - Pandoc：仅在将 `APP_PARSER_PROVIDER` 切回 `doc-worker` 离线解析 `.docx` 时需要

### 1. 启动数据库

```bash
docker compose up -d postgres
```

默认初始化 `quest_forge`（开发库）与 `quest_forge_test`（测试库），表结构与基础字典数据在后端启动时由 Flyway 自动迁移。

### 2. 启动 Doc Worker（端口 6061）

```bash
cd doc-worker
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 6061 --reload
```

### 3. 启动后端（端口 6060）

```bash
cd backend
./mvnw spring-boot:run
```

接口文档地址：`http://localhost:6060/swagger-ui/index.html`

### 4. 启动前端（端口 5173）

```bash
cd frontend
npm install
npm run dev
```

浏览器访问 `http://localhost:5173/ui`。登录后在个人设置中配置 DeepSeek API Key（后端使用 AES-256-GCM 加密存储，不向前端或 Worker 透传），即可使用 OCR 导入、多模态拆题与 AI 命题助手。

## 关键环境变量

本地开发使用默认配置即可直接运行；部署到生产环境（`--spring.profiles.active=pro`）时建议覆盖以下配置：

| 变量名 | 适用模块 | 说明 |
| :--- | :--- | :--- |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `backend` | PostgreSQL 连接信息（开发默认库名 `quest_forge`） |
| `APP_CRYPTO_SECRET` | `backend` | 用户 AI API Key 的 AES-256-GCM 加密主密钥，生产环境务必替换 |
| `DOC_WORKER_URL` | `backend` | Doc Worker 地址（默认 `http://localhost:6061`） |
| `DOC_WORKER_INTERNAL_TOKEN` / `INTERNAL_TOKEN` | `backend` / `doc-worker` | 两端内部通信共享密钥，需保持一致 |
| `STORAGE_LOCAL_DIR` | `backend` | 上传试卷与裁切图片的本地存储根目录（默认 `./files`） |
| `SESSION_COOKIE_SECURE` | `backend` | 生产配置下会话 Cookie 的 `Secure` 标志（默认 `true`，纯本地 `http://localhost` 时设为 `false`） |
| `DEEPSEEK_BASE_URL` / `DEEPSEEK_MODEL` | `backend` | 模型接口地址与默认模型（默认 `https://api.deepseek.com` / `deepseek-flash`） |

## 验证与质量门禁

在项目根目录执行全栈门禁脚本，依次运行后端测试（含 ArchUnit 与 PMD/CPD）、前端类型检查与构建、Doc Worker AST 守卫与单元测试：

```bash
bash scripts/verify-all.sh
```

## 相关文档

- [系统架构设计](./architecture.md)：服务边界、导入状态机、数据模型与安全设计
- [领域标准与命题规范](./docs/domain-standards.md)：上海中学考试规格、题型定义、多维细目表维度与 A4 排版标准

## 开源协议

本项目采用 [GNU Affero General Public License v3.0 (AGPL-3.0)](./LICENSE) 协议开源。
