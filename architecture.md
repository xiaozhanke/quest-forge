# Quest Forge（试题熔炉）- 系统架构设计文档

> 本文档为 Quest Forge 新一代目标系统架构蓝图。所有领域概念、上海中学考试规格、多维细目表维度及排版交付标准，均以 [docs/domain-standards.md](./docs/domain-standards.md) 为准。

---

## 1. 概述与架构设计原则

Quest Forge（试题熔炉）是一套面向中学教研与教师群体的**试题数字化解析、多维智能标注与细目表驱动组卷系统**，重点深耕**上海市普通高中学业水平考试**（合格考 / 等级考）中常见的“真实情境综合大题 + 多题型混排”场景，同时兼容语、数、英等常规分题型试卷。

为彻底解决初代架构中“前后端/AI 职责割裂、本地路径强耦合、一步黑盒解析不可校对、试卷与母题单表耦合无法复用”等问题，新版架构遵循以下 **5 项核心原则**：

1. **单一业务与 LLM 编排大脑**：Java 后端（Spring Boot）是唯一的业务、领域模型、状态机与 LLM 编排中心；所有大模型调用、知识点树匹配与多维标注都在 Java 侧完成。
2. **纯无状态文档 Worker**：Python 服务（`doc-worker/`）剥离所有业务逻辑、重型本地 OCR（已移除 MinerU）与 LLM 调用，收敛为纯粹、无状态的文档格式转换与排版引擎（LibreOffice / `python-docx` / Chromium / Pandoc）。
3. **人机协同的多阶段流水线**：将“原文件解析”与“AI 结构化拆题标注”解耦，把**试卷工坊 Markdown 人工校对**作为一等环节引入主链路，保证后续题库入库质量。
4. **PostgreSQL 单库极简基础设施**：利用 PostgreSQL 关系约束、`JSONB`、递归 CTE 与全文检索能力同时承载结构化与半结构化数据，不引入 MongoDB；跨服务文件交互采用 HTTP 文件流与 ZIP 包，不引入 MinIO 等额外对象存储中间件。
5. **安全边界收敛与可运维性**：采用有状态 Session + `HttpOnly` Cookie + Spring Session JDBC + `csrf.spa()` 统一安全架构，收窄内部接口暴露面，用 Flyway 管理数据库演进。

---

## 2. 系统总体架构与服务边界

系统采用“**前后端分离单体大脑 + 无状态文档 Worker**”的轻量双进程架构：

```mermaid
flowchart TB
    User["教师 / 教研员浏览器"] -->|"HTTPS / Cookie Session + CSRF / REST & SSE"| FE["Frontend (Vue 3 + CodeMirror 6 + Element Plus)"]
    FE -->|"REST API (/api/**) & SSE 进度流"| BE["Backend 业务大脑 (Spring Boot 4.2 + Java 21)"]

    subgraph BackendCore["Backend 核心职责"]
        Auth["认证与会话中心 (Session + HttpOnly Cookie + Spring Session JDBC)"]
        Job["导入状态机 (PaperImportJob)"]
        LLM["LLM 编排引擎 (DeepSeek / OpenAI 兼容)"]
        Domain["题库与组卷领域服务 (母题 / 题组 / 细目表)"]
        Storage["FileStorage 抽象 (LocalFileStorage)"]
    end

    BE --- BackendCore
    BE -->|"JDBC / JPA / Flyway"| PG[("PostgreSQL 16+")]
    BE -->|"本地缓存"| Cache[("Caffeine Cache")]
    BE -->|"读写本地文件"| Disk[("固定本地存储目录")]
    LLM -->|"HTTPS (用户级加密凭证解密后直连)"| DeepSeek["DeepSeek / LLM API"]

    BE -->|"HTTP 文件流上传 + ZIP 拉取 (X-Internal-Token)"| Worker["Doc Worker (精简版 Python FastAPI)"]

    subgraph WorkerCore["Doc Worker 纯无状态职责"]
        LibreOffice["LibreOffice (DOCX -> PDF 固定分页)"]
        Pandoc["Pandoc (DOCX -> MD + 图片离线回退)"]
        Exporter["python-docx / Chromium PDF (标准三件套排版导出)"]
    end

    Worker --- WorkerCore
```

### 2.1 各服务职责边界

