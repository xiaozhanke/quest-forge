-- Quest Forge 学科核心素养字典与高中生物学示范知识点树种子数据（兼容 PostgreSQL 16+ 与 H2 PostgreSQL 模式）

-- 1. 学科核心素养字典 (core_competency_dict)
-- 生物学 (4 维)
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (1, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'BIOLOGY', 'LIFE_CONCEPT', '生命观念', '结构与功能观、进化与适应观、稳态与平衡观、物质与能量观', 1);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (2, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'BIOLOGY', 'SCIENTIFIC_THINKING', '科学思维', '归纳与概括、演绎与推理、模型与建模、批判性思维与创造性思维', 2);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (3, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'BIOLOGY', 'SCIENTIFIC_INQUIRY', '科学探究', '针对特定生物学现象提出问题、作出假设、设计实验与分析结果', 3);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (4, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'BIOLOGY', 'SOCIAL_RESPONSIBILITY', '社会责任', '关注生态保护、健康生活与生物科技伦理，参与社会议题理性讨论', 4);

-- 地理 (4 维)
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (5, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'GEOGRAPHY', 'HUMAN_LAND_COORDINATION', '人地协调观', '正确认识人类活动与地理环境相互关系、践行可持续发展理念', 1);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (6, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'GEOGRAPHY', 'COMPREHENSIVE_THINKING', '综合思维', '从要素综合、时空综合与地方综合视角全面分析地理事象', 2);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (7, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'GEOGRAPHY', 'REGIONAL_COGNITION', '区域认知', '运用空间尺度与区域特征比较方法分析特定区域的地理环境与发展', 3);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (8, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'GEOGRAPHY', 'GEOGRAPHICAL_PRACTICE', '地理实践力', '运用地理工具进行野外考察、观测实验、社会调查与信息处理能力', 4);

-- 物理 (4 维)
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (9, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'PHYSICS', 'PHYSICAL_CONCEPT', '物理观念', '物质观、运动与相互作用观、能量观及其在解释自然现象中的应用', 1);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (10, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'PHYSICS', 'SCIENTIFIC_THINKING', '科学思维', '模型建构、科学推理、科学论证与质疑创新能力', 2);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (11, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'PHYSICS', 'SCIENTIFIC_INQUIRY', '科学探究', '提出物理问题、设计实验方案、获取与处理数据并形成结论', 3);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (12, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'PHYSICS', 'SCIENTIFIC_ATTITUDE', '科学态度与责任', '认识科学本质、坚持实事求是并具有科技伦理与社会担当', 4);

-- 化学 (5 维)
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (13, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'CHEMISTRY', 'MACRO_MICRO_ANALYSIS', '宏观辨识与微观探析', '从宏观现象认识物质性质，从原子分子微观结构解释物质变化规律', 1);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (14, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'CHEMISTRY', 'CHANGE_EQUILIBRIUM', '变化观念与平衡思想', '认识化学变化本质特征、反应限度与化学平衡调控规律', 2);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (15, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'CHEMISTRY', 'EVIDENCE_MODELING', '证据推理与模型认知', '基于实验事实进行证据收集、逻辑推理与化学模型建构', 3);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (16, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'CHEMISTRY', 'INQUIRY_INNOVATION', '科学探究与创新意识', '发现和提出有价值的化学问题并设计绿色环保探究实验', 4);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (17, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'CHEMISTRY', 'ATTITUDE_RESPONSIBILITY', '科学态度与社会责任', '理解化学对人类社会的价值与绿色化学、安全生产原则', 5);

-- 数学 (6 维)
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (18, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'MATH', 'MATHEMATICAL_ABSTRACTION', '数学抽象', '舍去事物物理属性得到数学研究对象的思维过程', 1);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (19, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'MATH', 'LOGICAL_REASONING', '逻辑推理', '依据规则与命题从已知事实推出数学结论的严谨思维过程', 2);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (20, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'MATH', 'MATHEMATICAL_MODELING', '数学建模', '对现实问题进行数学抽象、构建模型并用数学方法求解验证', 3);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (21, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'MATH', 'INTUITIVE_IMAGINATION', '直观想象', '借助几何直观与空间想象感知事物形态与变化、解决数学问题', 4);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (22, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'MATH', 'MATHEMATICAL_COMPUTATION', '数学运算', '明晰运算对象、掌握运算法则、探究运算方向与程序化求解能力', 5);
INSERT INTO core_competency_dict (id, create_user, create_time, update_user, update_time, version, deleted, subject, code, name, description, sort_order)
VALUES (23, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, 'MATH', 'DATA_ANALYSIS', '数据分析', '针对研究对象获取数据、运用统计方法整理分析并推断规律', 6);

