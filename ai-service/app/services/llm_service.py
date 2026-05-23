import json
import logging
import asyncio
from openai import AsyncOpenAI
from app.schemas.paper import PaperAnalysisResult, ContentItem, PaperMetadata
from typing import List

logger = logging.getLogger(__name__)

class LLMService:
    def __init__(self, api_key: str, base_url: str):
        self.client = AsyncOpenAI(api_key=api_key, base_url=base_url)

    async def analyze_paper(self, markdown_content: str) -> PaperAnalysisResult:
        """
        调用 DeepSeek 分析试卷 Markdown 内容 (分块处理版)
        """
        # 1. 智能分块
        logger.info("正在智能分块...")
        chunks = self._smart_chunk_content(markdown_content)
        logger.info(f"分块完成，共 {len(chunks)} 个块")
        
        # 保存分块内容到文件 (调试用)
        import os
        from pathlib import Path
        tmp_dir = Path(__file__).resolve().parent.parent / ".tmp"
        tmp_dir.mkdir(exist_ok=True)
        for i, chunk in enumerate(chunks):
            chunk_file = tmp_dir / f"chunk_{i}.md"
            with open(chunk_file, "w", encoding="utf-8") as f:
                f.write(chunk)
            logger.info(f"分块 {i} 已保存到: {chunk_file}")
        
        # 2. 提取元数据（块0：试卷头部）
        logger.info("正在提取元数据...")
        metadata = await self._analyze_metadata(chunks[0] if chunks else markdown_content[:500])
        
        # 3. 提取内容流（块1-N：章节内容）
        logger.info("正在提取内容流...")
        content_chunks = chunks[1:] if len(chunks) > 1 else []
        if not content_chunks:
            logger.warning("没有内容块可处理！")
            return PaperAnalysisResult(metadata=metadata, content_stream=[])
        
        content_stream = await self._process_content_chunks(content_chunks)
        
        return PaperAnalysisResult(metadata=metadata, content_stream=content_stream)

    async def _analyze_metadata(self, content: str) -> PaperMetadata:
        system_prompt = """
        你是一个试卷元数据提取助手。请从给定的试卷片段中提取以下信息并返回 JSON：
        - title: 试卷标题
        - year: 年份
        - region: 地区 (请使用"省/市+区/县"格式，如"上海市徐汇区")
        - subject: 学科 (MATH/CHINESE/ENGLISH/PHYSICS/CHEMISTRY/BIOLOGY/HISTORY/GEOGRAPHY/POLITICS)
        - grade: 年级 (GRADE_10/GRADE_11/GRADE_12)
        - fullScore: 满分
        - duration: 考试时长(分钟)
        - semester: 学期 (FIRST=第一学期/上学期, SECOND=第二学期/下学期)
        
        如果找不到，请根据内容推断或设为 null。
        输出格式：{"title": "...", "semester": "FIRST", ...}
        """
        try:
            response = await self.client.chat.completions.create(
                model="deepseek-chat",
                messages=[
                    {"role": "system", "content": system_prompt},
                    {"role": "user", "content": content}
                ],
                temperature=0.1,
                response_format={ "type": "json_object" }
            )
            content = response.choices[0].message.content
            # 调试日志：打印 DeepSeek 元数据分析的完整返回
            logger.info(f"DeepSeek 元数据分析返回: {content}")
            # 简单的清洗
            content = content.replace("```json", "").replace("```", "").strip()
            data = json.loads(content)
            
            # 补全可能缺失的字段，防止 Pydantic 校验失败
            return PaperMetadata(**data)
        except Exception as e:
            logger.error(f"元数据提取失败: {e}")
            # 返回一个默认的元数据
            return PaperMetadata(title="未命名试卷 (解析失败)", subject="OTHER")

    def _smart_chunk_content(self, content: str) -> list:
        """
        智能分块策略：优先按章节划分，章节内超长则再细分
        返回分块列表
        """
        import re
        
        # 识别章节标记的正则（支持多种格式）
        # - 一、二、三、...
        # - **一、xxx**（加粗格式）
        # - 二 、（数字和顿号之间有空格）
        # - # 一、xxx（Markdown 标题格式）
        # - 第一部分、第二部分 等
        section_pattern = r'(?:^|\n)\s*(?:#\s*)?(?:\*\*)?([一二三四五六七八九十百]+\s*[、．.]|第[一二三四五六七八九十百]+[部分章节题])'
        
        chunks = []
        max_chunk_size = 10000  # 单个块的最大字符数 (DeepSeek-chat 支持 64K tokens 输入)
        overlap = 500  # 重叠字符数
        
        # 1. 尝试按章节切分
        section_matches = list(re.finditer(section_pattern, content))
        
        if section_matches:
            logger.info(f"检测到 {len(section_matches)} 个章节标记")
            
            # 提取试卷头部（第一个章节之前的内容）
            first_section_start = section_matches[0].start()
            if first_section_start > 0:
                header = content[:first_section_start].strip()
                if header:
                    chunks.append(header)
            
            # 按章节切分
            for i, match in enumerate(section_matches):
                section_start = match.start()
                # 章节结束位置 = 下一个章节的起始位置（或内容末尾）
                section_end = section_matches[i + 1].start() if i + 1 < len(section_matches) else len(content)
                section_content = content[section_start:section_end].strip()
                
                # 如果某个章节内容超长，再按字符切分
                if len(section_content) > max_chunk_size:
                    logger.info(f"章节 {i+1} 内容超长 ({len(section_content)} 字符)，进行细分")
                    # 保留章节标题在每个子块中
                    section_title_end = section_content.find('\n')
                    if section_title_end == -1:
                        section_title_end = min(100, len(section_content))
                    section_title = section_content[:section_title_end]
                    section_body = section_content[section_title_end:]
                    
                    # 对正文进行字符切分
                    sub_start = 0
                    while sub_start < len(section_body):
                        sub_end = min(sub_start + max_chunk_size - len(section_title), len(section_body))
                        sub_chunk = section_title + section_body[sub_start:sub_end]
                        chunks.append(sub_chunk)
                        
                        if sub_end == len(section_body):
                            break
                        sub_start += (max_chunk_size - len(section_title) - overlap)
                else:
                    chunks.append(section_content)
        else:
            # 如果没有检测到章节，回退到字符切分
            logger.info("未检测到章节标记，使用字符切分")
            start = 0
            while start < len(content):
                end = min(start + max_chunk_size, len(content))
                chunks.append(content[start:end])
                if end == len(content):
                    break
                start += max_chunk_size - overlap
        
        logger.info(f"智能分块完成，共 {len(chunks)} 个块")
        for i, chunk in enumerate(chunks):
            logger.info(f"块 {i}: {len(chunk)} 字符，前50字: {chunk[:50].replace(chr(10), ' ')}")
        return chunks
    
    async def _process_content_chunks(self, chunks: list) -> List[ContentItem]:
        """
        并发处理内容块
        """
        if not chunks:
            return []
        
        # 并发处理所有块
        tasks = [self._analyze_content_chunk(chunk, i) for i, chunk in enumerate(chunks)]
        results = await asyncio.gather(*tasks)
        
        # 合并结果
        all_items = []
        seen_nos = set()
        
        for items in results:
            for item in items:
                if item.type == 'QUESTION':
                    # 题目根据 questionNo 去重
                    if item.questionNo and item.questionNo in seen_nos:
                        continue
                    if item.questionNo:
                        seen_nos.add(item.questionNo)
                    all_items.append(item)
                else:
                    # 章节根据内容去重 (简单逻辑：相邻且相同则忽略)
                    if all_items and all_items[-1].type == 'SECTION' and all_items[-1].material == item.material:
                        continue
                    all_items.append(item)
            
        return all_items

    async def _analyze_content_chunk(self, chunk: str, index: int) -> List[ContentItem]:
        system_prompt = """
        你是一名经验丰富的试卷结构分析专家。你的任务是深入理解并精准解析试卷内容。
        
        【分析步骤】
        1. **全文通读**：首先仔细阅读提供的文本块，理解试卷的整体结构、题号顺序和上下文逻辑。
        2. **结构识别**：识别大题（如"一、选择题"）、背景材料（如阅读文章）和具体题目。
        3. **数据抽取**：在理解的基础上，将内容转换为结构化的 JSON 数据。
        4. **完整性检查**：确保没有遗漏任何一道题目，特别是紧密排列或格式不规范的题目。
        
        【输出目标】
        请将解析结果输出为包含 `items` 的 JSON 对象。
        
        【节点定义】
        1. "SECTION" (材料/大题)：
           - 场景：遇到大题标题（如"一、选择题"）或 共享的背景材料（如"阅读下文，完成 1-3 题"）。
           - 字段：
             - `type`: "SECTION"
             - `name`: 标题（如"一、选择题"），若无则为 null。
             - `material`: 具体的文本内容（保留 Markdown 格式）。
        
        2. "QUESTION" (试题)：
           - 场景：遇到具体的题目。
           - 字段：
             - `type`: "QUESTION"
             - `questionNo`: 题号（字符串，如 "1", "2"）。
             - `questionType`: 题型枚举 (SINGLE_CHOICE / MULTIPLE_CHOICE / TRUE_FALSE / FILL_IN_THE_BLANK / NUMBER_SELECTION / ESSAY)。
               * NUMBER_SELECTION (编号选填)：题干有填空位，且提供了一组带编号的备选列表（如 ①②③），要求填编号。
             - `stem`: 题干内容（Markdown + LaTeX）。
             - `options`: 选项列表的 JSON 字符串（如 `[{"key":"A","content":"..."}]`）。
             - `score`: 分值（数字），若题干中有"（4分）"则提取，否则为 0。
        
        【严格规则】
        1. **完整性优先**：必须提取所有题目。不要因为格式混乱而跳过。
        2. **题干清洗**：`stem` 中必须**移除**开头的题号（"1."）和分值（"（4分）"），但**保留**题型标识（如"（多选）"、"（单选）"）。
        3. **保留填空符**：`stem` 中的下划线（如 `______`）必须**原样保留**。
        4. **选项纯净**：`options` 中的 `content` **绝不能**包含 "A." 或 "A " 等前缀。
        5. **流式顺序**：输出顺序必须与原文一致。
        6. **忽略截断**：如果文本块末尾有明显被切断的不完整题目，请忽略该题（留给下一个块处理）。
        
        输出示例：{"items": [ {type: "SECTION", ...}, {type: "QUESTION", ...} ]}
        """
        
        try:
            logger.info(f"正在处理第 {index + 1} 个块...")
            response = await self.client.chat.completions.create(
                model="deepseek-chat",
                messages=[
                    {"role": "system", "content": system_prompt},
                    {"role": "user", "content": chunk}
                ],
                temperature=0.1,
                max_tokens=4096,
                response_format={ "type": "json_object" }
            )
            content = response.choices[0].message.content
            # 调试日志：打印 DeepSeek 原始返回
            logger.info(f"第 {index + 1} 块 DeepSeek 完整返回: {content}")
            
            content = content.replace("```json", "").replace("```", "").strip()
            
            try:
                data = json.loads(content)
                items_data = data.get("items", [])
            except json.JSONDecodeError as je:
                logger.warning(f"第 {index + 1} 块 JSON 解析失败，尝试修复...")
                # 同样的修复逻辑
                last_object_end = content.rfind("},")
                if last_object_end == -1: last_object_end = content.rfind("}")
                
                if last_object_end != -1:
                    fixed_content = content[:last_object_end + 1] + "]}"
                    try:
                        data = json.loads(fixed_content)
                        items_data = data.get("items", [])
                        logger.info(f"第 {index + 1} 块修复成功，挽回 {len(items_data)} 个节点。")
                    except Exception as e2:
                        logger.error(f"JSON 修复失败: {e2}")
                        return []
                else:
                    return []
            
            items = []
            for item_data in items_data:
                try:
                    # 后处理：清洗 options 内容
                    if item_data.get("type") == "QUESTION" and item_data.get("options"):
                        options_json = item_data["options"]
                        options_list = []
                        
                        try:
                            # 有可能 LLM 返回已经是 list，或者 string
                            if isinstance(options_json, str):
                                options_list = json.loads(options_json)
                            elif isinstance(options_json, list):
                                options_list = options_json
                        except json.JSONDecodeError as e:
                            # JSON 解析失败，尝试修复
                            logger.warning(f"选项 JSON 解析失败: {e}，尝试修复...")
                            try:
                                # 常见修复：补全末尾的 ] 或 }]
                                fixed = options_json.rstrip()
                                if fixed.endswith(','):
                                    fixed = fixed[:-1]
                                if not fixed.endswith(']'):
                                    if fixed.endswith('}'):
                                        fixed += ']'
                                    else:
                                        # 找到最后一个完整的对象
                                        last_brace = fixed.rfind('}')
                                        if last_brace > 0:
                                            fixed = fixed[:last_brace + 1] + ']'
                                options_list = json.loads(fixed)
                                logger.info(f"选项 JSON 修复成功，得到 {len(options_list)} 个选项")
                            except Exception as fix_err:
                                logger.warning(f"选项 JSON 修复失败: {fix_err}，设为空数组")
                                options_list = []
                                item_data["options"] = "[]"

                        # 清洗选项内容
                        if isinstance(options_list, list) and options_list:
                            import re
                            for opt in options_list:
                                if isinstance(opt, dict) and "content" in opt and "key" in opt:
                                    # 清洗 content: 去除开头的 "A.", "A ", "A." 等
                                    raw_content = opt["content"]
                                    # 通用清洗：去除开头的标签前缀
                                    cleaned = re.sub(r'^[A-Z0-9①-⑩a-z]+\s*[.、]?\s*', '', raw_content)
                                    # 如果清洗后为空（说明原内容就是 Label），则保留原样
                                    if cleaned.strip():
                                        opt["content"] = cleaned.strip()
                                    else:
                                        opt["content"] = raw_content.strip()
                            
                            # 转回 JSON string
                            item_data["options"] = json.dumps(options_list, ensure_ascii=False)

                    items.append(ContentItem(**item_data))
                except Exception as ve:
                    logger.warning(f"跳过无效节点: {ve}")
            
            return items
        except Exception as e:
            logger.error(f"第 {index + 1} 块处理失败: {e}")
            return []