| 模块 | 职责范围（应当做什么） | 明确禁止边界（不做什么） |
| :--- | :--- | :--- |
| **Frontend (`frontend/`)** | 用户交互、Session + CSRF 登录态管理、试卷上传与 SSE 进度展示、**试卷工坊 Markdown 校对编辑器**、题库多维检索、**细目表蓝图驱动组卷与实时校验** | 不直接调用外部 LLM API、不存储明文密钥 |
| **Backend (`backend/`)** | Session + HttpOnly Cookie 认证授权、文件存储与鉴权分发、`PaperImportJob` 状态机、直接调用 LLM 完成结构化拆题与多维标注、母题/情境题组/试卷管理、细目表统计校验与三件套数据组装 | 不直接运行 Word 底层 XML/排版引擎或无头浏览器渲染 |
| **Doc Worker (`doc-worker/`)** | ① 接收 `.docx` 文件流，经无头 LibreOffice 固定分页转为 `.pdf`（亦保留 Pandoc 异步解析回退）；② 接收结构化试卷 JSON，渲染导出符合上海 A4 规范的 Word/PDF | **不连数据库、不保存业务枚举、不接收用户 API Key、不调用 LLM、不引入重型本地 OCR、不在单例上保留任务状态** |

### 2.2 解析/导出适配层抽象与 DeepSeek OCR 多模态演进

Backend 内部定义 `DocumentParser` 与 `DocumentExporter` 接口：
* **默认解析链路（`app.parser.provider=deepseek-ocr`）**：由 `DeepSeekOcrDocumentParser` 承担主解析：
  * `.docx` 先经 `doc-worker` 无头 LibreOffice 接口（`POST /api/v1/convert/docx-to-pdf`）固定分页转为 `.pdf`；
  * PDF 字节流直连 DeepSeek 独立 OCR API（`POST /v1/tools/ocr`，`purpose=rich_layout_recognition`，复用用户个人级加密凭证解密后的 API Key），获取按真实视觉版面排序的文本与归一化 `[0..1000]` 坐标；
  * Java 侧通过 Apache PDFBox（`PdfRegionCropper`）按需渲染含图页面并精准裁切插图落盘为 `/api/files/{fileId}`，彻底根治纯文本/规则解析的图文错位与格式失真。
* **本地离线回退（`app.parser.provider=doc-worker`）**：保留 `RemoteDocWorkerParser` 对接 `doc-worker` Pandoc（支持 DOCX 离线转换）；本地 PDF 解析（原 MinerU）已彻底移除，PDF 解析统一走 DeepSeek OCR 流水线。
* **阶段 3 多模态拆题升级**：`DeepSeekLlmClient` 升级为 `deepseek-flash` + Responses API（`POST /responses`），支持 `text.format.json_schema` 强约束、思考模式强度控制，并自动附带校对稿中的 `/api/files/{id}` 插图执行**带图整卷结构化拆题**（1M 上下文窗口内免切块，彻底避免腰斩上海真实情境综合大题）。

---

## 3. 核心业务主链路与状态机

新版业务主链路拆分为**导入校对、结构化入库、审核与组卷导出**三大阶段，彻底打破原先黑盒一次性覆盖写入的局限。

### 3.1 导入任务状态机（`PaperImportJob`）

```mermaid
stateDiagram-v2
    [*] --> PENDING: "1. 上传原文件 (.pdf / .docx)"
    PENDING --> PARSING_MD: "2. 提交文件流至 Doc Worker"
    PARSING_MD --> MD_REVIEW: "3. 拉取 ZIP、图片入库并重写链接"
    PARSING_MD --> FAILED: "Worker 转换异常 / 超时"
    MD_REVIEW --> MD_REVIEW: "4. 试卷工坊人工编辑保存 edited_markdown"
    MD_REVIEW --> AI_STRUCTURING: "5. 教师点击 AI 结构化拆题与标注"
    AI_STRUCTURING --> COMPLETED: "6. 解析为题组/母题/试卷并入库 (待审核)"
    AI_STRUCTURING --> FAILED: "LLM 调用或校验失败"
    FAILED --> PARSING_MD: "从原文件重试转换"
    FAILED --> AI_STRUCTURING: "基于已校对 Markdown 重试结构化"
    COMPLETED --> [*]
```

### 3.2 端到端时序交互