-- 2. 上海高中生物学必修与选择性必修示例知识点树 (knowledge_point)
-- 一级节点：课程模块 (level = 1)
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (1, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '必修1 分子与细胞', NULL, 'BIOLOGY', 'UNDERSTAND', '细胞分子组成、结构、代谢与生命历程（合格考核心模块）', 1, 1, 'COMPULSORY', '人教版/沪科版高中生物学必修1');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (2, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '必修2 遗传与进化', NULL, 'BIOLOGY', 'APPLY', '遗传细胞基础、分子基础、变异与生物进化（合格考核心模块）', 1, 2, 'COMPULSORY', '人教版/沪科版高中生物学必修2');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (3, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '选择性必修1 稳态与调节', NULL, 'BIOLOGY', 'ANALYZE', '内环境稳态、神经-体液-免疫调节与植物生命活动调节（等级考重点）', 1, 3, 'ELECTIVE_COMPULSORY', '高中生物学选择性必修1');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (4, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '选择性必修2 生物与环境', NULL, 'BIOLOGY', 'ANALYZE', '种群、群落、生态系统结构功能与生态保护（等级考重点）', 1, 4, 'ELECTIVE_COMPULSORY', '高中生物学选择性必修2');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (5, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '选择性必修3 生物技术与工程', NULL, 'BIOLOGY', 'ANALYZE', '发酵工程、细胞工程与基因工程实践（等级考重点）', 1, 5, 'ELECTIVE_COMPULSORY', '高中生物学选择性必修3');

-- 二级节点：知识单元 (level = 2)
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (10, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '细胞的结构与物质运输', 1, 'BIOLOGY', 'UNDERSTAND', '细胞膜结构、细胞器分工与跨膜运输', 2, 1, 'COMPULSORY', '课标 1.2 / 2.1');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (11, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '细胞的能量供应和利用', 1, 'BIOLOGY', 'APPLY', '酶、ATP、细胞呼吸与光合作用', 2, 2, 'COMPULSORY', '课标 2.2');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (12, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '细胞的生命历程', 1, 'BIOLOGY', 'UNDERSTAND', '有丝分裂、细胞分化、衰老与凋亡', 2, 3, 'COMPULSORY', '课标 2.3');

INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (13, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '遗传的细胞与分子基础', 2, 'BIOLOGY', 'APPLY', '减数分裂、DNA复制与遗传信息表达', 2, 1, 'COMPULSORY', '课标 3.1 / 3.2');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (14, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '遗传规律与伴性遗传', 2, 'BIOLOGY', 'ANALYZE', '分离定律、自由组合定律与遗传系谱分析', 2, 2, 'COMPULSORY', '课标 3.3');

INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (15, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '动物与人体的稳态调节', 3, 'BIOLOGY', 'ANALYZE', '神经调节、激素调节、体液调节与免疫调节网络', 2, 1, 'ELECTIVE_COMPULSORY', '课标 选1-1~3');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (16, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '植物生命活动的调节', 3, 'BIOLOGY', 'ANALYZE', '植物激素调节与光周期/环境因子信号调控', 2, 2, 'ELECTIVE_COMPULSORY', '课标 选1-4');

INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (17, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '种群、群落与生态系统', 4, 'BIOLOGY', 'ANALYZE', '种群特征、群落演替、能量流动、物质循环与生态调控', 2, 1, 'ELECTIVE_COMPULSORY', '课标 选2-1~3');

INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (18, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '基因工程与现代生物技术', 5, 'BIOLOGY', 'ANALYZE', '重组DNA技术、PCR扩增与细胞工程应用', 2, 1, 'ELECTIVE_COMPULSORY', '课标 选3-2~3');

