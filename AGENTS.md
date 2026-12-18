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

## 3. 当前架构落地状态（Phase 1～5 已完成主干重构）

项目已完成向 [architecture.md](./architecture.md) 目标架构的全阶段核心重构：

* **基础设施与安全**：`PostgreSQL + Flyway (V1～V7)`、`ddl-auto: validate`、PostgreSQL 独立测试库（`quest_forge_test`，`test` profile）、有状态 Session + `HttpOnly` Cookie（`QUEST_FORGE_SESSION`）+ Spring Session JDBC（PostgreSQL 持久化 `SPRING_SESSION` / `SPRING_SESSION_ATTRIBUTES`）+ `csrf.spa()`（`XSRF-TOKEN` / `X-XSRF-TOKEN`）、用户状态/权限变更实时踢出活跃会话、`FileStorage`/`LocalFileStorage` 固定目录分片、AES-256-GCM 加密存储 `UserAiCredential`、收窄接口鉴权并由 `ArchitectureConstraintTest` (ArchUnit) 守卫分层与软删除。
* **前后端解耦交付**：已解除前端构建产物打包入后端 `resources/static/` 的强绑定（`backend` 不再托管前端 SPA）；本地开发前端运行在 `http://localhost:5173/ui`，通过 Vite 代理（`/api`、`/swagger-ui`、`/v3/api-docs`）连接后端 `6060`。
* **多阶段流水线与无状态 Worker**：`PaperImportJob` 状态机（`PENDING → PARSING_MD → MD_REVIEW → AI_STRUCTURING → COMPLETED/FAILED`）；默认由 `DeepSeekOcrDocumentParser`（DOCX 经 `doc-worker` `POST /api/v1/convert/docx-to-pdf` 转 PDF → DeepSeek `/v1/tools/ocr` → Java PDFBox 坐标裁图）完成高保真解析（DOCX 亦可通过 `app.parser.provider=doc-worker` 切回本地 Pandoc Worker）；Java 后端 `service/llm/` 基于 `deepseek-flash` + Responses API（`POST /responses`、`json_schema` 与多模态 `input_image`）完成带图整卷结构化拆题与多维标注。
* **新版题库、组卷蓝图与三件套导出**：`QuestionGroup` / `Question` / `PaperItem` 解耦模型、`KnowledgePoint` 多对多与 `CoreCompetencyDict`、三审三校流转、`SpecificationTableService` 蓝图校验与三件套（试卷 `.docx` + 答案评分 `.docx` + 多维细目表 `.xlsx`）导出。
* **旧版兼容提示**：原有 `Paper` / `PaperQuestion` 接口保留做兼容过渡，**新增能力一律基于新版模型开发**，禁止回退使用旧的本地路径回调或向 Python 侧引入 LLM/数据库依赖。

---

## 4. 模块概览与常用命令

| 模块 | 目录 | 端口 | 技术栈 | 当前定位 |
| :--- | :--- | :--- | :--- | :--- |
| **Backend** | `backend/` | **6060** | Spring Boot 4.2.0 / Java 21 / Spring Security 7.2 (Session + HttpOnly Cookie + SPA CSRF) / Spring Session JDBC / JPA / PostgreSQL / Flyway / ArchUnit / PMD | 唯一业务大脑、有状态认证与会话中心（`/api/auth/*`）、LLM 编排中心、细目表引擎、本地文件存储管理 |
| **Frontend** | `frontend/` | **5173**（独立部署/反向代理 `/ui`） | Vue 3 / TypeScript / Vite / Element Plus / TailwindCSS v4 / Pinia / CodeMirror 6 | 独立部署 SPA：Session Cookie + CSRF 认证客户端、新版资源题库、试卷工坊（导入校对 + 细目表组卷与三件套导出）、试卷与系统管理 |
| **Doc Worker** | `doc-worker/` | **6061** | FastAPI / LibreOffice（DOCX→PDF）/ `python-docx` & Chromium（导出） / Pandoc（DOCX 离线回退） | 纯无状态文档 I/O Worker（DOCX 无头固定分页转 PDF；结构化 JSON 导出上海 A4 标准 `.docx`/`.pdf`；保留 DOCX 异步解析回退） |

### 常用开发与验收命令

```bash
# 全栈一键质量门禁（在项目根目录执行）
bash scripts/verify-all.sh

# 本地启动 PostgreSQL 16（在项目根目录执行）
docker compose up -d postgres

# Backend（在 backend/ 目录下执行）
./mvnw spring-boot:run          # 开发启动（端口 6060，需 PostgreSQL 就绪）
./mvnw test pmd:check pmd:cpd-check   # 运行编译告警检查、全量测试（含 ArchUnit）与 PMD/CPD 扫描（需 PostgreSQL 就绪）
./mvnw clean package            # 打包后端独立可执行 JAR（不再构建或打入前端静态产物）

# Frontend（在 frontend/ 目录下执行）
npm install                     # 安装依赖
npm run dev                     # 启动 Vite 开发服务器（http://localhost:5173/ui，代理 /api 等至 6060）
npm run type-check              # vue-tsc 类型检查
npm run lint                    # ESLint 检查与修复
npm run build                   # 类型检查 + 生产构建

# Doc Worker（在 doc-worker/ 目录下执行）
source .venv/bin/activate
uvicorn app.main:app --host 0.0.0.0 --port 6061 --reload
.venv/bin/python -m unittest discover -s tests -v
```

---

## 5. 编码与工程约定