```mermaid
sequenceDiagram
    actor Teacher as "教师"
    participant FE as "Frontend (试卷工坊)"
    participant BE as "Backend (Spring Boot)"
    participant PG as "PostgreSQL"
    participant DW as "Doc Worker (Python)"
    participant LLM as "DeepSeek API"

    Teacher->>FE: "上传 PDF / DOCX 试卷"
    FE->>BE: "POST /api/import-jobs (multipart)"
    BE->>PG: "落盘原文件并创建 ImportJob (PENDING)"
    BE-->>FE: "201 Created (jobId)"

    BE->>DW: "POST /api/v1/tasks/parse (文件流 + X-Internal-Token)"
    DW-->>BE: "202 Accepted (taskId)"
    BE->>PG: "更新状态 PARSING_MD"

    loop "SSE 推送 / 状态轮询"
        BE->>DW: "GET /api/v1/tasks/{taskId}"
        DW-->>BE: "进度 / 完成状态"
        BE-->>FE: "SSE 实时进度"
    end

    BE->>DW: "GET /api/v1/tasks/{taskId}/result"
    DW-->>BE: "返回 result.zip (content.md + images/*)"
    BE->>DW: "DELETE /api/v1/tasks/{taskId} (通知清理临时目录)"
    BE->>PG: "解压图片入 file_record，重写 MD 图片 URL，保存 raw_markdown -> MD_REVIEW"

    Teacher->>FE: "在试卷工坊校对 Markdown、修正公式/排版/图片"
    FE->>BE: "PUT /api/import-jobs/{jobId}/markdown"
    BE->>PG: "持久化 edited_markdown"

    Teacher->>FE: "点击“开始 AI 结构化拆题与标注”"
    BE->>PG: "读取用户解密后的 API Key、知识点树与核心素养词表"
    BE->>LLM: "分段/按大题并发请求结构化抽取 + 多维预标注"
    LLM-->>BE: "返回结构化 JSON (元数据 + 题组/独立题 + 预标注)"
    BE->>PG: "事务写入 QuestionGroup / Question / Paper / PaperItem (状态: PENDING_REVIEW)"
    BE-->>FE: "通知 COMPLETED，跳转试卷审核与微调界面"
```

---

## 4. PostgreSQL 领域模型与数据库设计

### 4.1 选型说明
* **唯一主数据库**：PostgreSQL 16+。
  * 关系外键保证题库、题组、试卷与知识点的强一致性；
  * `JSONB` 原生存储灵活多变的选项数组、分步采分点（`scoring_rubric`）与多维细目表快照，彻底替代 MongoDB；
  * 递归 CTE（`WITH RECURSIVE`）原生支持知识点树形查询；
  * 内置全文检索与 `pg_trgm` 索引满足题干关键词模糊检索。
* **数据库迁移**：引入 **Flyway** 管理 DDL 演进（`src/main/resources/db/migration/V*.sql`），开发与生产统一关闭 `ddl-auto: update`（改为 `validate`）。
* **统一软删除规范**：所有继承 `BaseEntity` 的业务表统一通过 Hibernate `@SQLDelete` 与 `@SQLRestriction("deleted = 0")` 实现真软删，禁止出现“仅定义字段但物理删除”的半成品状态。

### 4.2 核心实体关系（ER 图）

```mermaid
erDiagram
    paper_import_job ||--o| file_record : "source_file_id"
    paper_import_job ||--o| paper : "generated_paper_id"

    paper ||--o{ paper_section : "包含大题栏目"
    paper ||--o{ paper_item : "包含编排项"
    paper_section ||--o{ paper_item : "归属栏目"

    question_group ||--o{ question : "包含子题"
    question_group ||--o{ paper_item : "整组被引用"
    question ||--o{ paper_item : "单题被引用"

    question }o--o{ knowledge_point : "question_knowledge_point"
    question_group }o--o{ knowledge_point : "group_knowledge_point"

    platform_user ||--o{ user_ai_credential : "拥有凭证"
```

### 4.3 分域表结构设计

#### 域 A：导入中间态域
* **`paper_import_job`（试卷导入任务表）**：
  * `id`, `source_file_id` (FK -> `file_record`), `file_type` (`PDF`/`DOCX`), `worker_task_id`
  * `status` (`PENDING` / `PARSING_MD` / `MD_REVIEW` / `AI_STRUCTURING` / `COMPLETED` / `FAILED`)
  * `progress` (0～100), `error_message`
  * `raw_markdown` (TEXT，Worker 转换且替换图片 URL 后的原始稿)
  * `edited_markdown` (TEXT，教师在试卷工坊人工校对后的定稿)
  * `generated_paper_id` (FK -> `paper`, 可空), 审计字段 + `deleted`

#### 域 B：题库母体域（核心重构）
彻底消除旧版 `PaperQuestion` 的单卷强绑定与冗余字段同步问题，将**情境题组**和**独立母题**同时作为一等公民：