-- 三级节点：核心具体知识点 (level = 3)
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (21, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '物质跨膜运输方式与实例', 10, 'BIOLOGY', 'UNDERSTAND', '被动运输、主动运输与胞吞胞吐的机理与实验分析', 3, 1, 'COMPULSORY', '2.1.1 阐明质膜具有选择透过性');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (22, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '光合作用光反应与暗反应过程及影响因素', 11, 'BIOLOGY', 'ANALYZE', '叶绿体色素、碳同化过程与光照/CO2/温度对光合速率的影响', 3, 1, 'COMPULSORY', '2.2.3 说明植物细胞光合作用原理及应用');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (23, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '有氧呼吸与无氧呼吸过程及能量转换', 11, 'BIOLOGY', 'APPLY', '糖酵解、柠檬酸循环、电子传递链及细胞呼吸类型判断', 3, 2, 'COMPULSORY', '2.2.2 说明细胞呼吸原理及应用');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (24, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '有丝分裂与细胞周期调控', 12, 'BIOLOGY', 'UNDERSTAND', '细胞周期各时期染色体与核DNA数目变化规律', 3, 1, 'COMPULSORY', '2.3.1 描述细胞有丝分裂过程');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (25, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '减数分裂与配子形成', 13, 'BIOLOGY', 'APPLY', '同源染色体联会、互换与分离，及染色体异常分析', 3, 1, 'COMPULSORY', '3.1.1 阐明减数分裂产生染色体数目减半的精子和卵细胞');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (26, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '基因的转录、翻译与表观遗传', 13, 'BIOLOGY', 'ANALYZE', '中心法则各过程、密码子解读及DNA甲基化调控', 3, 2, 'COMPULSORY', '3.2.2 概述DNA分子通过指导蛋白质合成控制性状');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (27, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '自由组合定律及基因连锁互换综合分析', 14, 'BIOLOGY', 'ANALYZE', '两对及以上等位基因自由组合、特殊比例与系谱图概率计算', 3, 1, 'COMPULSORY', '3.3.1 阐明自由组合定律并分析遗传现象');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (28, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '兴奋在神经纤维上的传导与突触传递', 15, 'BIOLOGY', 'ANALYZE', '动作电位离子机制、突触递质释放与药物作用机理', 3, 1, 'ELECTIVE_COMPULSORY', '选1-2.1 阐明神经细胞膜内外离子变化形成动作电位');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (29, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '血糖平衡、水盐平衡与体温调节', 15, 'BIOLOGY', 'ANALYZE', '下丘脑-垂体-靶腺轴分级调节与负反馈机制', 3, 2, 'ELECTIVE_COMPULSORY', '选1-3.1 举例说明激素通过体液运输作用于靶细胞');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (30, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '体液免疫与细胞免疫协同机制', 15, 'BIOLOGY', 'ANALYZE', 'B细胞、T细胞、抗体与细胞因子在特异性免疫中的作用', 3, 3, 'ELECTIVE_COMPULSORY', '选1-4.1 阐明特异性免疫通过体液免疫和细胞免疫实现');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (31, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '植物激素协同调控与光敏色素信号转导', 16, 'BIOLOGY', 'ANALYZE', '生长素极性运输、赤霉素/脱落酸拮抗与光调控植物生长发育机制', 3, 1, 'ELECTIVE_COMPULSORY', '选1-5.2 举例说明光、温度等环境因素参与调节植物生命活动');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (32, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '生态系统能量流动、物质循环与生态调控', 17, 'BIOLOGY', 'ANALYZE', '营养级能量传递效率、碳循环与退化生态系统（如高寒草甸）修复调控', 3, 1, 'ELECTIVE_COMPULSORY', '选2-2.2 分析生态系统物质循环和能量流动规律及生态工程应用');
INSERT INTO knowledge_point (id, create_user, create_time, update_user, update_time, version, deleted, name, parent_id, subject, cognitive_level, description, level, sort_order, module_type, curriculum_standard)
VALUES (33, 'system', '2026-01-01 00:00:00', 'system', '2026-01-01 00:00:00', 0, 0, '基因工程载体构建、PCR 引物设计与目的基因筛选', 18, 'BIOLOGY', 'ANALYZE', '限制酶切位点选择、引物序列方向判断与电泳鉴定分析', 3, 1, 'ELECTIVE_COMPULSORY', '选3-3.1 概述基因工程基本工具和主要操作流程');
