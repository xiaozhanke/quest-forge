# 中学试题标注分类汇编系统 - 系统架构设计文档

## 1. 概述 (Overview)

本文档旨在设计一个功能强大、易于扩展的中学试题标注分类汇编系统。系统核心功能包括试题的数字化识别、多维度智能标注、以及灵活高效的智能组卷。本文档将从系统架构、技术选型、模块设计和数据流等多个层面进行阐述。

## 2. 系统架构 (System Architecture)

本系统采用**前后端分离的单体架构 (Monolithic Architecture)**。后端应用连接多种数据存储服务，以应对不同的业务场景需求。

**架构图说明:**

* **前端 (Frontend):** 基于 Vue 3 的单页面应用 (SPA)，负责所有用户交互。
* **后端 (Backend):** 一个独立的 Spring Boot 单体应用，通过 RESTful API 为前端提供所有服务。
* **数据与文件存储 (Data & File Storage):**
  * **MySQL:** 存储核心的关系型数据，如用户信息、试题元数据、知识点体系等。
  * **MongoDB:** 作为文档数据库，存储半结构化的试题详细内容（题干、选项、答案等），方便灵活扩展。
  * **Redis:** 作为高性能的分布式缓存，用于缓存热点数据（如用户信息、知识点树、频繁访问的试题）和 Session 管理。
  * **本地文件系统 (Local Filesystem):** 用于存储用户上传的原始文件（PDF、图片等）。

## 3. 技术选型 (Technology Stack)

| 层面 | 技术 | 备注 |
| :--- | :--- | :--- |
| **前端** | Vue 3 + Vite + Element Plus | 成熟、高效的现代前端技术栈。 |
| **后端** | Spring Boot 3 | 统一的后端应用，采用单体架构。 |
| **关系型数据库**| MySQL 8.0+ | 存储结构化数据和关系。 |
| **文档数据库**| MongoDB 6.0+ | 存储试题内容的 JSON 文档。 |
| **缓存数据库**| Redis 7.0+ | 高性能缓存，提升系统响应速度。 |
| **文件存储**| 本地文件系统 | 零依赖，直接在服务器上读写文件。 |
| **认证** | Spring Security + JWT | 业界标准的安全框架和无状态认证方案。 |
| **部署** | Docker, Docker Compose | 一键编排和启动整个应用栈 (App, MySQL, MongoDB, Redis)。|

## 4. 核心模块设计 (Core Module Design)

### 4.1 用户与认证服务 (User & Auth Service)

* **功能:** 用户注册、登录、信息管理、角色权限控制。
* **技术:** 使用 JWT (JSON Web Tokens) 进行无状态认证。密码存储采用 bcrypt 加密。权限控制可采用 RBAC (Role-Based Access Control) 模型。登录后的用户信息可以缓存到 **Redis** 中，以加速后续请求的权限验证。

### 4.2 试题上传与处理模块 (Question Upload & Processing Module)

* **功能:** 接收上传的文件，保存并异步调用 OCR 服务，将结果分别存入 MongoDB 和 MySQL。
* **流程:**
    1. 用户上传文件，后端将其保存在**本地文件系统**。
    2. 系统发起一个异步任务处理该文件，并立即响应前端。
    3. 异步任务执行：
        a. 调用第三方 OCR API 进行识别。
        b. 获取结构化的试题内容（题干、选项等）。
        c. **第一步：** 将这些结构化内容作为一个 JSON 文档**存入 MongoDB** 的 `question_contents` 集合中，并获取 MongoDB 生成的唯一 `_id`。
        d. **第二步：** 将试题的元数据（如上传者、状态、来源）以及上一步获取的 `mongo_id`，共同**存入 MySQL** 的 `questions` 表中。

### 4.3 试题管理与标注服务 (Question Management & Annotation Service)

* **功能:** 提供试题的 CRUD 操作，手动标注接口，以及调用大模型进行自动标注。
* **手动标注流程:**
    1. 前端展示从 MongoDB 获取的试题内容和编辑界面。
    2. 用户对试题的知识点、难度等字段进行编辑。
    3. 前端将更新后的数据提交给后端，后端更新 MySQL 和 MongoDB 中的记录。
* **自动标注流程 (via DeepSeek API):**
    1. 用户在前端点击“自动标注”按钮。
    2. 后端服务获取该试题的文本内容。
    3. 构建精心设计的 Prompt，例如：

        ```json
        {
          "model": "deepseek-coder",
          "messages": [
            {
              "role": "system",
              "content": "你是一个专业的中学教研员，请根据以下试题内容，分析并以 JSON 格式返回它的学科、主要知识点（最多3个）、题型和难度（简单、中等、困难）。"
            },
            {
              "role": "user",
              "content": "题目：{试题题干和选项}"
            }
          ]
        }
        ```

    4. 调用 DeepSeek API，并接收返回的 JSON 结果。
    5. 解析 AI 返回的结果，并将其填充到试题数据的“建议标注”字段中，状态设置为“待审核”。
    6. 教师在界面上审核并确认，确认后数据正式生效。