* **`question_group`（情境题组 / 综合大题表）**：
  * 承载上海生物/地理/理化等真实情境大题的主题与共享背景。
  * 核心字段：`id`, `subject`, `grade`, `title`（情境主题名，如“高寒草甸生态调控”）, `shared_material`（共享背景材料 Markdown+LaTeX）, `context_type`（情境类型枚举：`PURE_DISCIPLINE` / `PERSONAL_LIFE` / `SOCIAL_PRODUCTION` / `ACADEMIC_FRONTIER`）, `source_year`, `source_region`, `source_paper_type`, `status`（`DRAFT` / `PENDING_REVIEW` / `APPROVED`）, 审计字段 + `deleted`。
* **`question`（题库母题表）**：
  * 既可作为独立单题（`group_id IS NULL`），也可作为题组下递进子题（`group_id IS NOT NULL`）。
  * 核心字段：
    * 结构归属：`id`, `group_id` (可空), `sub_order`（在题组内的子问序号）, `local_material`（子问前追加的阶段性补充材料，可空）；
    * 题目内容：`subject`, `grade`, `question_type`（含 `NUMBER_SELECTION` 等）, `stem` (Markdown+LaTeX), `options` (`JSONB`, 如 `[{"key":"A","content":"..."}]`), `answer` (标准答案), `scoring_rubric` (`JSONB`, 分步采分点数组 `[{"point":"...","score":2}]`), `analysis` (解析)；
    * 多维细目表属性：`difficulty_value` (`NUMERIC(4,2)` 预估 $P$ 值), `difficulty_level` (`EASY`/`MEDIUM`/`HARD`), `cognitive_level` (`REMEMBER`/`UNDERSTAND`/`APPLY`/`ANALYZE`), `thinking_level` (`LEVEL_1`/`LEVEL_2`/`LEVEL_3`), `context_type`, `core_competencies` (`JSONB` 学科核心素养标签数组), `recommended_score` (建议默认分值)；
    * 来源与审核：`source_year`, `source_region`, `source_paper_type`, `status`（`DRAFT` / `PENDING_REVIEW` / `APPROVED`）, `ai_annotated` (是否经过 AI 预标注), `reviewed_by`, `reviewed_time`, 审计字段 + `deleted`。
* **`knowledge_point`（知识点树表）** 与 **`question_knowledge_point`（关联表）**：
  * `knowledge_point`: `id`, `subject`, `module_type`（必修/选择性必修）, `parent_id`, `name`, `curriculum_standard`（课标对应条目）, `level`, `sort_order`。
  * `question_knowledge_point`: `(question_id, knowledge_point_id)` 联合主键，外加 `weight`（主/次知识点权重）。
* **`core_competency_dict`（学科核心素养字典表）**：
  * 按学科预置与维护标准核心素养项（如生物学 4 维、地理 4 维），供前端筛选、AI 标注 Prompt 注入与细目表校验使用。

#### 域 C：试卷编排与蓝图域（一题多卷复用）
* **`paper`（试卷表）**：
  * `id`, `title`, `subject`, `grade`, `year`, `semester`, `region`, `paper_type`, `exam_spec`（`QUALIFYING_EXAM` 合格考 / `GRADING_EXAM` 等级考 / `CUSTOM`）, `full_score`, `duration`, `source_type` (`UPLOAD`/`COMPOSED`), `source_file_id`, `status` (`DRAFT`/`PENDING_REVIEW`/`PUBLISHED`)
  * `blueprint_config` (`JSONB`，存储该卷预设的多维细目表目标，如难易比例 `7:2:1`、目标 $P$ 值区间、各知识模块及认知水平配比)。
* **`paper_section`（试卷大题栏目表）**：
  * `id`, `paper_id`, `name`（如“一、选择题”“二、综合题”）, `description`（大题说明与分值提示）, `sort_order`。
* **`paper_item`（试卷编排关联表）**：
  * 决定试卷实际卷面顺序与分值，**实现同一母题/题组被多份试卷零冗余复用**：
  * `id`, `paper_id`, `section_id`
  * `item_type` (`STANDALONE` / `GROUP`), `question_id` (可空), `group_id` (可空)
  * `display_no`（卷面题号，支持组卷重排）, `score`（本卷赋予该题/题组的总分）, `sub_item_overrides` (`JSONB`，当引用整个题组时，可按卷微调部分子题分值或隐藏个别子问), `sort_order`。

