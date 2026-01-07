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
        # 1. 提取元数据 (只看前 500 字符，试卷元数据通常在开头几行)
        logger.info("正在提取元数据...")
        metadata = await self._analyze_metadata(markdown_content[:500])
        
        # 2. 提取内容流 (分块处理)
        logger.info("正在提取内容流...")
        content_stream = await self._extract_content_in_chunks(markdown_content)
        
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

    async def _extract_content_in_chunks(self, content: str) -> List[ContentItem]:
        # 分块策略：每 2000 字符一块，重叠 500 字符
        chunk_size = 2000
        overlap = 500
        chunks = []
        start = 0
        
        if len(content) <= chunk_size:
            chunks.append(content)
        else:
            while start < len(content):
                end = min(start + chunk_size, len(content))
                chunks.append(content[start:end])
                if end == len(content):
                    break
                start += chunk_size - overlap

        logger.info(f"将内容分成了 {len(chunks)} 个块进行处理。")
        
        # 并发处理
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
        你是一个试卷结构分析助手。请将输入的试卷文本流解析为一个有序的【内容节点列表】。
        
        节点类型(type)分为两种：
        1. "SECTION" (材料/大题)：
           - 当遇到大题标题（如"一、选择题"）或一段描述性背景材料（如"阅读材料回答..."、"图1显示..."）时生成。
           - 字段：name (标题，可选), material (具体的文本/Markdown内容)。
        2. "QUESTION" (试题)：
           - 当遇到具体题目时生成。
           - 字段：questionNo, questionType (SINGLE_CHOICE/MULTIPLE_CHOICE/TRUE_FALSE/FILL_IN_THE_BLANK/NUMBER_SELECTION/ESSAY), stem (Markdown+LaTeX), options (JSON String), score (数字)。
           - **题型说明**：
             * NUMBER_SELECTION (编号选填)：题干中有填空位，且提供了一组带编号的选项（如 ①②③），要求从选项中选择填空。
        
        输出格式：{"items": [ {type: "SECTION", ...}, {type: "QUESTION", ...} ]}
        
        规则：
        1. 保持原文的流式顺序。
        2. **Stem 清洗**：请务必从 stem 中去除题号（如"1."）和分值说明（如"（4分）"）。
        3. **分值提取**：如果题干中包含分值（如"（4分）"），请提取数字到 score 字段。
        4. 遇到不完整的题目（因切片截断），请务必忽略。
        5. 暂时不提取答案、解析、难度。
        6. **Options 格式**：options 必须是 JSON 数组字符串，例如 `[{"key": "A", "content": "选项内容"}]`。
           - **CRITICAL**: `content` 字段**绝不能**包含选项标签（如 "A."、"B."）或题号。如果原文是 "A. DNA..."，content 必须仅为 "DNA..."。
        7. **保留填空下划线**：stem 中的下划线（如 ______ 或 ___）是填空题的留空位，**务必原样保留**，不要删除或修改。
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
