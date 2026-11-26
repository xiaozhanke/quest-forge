# AGENTS.md

本文件为所有 AI 编程助手（Antigravity、Codex、Cursor、Copilot 等）提供 Quest Forge（试题熔炉）项目的统一协作规范与工程约束。

---

## 1. 核心语言要求（最高优先级）

* **强制简体中文**：所有与用户的对话回复、**思路过程（Thought Process）**、生成代码中的注释、文档说明以及 Git 提交信息，**必须严格使用简体中文**。

---

## 2. 权威文档导航

在进行任何领域建模、接口设计、Prompt 编写或业务开发前，请先查阅以下两份单一事实来源文档：

* **系统架构与演进路线**：[architecture.md](./architecture.md) — 定义新版服务边界、5 阶段业务流水线、PostgreSQL 领域模型、跨服务 HTTP 文件流/ZIP 协议、安全架构及 Phase 1～5 重构路线图。
* **领域标准与专有名词**：[docs/domain-standards.md](./docs/domain-standards.md) — 沉淀上海市中小学（重点为高中合格考/等级考）命题规范、题型定义、多维细目表维度、A4 排版标准及中英文代码命名对照表。

---

## 3. 当前演进阶段声明（重要：防幻觉边界）

本项目当前正处于**从旧版原型向新版目标架构分阶段重构**的过渡期：

* **旧版代码现状**：当前仓库中的实际运行代码仍为 `H2 文件库 + Caffeine 缓存`、`PaperQuestion` 单表强绑定 `paper_id`、Python `ai-service` 直接调用 DeepSeek 并通过本机绝对路径与 `/api/webhook/**` 回调 Java 后端、以及启动随机生成 RSA 密钥。
* **新版目标架构**：`PostgreSQL + Flyway`、`QuestionGroup` / `Question` / `PaperItem` 解耦模型、`PaperImportJob` 多阶段状态机（含工坊 Markdown 校对）、Java 后端统一承担 LLM 编排与多维标注、`ai-service` 降级为纯无状态文档转换/排版 Worker（HTTP 文件流上传 + ZIP 结果包回传）、RSA 密钥持久化到外部文件。
* **协作原则**：
  1. **区分现状与目标**：修改代码前必须先核对当前代码仓库中已落地的 Phase，**严禁把 `architecture.md` 中的目标表结构或接口当作已经存在的代码来直接引用**。
  2. **拒绝在旧架构上继续堆补丁**：新增能力一律按 [architecture.md](./architecture.md) 的目标边界设计，禁止继续往 Python 侧新增业务枚举、数据库访问或 LLM 逻辑。

---

## 4. 模块概览与常用命令

| 模块 | 目录 | 端口 | 技术栈 | 目标定位 |
| :--- | :--- | :--- | :--- | :--- |
| **Backend** | `backend/` | **6060** | Spring Boot 3.5.9 / Java 21 / Spring Security OAuth2 / JPA / PostgreSQL（目标） | 唯一业务大脑、认证中心、LLM 编排中心、本地文件存储管理 |
| **Frontend** | `frontend/` | **5173**（dev，打包挂载 `/ui`） | Vue 3 / TypeScript / Vite / Element Plus / TailwindCSS v4 / Pinia / CodeMirror 6 | 试题库、试卷工坊（Markdown 校对与多维细目表组卷）、试卷与系统管理 |
| **Doc Worker** | `ai-service/` | **6061** | FastAPI / MinerU（PDF）/ Pandoc & python-docx（DOCX） | 纯无状态文档 I/O Worker（文档转 Markdown+图片 ZIP；结构化 JSON 导出标准 Word/PDF） |

### 常用开发命令

```bash
# Backend（在 backend/ 目录下执行）
./mvnw spring-boot:run          # 开发启动（端口 6060）
./mvnw test                     # 运行后端单元测试
./mvnw clean package            # 构建前端 dist/ 并拷贝至 static/ 后打包

# Frontend（在 frontend/ 目录下执行）
npm install                     # 安装依赖
npm run dev                     # 启动 Vite 开发服务器（http://localhost:5173/ui）
npm run type-check              # vue-tsc 类型检查
npm run lint                    # ESLint 检查与修复
npm run build                   # 类型检查 + 生产构建

# Doc Worker / AI Service（在 ai-service/ 目录下执行）
source .venv/bin/activate
uvicorn app.main:app --host 0.0.0.0 --port 6061 --reload
```

---

## 5. 编码与工程约定

### 5.1 后端（`backend/`）
* **注入与事务**：统一使用 `@Slf4j` 日志、`@RequiredArgsConstructor` 构造器注入与 `@Transactional` 声明式事务；保持 `spring.jpa.open-in-view: false`，严禁依赖 Controller/序列化阶段的懒加载。
* **权限控制**：所有权限码集中定义在 `constant/PermissionCode.java`，业务接口按需挂载 `@PreAuthorize`。除明确标注的登录/OIDC/静态资源端点外，严禁对业务或内部上传接口配置宽泛的 `permitAll()`。
* **软删除一致性**：基类 `BaseEntity` 包含 `deleted` 字段，实体迁移重构时必须显式配套 `@SQLDelete` 与 `@SQLRestriction("deleted = 0")`，禁止“有字段无过滤”的假软删。
* **数据库变更**：迁入 PostgreSQL 后，所有表结构与索引变更统一通过 **Flyway** 迁移脚本管理，关闭无管控的 `ddl-auto: update`。
* **密钥与凭证**：JWT RSA 密钥对持久化至外部 PEM/KeyStore 文件；用户级 AI API Key（`UserAiCredential`）必须加密落盘，且永不透传出 Java 后端。

### 5.2 前端（`frontend/`）
* **自动生成类型文件**：`frontend/types/auto-imports.d.ts` 与 `frontend/types/components.d.ts` 由 Vite 插件自动生成，**禁止手动编辑**。
* **API 与枚举对齐**：请求统一走 `src/utils/request.ts`，业务枚举与接口契约须与后端及 [docs/domain-standards.md](./docs/domain-standards.md) 保持一致。

### 5.3 文档 Worker（`ai-service/`）
* **严格无状态**：严禁在模块级单例或全局对象上保存任务级可变状态（如临时图片目录路径），避免并发解析产生目录覆盖竞态。
* **零业务耦合**：不直连数据库、不维护领域枚举映射、不接收或读取任何 LLM API Key、不主动调用大模型；所有输入输出均通过受控的 HTTP 文件流 / ZIP 结果包与 `X-Internal-Token` 校验完成。