#### 域 D：支撑与安全域
* **`file_record`**：增加 `storage_key`（相对配置根目录的唯一路径）、`sha256`、`biz_type`（`PAPER_SOURCE` / `QUESTION_IMAGE` / `EXPORT_DOC`）。
* **`user_ai_credential`**：`api_key_encrypted`（AES-256-GCM 服务端密钥加密存储）、`key_mask`（脱敏展示）。
* **`platform_user` / `platform_permission` / `platform_role_permission` / `region`**：延续现有 RBAC 与行政区划树结构。

---

## 5. 跨服务 HTTP 文件流 / ZIP 通信与本地存储设计

### 5.1 本地文件存储抽象（不引入 MinIO）
* Java 侧定义 `FileStorage` 接口（`put` / `get` / `delete`），当前仅提供 `LocalFileStorage` 实现。
* 通过配置项 `app.storage.local-dir` 显式固定物理目录（例如按日期分片 `${app.storage.local-dir}/yyyy/MM/uuid.ext`），彻底根治过去因启动目录不同造成的 `./files` 与 `backend/files` 分裂问题。
* 未来若需横向扩展多节点或上云对象存储，只需实现 `S3FileStorage` 替换 Bean，业务代码零改动。

### 5.2 Backend ↔ Doc Worker 通信契约

Doc Worker 对内提供标准 REST 接口，所有请求必须在 Header 携带 `X-Internal-Token`（双方共享密钥校验），且在 Worker 侧使用 `asyncio.Semaphore` 限制文档转换并发数，防止并发资源耗尽：

| 方向与端点 | 请求体 / 参数 | 响应体 / 行为 |
| :--- | :--- | :--- |
| `POST /api/v1/convert/docx-to-pdf` | `multipart/form-data`: `file` (`.docx` 二进制流) | 经无头 LibreOffice 固定分页转成 `.pdf` 并直接返回 `application/pdf` 字节流 |
| `POST /api/v1/tasks/parse` | `multipart/form-data`: `file` (二进制流), `file_type` (`docx`), `options` | 立即返回 `202 Accepted` + `{"taskId": "..."}`；Worker 写入独立临时目录后入队处理 |
| `GET /api/v1/tasks/{taskId}` | 路径参数 `taskId` | 返回 `{"taskId": "...", "status": "PROCESSING", "progress": 60, "error": null}` |
| `GET /api/v1/tasks/{taskId}/result` | 路径参数 `taskId` | 返回 `application/zip` 二进制流，包内固定包含 `content.md`（图片引用均为相对路径 `images/xxx.png`）与 `images/` 目录 |
| `DELETE /api/v1/tasks/{taskId}` | 路径参数 `taskId` | Java 消费完 ZIP 后调用，通知 Worker 立即清理本次任务的临时工作目录 |
| `POST /api/v1/export/paper` | `application/json`: 标准化的试卷/答案/排版配置 JSON（含所需图片 Base64 或内网受控拉取凭证） | 返回生成的 `.docx` 或 `.pdf` 文件流（供 Phase 5 标准三件套导出使用） |

> **注**：Java 拉取 `result.zip` 时，将 `images/*` 逐个写入 `FileStorage` 并生成 `file_record`，随后把 `content.md` 中的 `images/xxx.png` 精准替换为 `/api/files/{fileId}`，彻底告别 Python 反向调用 `/api/files`。

---

## 6. 认证、授权与安全架构

1. **统一单链有状态认证与会话持久化（Spring Session JDBC）**：
   * `SecurityConfig` 仅维护一条 `SecurityFilterChain`，禁用 `formLogin`、`httpBasic` 与默认 `logout`，采用 `SessionCreationPolicy.IF_REQUIRED`，并通过 `HttpSessionSecurityContextRepository` 持久化认证上下文。
   * 会话存储接入 Spring Session JDBC（`SPRING_SESSION` / `SPRING_SESSION_ATTRIBUTES`，Flyway `V5` 管理），`QUEST_FORGE_SESSION` Cookie 固定配置 `HttpOnly` 与 `SameSite=Lax`（生产环境强制 `Secure=true`），服务端登录成功执行 `request.changeSessionId()` 防止会话固定攻击。
   * 仅放行 `GET /api/auth/csrf`、`POST /api/auth/login`、`POST /api/auth/logout` 与 `/error`；`/actuator/**` 限定 `ROLE_ADMIN`，其余接口一律 `.authenticated()`。
