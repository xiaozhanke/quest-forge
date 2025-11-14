# **需求功能分析 (Requirement and Functional Analysis)**

在设计系统之前，我们必须明确系统的目标用户、核心功能、非功能性需求等。

**1. 目标用户 (Target Users):**

* **中学教师 (Middle School Teachers):** 主要使用者，用于日常备课、出卷、管理试题资源。
* **教研员 (Teaching Researchers):** 用于分析考点分布、命题趋势，进行教学研究。
* **学生 (Students):** (可选) 未来可扩展，用于自主练习、错题整理。
* **系统管理员 (System Administrators):** 负责系统维护、用户管理。

**2. 核心功能模块 (Core Functional Modules):**

* **用户管理模块 (User Management Module):**
  * 注册与登录：支持用户名/密码，未来可扩展微信/手机号登录。
  * 角色与权限管理：区分教师、教研员、管理员等角色，不同角色拥有不同操作权限（如教师只能访问自己的题库，教研员可以访问更广范围的题库）。

* **试题上传与识别模块 (Question Upload & Recognition Module):**
  * **文件上传:** 支持多种格式，如 PDF、JPG、PNG、Word 文档。支持单文件和批量上传。
  * **OCR 识别 (Optical Character Recognition):**
    * 将上传的图片或 PDF 文件中的试题文本、公式、图片等内容结构化提取。
    * 需要高精度的公式识别能力（如使用 Mathpix 或类似技术的 API）。
    * 能够处理复杂的排版，如多栏布局、图文混排。
    * 识别结果需要可编辑，方便用户校对和修正。

* **试题数据库模块 (Question Database Module):**
  * **试题存储:**
    * 以结构化的形式存储识别后的试题信息。
    * 字段应包括：题干 (stem)、选项 (options)、答案 (answer)、解析 (solution)、学科 (subject)、年级 (grade)、知识点 (knowledge points)、题型 (question type)、难度 (difficulty level)、来源 (source) 等。
    * 支持存储图片、音频、视频等多媒体内容。
  * **数据管理:** 提供对试题的增、删、改、查 (CRUD) 操作。
  * **查重功能 (Duplicate Detection):** 在新试题入库时，进行查重，避免重复录入。

* **试题标注与分类模块 (Question Annotation & Classification Module):**
  * **手动标注 (Manual Annotation):**
    * 提供友好的人机交互界面，让教师可以方便地为试题打上各种标签。
    * 标签体系应是可配置的，如“学科-章节-知识点”的多级树状结构。
    * 可以标注题型（选择题、填空题、解答题等）、难度（易、中、难）、考点等。
  * **自动标注 (Automatic Annotation):**
    * **调用 DeepSeek API:** 将试题的题干、选项等文本内容发送给 DeepSeek API。
    * **Prompt Engineering:** 设计高效的 Prompt，引导 AI 模型准确分析试题并返回结构化的分类信息（如知识点、难度、题型）。
    * **结果审核:** AI 自动标注的结果需要一个“待审核”状态，由教师确认后才最终生效，以保证准确性。

* **智能组卷模块 (Intelligent Paper Generation Module):**
  * **筛选试题:**
    * 提供强大的多维度检索引擎，用户可以根据学科、年级、知识点、题型、难度、关键词等条件筛选试题。
    * 支持多知识点组合查询。
  * **组卷功能:**
    * 用户可以选择筛选出的试题加入“试题篮”。
    * 可以设定试卷的总分、各题型的数量和分值。
    * 支持手动调整试题顺序、修改分值。
    * 一键生成试卷：可导出为 Word 或 PDF 格式，包含标准的试卷头部信息（标题、考试时间等）、题目、以及配套的答案和解析。
  * **模板管理:** (可选) 支持保存常用的组卷模板。

**3. 非功能性需求 (Non-functional Requirements):**

* **性能 (Performance):** OCR 识别和 API 调用响应要快，组卷和导出功能不能有明显延迟。
* **可用性 (Usability):** 界面设计直观、简洁，符合教师用户的使用习惯。
* **可扩展性 (Scalability):** 系统架构应支持未来功能的扩展，如学生端、在线考试、学情分析等。
* **安全性 (Security):** 保护用户数据和试题资源不被未授权访问。
* **兼容性 (Compatibility):** Web 端应兼容主流浏览器（Chrome, Firefox, Edge）。