### 5.1 后端（`backend/`）
* **分包纪律**：严格遵循既有按层顶层分包（`config/properties`、`constant`、`controller`、`enums`、`exception`、`model`、`repository`、`security`、`service`、`util`），严禁擅自新增按功能平铺的顶层包。
* **注入与事务**：统一使用 `@Slf4j` 日志、`@RequiredArgsConstructor` 构造器注入与 `@Transactional` 声明式事务；保持 `spring.jpa.open-in-view: false`，严禁依赖 Controller/序列化阶段的懒加载。
* **权限控制**：所有权限码集中定义在 `constant/PermissionCode.java`，业务接口按需挂载 `@PreAuthorize`。除明确标注的认证引导端点（`GET /api/auth/csrf`、`GET /api/auth/session`、`POST /api/auth/login`、`POST /api/auth/logout`、`/error`）外，严禁对业务或内部上传接口配置宽泛的 `permitAll()`。
* **软删除一致性**：基类 `BaseEntity` 包含 `deleted` 字段，实体迁移重构时必须显式配套 `@SQLDelete` 与 `@SQLRestriction("deleted = 0")`，禁止“有字段无过滤”的假软删。
* **数据库变更**：迁入 PostgreSQL 后，所有表结构与索引变更统一通过 **Flyway** 迁移脚本管理，关闭无管控的 `ddl-auto: update`。
* **密钥与凭证**：Session 凭证通过 `HttpOnly` + `SameSite=Lax` Cookie 传输并持久化至 PostgreSQL `SPRING_SESSION`；用户级 AI API Key（`UserAiCredential`）必须经 AES-256-GCM 加密落盘，且永不透传出 Java 后端。

### 5.2 前端（`frontend/`）
* **自动生成类型文件**：`frontend/types/auto-imports.d.ts` 与 `frontend/types/components.d.ts` 由 Vite 插件自动生成，**禁止手动编辑**。
* **API 与枚举对齐**：请求统一走 `src/utils/request.ts`，业务枚举与接口契约须与后端及 [docs/domain-standards.md](./docs/domain-standards.md) 保持一致。
* **前端视觉与交互红线**：
  * **克制纸面风**：整体采用纯白纸面 + 冷灰中性底色；静态属性标签统一使用低噪中性灰，彩色视觉资源仅留给可交互主动作（主按钮、勾选态、关键告警），禁止在卡片中堆叠多色“彩虹标签”。
  * **去冗余与去套娃**：工具业务页默认不堆砌大号营销标题、副标题和装饰性提示栏；弹窗与卡片内部用留白和极细分割线分区，禁止多层圆角矩形“盒中盒”嵌套；未落地的后端预留能力（如审核流转状态、占位枚举）严禁在界面暴露。
  * **对齐与自然用语**：同排搜索框、下拉框与按钮须保持严格等高（如 `38px`）；双栏宽度、页边距与空态高度须与既有主页面对齐；界面文案面向一线教师，使用自然口语（如“所属大题”“移出试卷”“自组试卷”），避免生硬工程术语。

### 5.3 文档 Worker（`doc-worker/`）
* **严格无状态**：严禁在模块级单例或全局对象上保存任务级可变状态（如临时图片目录路径），避免并发解析产生目录覆盖竞态。
* **零业务耦合**：不直连数据库、不维护领域枚举映射、不接收或读取任何 LLM API Key、不主动调用大模型；所有输入输出均通过受控的 HTTP 文件流 / ZIP 结果包与 `X-Internal-Token` 校验完成。

---

## 6. AI 协作与交付审查协议

除单文件微小修复外，所有中大型需求设计、架构调整与代码交付须遵循以下两段式审查协议，避免过度设计与事后大面积返工：

### 6.1 动工前 4 项确认
在编写正式业务代码前，先提供极简方案摘要，待用户逐项确认后再执行（多阶段大改动须逐阶段停顿验收，禁止跨多阶段无闸门推进）：
1. **数据库与字段变更**：列出新增/修改的表、列、约束及存量历史数据影响，避免新增与既有字段语义重叠的冗余列或无必要独立表。
2. **API 契约与耗时边界**：明确路径、权限角色与数据归属范围；耗时可能超过 5 秒的动作（LLM/OCR/转换/导出）必须采用异步任务或流式返回，禁止同步阻塞。
3. **前端界面变化**：说明新增/移除的可见元素及对标的既有页面风格，严格遵守 5.2 节前端视觉红线。
4. **本期明确不做**（Non-Goals）：主动列出可裁剪的过度设计项，防止夹带当下不需要的开关、模板或状态入口。

### 6.2 提交前 3 分钟必审导览
代码完成并跑通对应质量门禁后，提交前须主动向用户提供精简 Review 导览：
1. **改动目录总览**：按后端 / 前端 / 数据库迁移 / Doc Worker 分组，明确标出是否有新增包或跨模块影响。
2. **高风险必审锚点**：直接列出本次涉及 `db/migration/V*.sql`、实体定义、鉴权边界（`SecurityConfig` / `@PreAuthorize`）、外部调用超时、并发与文件路径安全的文件及行号链接。
3. **测试覆盖摘要**：列出新增或更新的测试方法名，说明覆盖了哪些异常、越权（401/403）或核心边界场景，不只汇报“测试全绿”。
4. **原子提交建议**：改动跨越多个独立职责或文件较多时，给出按功能域拆分的 Commit 建议；涉及前端页面改动须确认布局与控制台无异常。