2. **SPA CSRF 防护与登录安全策略**：
   * 启用 Spring Security `CsrfConfigurer::spa`，通过 `GET /api/auth/csrf` 下发前端可读 `XSRF-TOKEN` Cookie，所有写请求校验 `X-XSRF-TOKEN` 请求头。
   * 密码校验失败（`BadCredentialsException`）通过 `PlatformUserRepository.incrementFailedLoginAttempts` 原子累加失败次数，连续 5 次触发 30 分钟临时锁定；管理员停用、锁定、删除用户、修改角色或重置密码时，经 `FindByIndexNameSessionRepository` 实时清理目标用户活跃 Session，保证权限与状态变更立即生效。
3. **收窄匿名放行与补齐接口级鉴权**：
   * **移除 `/api/webhook/**` 与 `/api/files/**` 的 `permitAll()`**：Java 主动向 Worker 拉取结果，无需对外暴露免认证 Webhook；`/api/files/**` 恢复为需登录认证访问（同源/代理会话 Cookie 自动携带鉴权）。
   * 在 `PaperController`、`QuestionController`、`ImportJobController` 等核心控制器全面落实 `@PreAuthorize("hasAuthority(...)")`。
4. **用户 AI 凭证保护**：
   * `UserAiCredential.apiKey` 使用环境变量注入的主密钥（AES-256-GCM）加密后存库；仅在 Java 后端发起 LLM 请求的瞬间在内存中解密，**绝对不再向 Python Worker 或前端下发完整明文 Key**。

---

## 7. 分阶段架构重构路线图

为保证演进过程可控、每一步均可编译验证，按以下 5 个阶段推进：

### Phase 1：基础设施与安全加固
* 接入 **PostgreSQL** 与 **Flyway**，建立首版基础迁移脚本，关闭 `ddl-auto: update`。
* 重构认证体系为 **Session + HttpOnly Cookie + Spring Session JDBC + `csrf.spa()`**，支持会话防固定与用户变更实时踢出。
* 统一 `FileStorage` 接口与 `app.storage.local-dir` 固定存储路径，整理历史 `./files` 与 `backend/files` 目录分裂。
* 加密存储 `UserAiCredential`，收窄 `/api/files/**` 鉴权并清理不再使用的 `/api/webhook/**` 放行。

### Phase 2：文档 Worker 解耦与 Markdown 校对闭环
* 重构并更名为 `doc-worker/`（原 `ai-service/`）：剥离 `llm_service.py`、旧回调/业务 Schema 与重型 MinerU 依赖，提供纯无状态的格式转换、排版导出及 DOCX 异步解析 ZIP 结果包接口与并发信号量控制。
* Backend 落地 `paper_import_job` 与 `DocumentParser` 适配层（HTTP 文件流提交、轮询/SSE 进度、ZIP 解压与图片 URL 替换）。
* 打通前端 [试卷工坊](./frontend/src/views/studio/index.vue) 与 `ImportJob`：支持从上传列表进入工坊加载 `raw_markdown`、实时编辑并保存 `edited_markdown`。

### Phase 3：领域模型重构与 Java LLM 编排
* 落地新版题库与试卷编排实体（`question_group`、`question`、`paper_section`、`paper_item`、`knowledge_point` 多对多、`core_competency_dict`）及 Hibernate 真软删。
* 在 Java Backend 实现 LLM 编排服务（使用 Spring `RestClient` / 官方兼容 Client 调 DeepSeek），结合 PostgreSQL 中的知识点树与学科核心素养词表，对 `edited_markdown` 进行**结构化拆题（含情境题组识别与编号选填）+ 多维细目表预标注**。
* 同步修复题库检索字段对齐（如 `keyword` 全文/模糊匹配题干与情境材料）及新版题库卡片展示（支持展开情境题组）。

### Phase 4：多维细目表驱动组卷与三审三校
* 完善题目/题组的“草稿 → 待审核 → 已入库”三审三校工作台。
* 升级组卷工作台：支持选择上海“高中生物等级考 (7:2:1, 100分, 60分钟)”或“合格考 (8:1:1)”等 `blueprint_config` 模板，在试题篮选编排与调整分值时**实时校验总分、难度梯度比例、整卷预估 $P$ 值、认知水平 A/B/C 分布与核心素养覆盖度**。

### Phase 5：上海标准“三件套”导出
* 在 Doc Worker 补齐 `/api/v1/export/paper`（基于 `python-docx` / 排版模板生成符合上海 A4 宋体/Times New Roman 规范的 **Word/PDF 试卷** 与 **参考答案及采分点评分标准**）。
* 在 Java Backend 实现 **命题多维细目表（Excel）** 导出，形成完整教研闭环。