### 4.4 智能组卷与检索服务 (Paper Generation & Search Service)

* **功能:** 试题检索和试卷生成。
* **检索流程:**
    1. 前端将用户的筛选条件（关键词、学科、知识点等）发送到后端。
    2. 后端服务构建查询语句，进行复杂查询。
    3. 将查询结果返回给前端进行展示。
* **组卷流程:**
    1. 用户将选中的试题 ID 列表和试卷配置（标题、分值等）提交到后端。
    2. 后端根据试题 ID 列表，从数据库中批量获取完整的试题数据。
    3. 使用模板引擎（如 FreeMarker for Java, Jinja2 for Python）或库（如 `python-docx`）生成 Word 文件。
    4. 使用库（如 `wkhtmltopdf`）将渲染好的 HTML 页面转换为 PDF。
    5. 将生成的试卷文件 URL 返回给前端供用户下载。

## 5. 数据库设计 (Database Schema)

### 5.1 `questions` (MySQL) - 试题元数据表

| 字段名 | 类型 | 描述 |
| :--- | :--- | :--- |
| `id` | BIGINT (PK) | 主键ID |
| `mongo_id` | VARCHAR(50) | 对应 MongoDB 中的文档 ID |
| `subject` | VARCHAR(50) | 学科 (如：数学、物理) |
| `grade` | VARCHAR(20) | 年级 (如：初一、高三) |
| `question_type` | VARCHAR(50) | 题型 (如：单选题、解答题) |
| `difficulty` | TINYINT | 难度 (1-5, 易-难) |
| `source` | VARCHAR(255) | 来源 (如：2024年北京中考) |
| `creator_id` | BIGINT | 创建者用户ID |
| `status` | TINYINT | 状态 (1:处理中, 2:待校对, 3:已入库) |
| `created_at` | DATETIME | 创建时间 |
| `updated_at` | DATETIME | 更新时间 |

### 5.2 `question_knowledge_points` (MySQL) - 试题知识点关联表 (多对多)

| 字段名 | 类型 | 描述 |
| :--- | :--- | :--- |
| `question_id` | BIGINT (FK) | 试题ID |
| `knowledge_point_id` | BIGINT (FK) | 知识点ID |

### 5.3 `knowledge_points` (MySQL) - 知识点表 (树状结构)

| 字段名 | 类型 | 描述 |
| :--- | :--- | :--- |
| `id` | BIGINT (PK) | 主键ID |
| `name` | VARCHAR(100) | 知识点名称 (如：一元二次方程) |
| `parent_id` | BIGINT | 父知识点ID (用于形成树状结构) |
| `subject` | VARCHAR(50) | 所属学科 |

### 5.4 `question_content` (MongoDB) - 试题内容文档

```json
{
  "_id": "60d5ecf1a6e8b4e8e8f8b8a0",
  "stem": "关于一元二次方程 ax^2 + bx + c = 0 (a≠0) 的根，下列说法正确的是？",
  "options": [
    { "key": "A", "value": "总有两个不相等的实数根" },
    { "key": "B", "value": "总有两个相等的实数根" },
    { "key": "C", "value": "可能没有实数根" }
  ],
  "answer": "C",
  "solution": "当判别式 Δ = b^2 - 4ac < 0 时，方程没有实数根。",
  "images": ["url_to_image1.jpg"],
  "latex_formulas": ["ax^2 + bx + c = 0"]
}
```

* **索引**: 建议在 `stem` 字段上为 MongoDB 创建文本索引 (`text index`) 以支持关键词搜索。

## 6. 部署架构 (Deployment Architecture)

强烈建议使用 **Docker Compose** 进行本地部署。可以编写一个 `docker-compose.yml` 文件，一键启动四个服务容器：

1. **Spring Boot App Container:** 您的主应用程序。
2. **MySQL Container:** MySQL 数据库服务。
3. **MongoDB Container:** MongoDB 数据库服务。
4. **Redis Container:** Redis 缓存服务。

通过 Docker 网络，这些容器可以方便地互相通信，同时隔离了运行环境，使得部署和管理极为便捷。

## 7. API 设计 (API Design)

所有 API 都应遵循 RESTful 风格，使用 JSON 作为数据交换格式。

* **`POST /api/v1/questions/upload`**: 上传试题文件。
* **`GET /api/v1/questions/{id}`**: 获取单个试题的详细信息。
* **`PUT /api/v1/questions/{id}`**: 更新试题信息（手动标注）。
* **`POST /api/v1/questions/{id}/auto-annotate`**: 请求对试题进行自动标注。
* **`GET /api/v1/questions/search`**: 根据条件搜索试题。
* **`POST /api/v1/papers/generate`**: 根据试题列表生成试卷。
