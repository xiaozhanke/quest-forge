from fastapi import APIRouter, BackgroundTasks, HTTPException
from pydantic import BaseModel
import os
import uuid
import logging

from app.services.pandoc_service import PandocService
from app.services.mineru_service import MineruService
from app.services.llm_service import LLMService

# 从环境变量读取配置
# 这里为了演示直接写死或 mock，实际应从 os.getenv 获取
UPLOAD_API_URL = os.getenv("BACKEND_API_URL", "http://127.0.0.1:6060/api") + "/files"
DEEPSEEK_BASE_URL = os.getenv("DEEPSEEK_BASE_URL", "https://api.deepseek.com/v1")

router = APIRouter()
logger = logging.getLogger(__name__)

# 实例化服务
pandoc_service = PandocService(upload_api_url=UPLOAD_API_URL)
mineru_service = MineruService(upload_api_url=UPLOAD_API_URL)
# LLMService 将在任务中动态实例化

class AnalyzeRequest(BaseModel):
    file_path: str
    callback_url: str
    api_key: str | None = None

@router.post("/analyze/paper")
async def analyze_paper(request: AnalyzeRequest, background_tasks: BackgroundTasks):
    """
    提交试卷分析任务
    """
    if not os.path.exists(request.file_path):
        raise HTTPException(status_code=404, detail="File not found")

    # 添加后台任务
    background_tasks.add_task(process_paper_task, request.file_path, request.callback_url, request.api_key)
    
    return {"status": "accepted", "message": "Task started"}

from pathlib import Path

async def process_paper_task(file_path: str, callback_url: str, api_key: str | None = None):
    task_id = str(uuid.uuid4())
    logger.info(f"[{task_id}] 开始分析文件: {file_path}")
    
    # 动态获取配置，确保已加载 .env
    # 注意：已移除从环境变量读取 Key 的逻辑，完全依赖透传参数
    if not api_key:
        logger.warning(f"[{task_id}] 未提供 API Key，将跳过 LLM 分析")
    
    # 为当前任务实例化专用的 LLMService (即使 Key 为空也实例化，用于可能的无 Key 处理或后续判断)
    task_llm_service = LLMService(api_key=api_key or "", base_url=DEEPSEEK_BASE_URL)
    
    # 使用 ai-service 目录下的 .tmp 作为临时目录
    ai_service_root = Path(__file__).resolve().parent.parent.parent
    
    # 根据文件扩展名选择处理服务
    file_ext = Path(file_path).suffix.lower()
    
    # 临时目录（根据处理类型不同）
    temp_output_dir = str(ai_service_root / ".tmp" / f"output-{task_id}")
    
    try:
        # 1. 文档转换（根据文件类型选择服务）
        if file_ext == '.pdf':
            # 使用 MinerU 处理 PDF
            logger.info(f"[{task_id}] 检测到 PDF 文件，使用 MinerU 处理...")
            markdown = await mineru_service.convert_pdf_to_markdown(file_path, temp_output_dir)
            
            # 调试：将原始 Markdown 写入临时文件
            raw_md_path = ai_service_root / ".tmp" / f"{task_id}_raw.md"
            raw_md_path.parent.mkdir(parents=True, exist_ok=True)
            raw_md_path.write_text(markdown, encoding="utf-8")
            logger.info(f"[{task_id}] 原始 Markdown 已保存到: {raw_md_path}")
            
            # 图片处理
            logger.info(f"[{task_id}] 正在处理图片...")
            processed_markdown = await mineru_service.process_images_in_markdown(markdown, temp_output_dir)
            
        elif file_ext in ['.docx', '.doc']:
            # 使用 Pandoc 处理 Word
            logger.info(f"[{task_id}] 检测到 Word 文件，使用 Pandoc 处理...")
            markdown = await pandoc_service.convert_docx_to_markdown(file_path, temp_output_dir)
            
            # 调试：将原始 Markdown 写入临时文件
            raw_md_path = ai_service_root / ".tmp" / f"{task_id}_raw.md"
            raw_md_path.parent.mkdir(parents=True, exist_ok=True)
            raw_md_path.write_text(markdown, encoding="utf-8")
            logger.info(f"[{task_id}] 原始 Markdown 已保存到: {raw_md_path}")
            
            # 图片处理
            logger.info(f"[{task_id}] 正在处理图片...")
            processed_markdown = await pandoc_service.process_images_in_markdown(markdown, temp_output_dir)
            
        else:
            raise ValueError(f"不支持的文件类型: {file_ext}")
        
        # 调试：将处理后的 Markdown 写入临时文件
        processed_md_path = ai_service_root / ".tmp" / f"{task_id}_processed.md"
        processed_md_path.write_text(processed_markdown, encoding="utf-8")
        logger.info(f"[{task_id}] 处理后 Markdown 已保存到: {processed_md_path}")
        
        # 3. LLM 分析
        logger.info(f"[{task_id}] 正在调用 LLM 进行分析...")

        if not api_key:
             logger.warning(f"[{task_id}] 未找到有效的 API Key，跳过 LLM 分析")
             # 返回符合 Schema 的 Mock 数据
             # 确保枚举值大写，匹配 Java 枚举
             result_json = {
                 "metadata": {
                     "title": "AI Analysis Skipped (No Key)",
                     "year": "2023",
                     "region": "Mock Region",
                     "subject": "MATH", 
                     "grade": "GRADE_12",
                     "fullScore": 100,
                     "duration": 120
                 },
                 "questions": []
             }
             logger.info(f"[{task_id}] 处理后的 Markdown 长度: {len(processed_markdown)}")
        else:
            analysis_result = await task_llm_service.analyze_paper(processed_markdown)
            result_json = analysis_result.model_dump(mode='json', by_alias=True)

            # 调试：将 LLM 分析结果写入 JSON 临时文件
            import json
            result_json_path = ai_service_root / ".tmp" / f"{task_id}_result.json"
            result_json_path.write_text(json.dumps(result_json, ensure_ascii=False, indent=2), encoding="utf-8")
            logger.info(f"[{task_id}] LLM 分析结果已保存到: {result_json_path}")

        # 4. 回调 Java
        logger.info(f"[{task_id}] 正在回调 Java 服务: {callback_url}")
        
        import httpx
        async with httpx.AsyncClient(timeout=60.0) as client:
            resp = await client.post(callback_url, json=result_json)
            logger.info(f"[{task_id}] 回调响应状态码: {resp.status_code}")
            
        logger.info(f"[{task_id}] 任务完成")

    except Exception as e:
        logger.error(f"[{task_id}] 任务失败: {e}")
        # 也可以回调一个错误状态给 Java
    finally:
        # 清理临时文件
        if file_ext == '.pdf':
            mineru_service.cleanup(temp_output_dir)
        else:
            pandoc_service.cleanup(temp_output_dir)
