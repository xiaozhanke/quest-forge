"""无状态文档导出 API 路由（/api/v1/export/**）。"""

from urllib.parse import quote

from fastapi import APIRouter, Depends
from fastapi.responses import Response

from app.core.security import verify_internal_token
from app.schemas.export import PaperExportRequest
from app.services.docx_exporter import export_paper_to_docx

router = APIRouter(dependencies=[Depends(verify_internal_token)])

DOCX_MEDIA_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"


def _build_download_filename(request: PaperExportRequest) -> str:
    """生成带模式后缀的安全下载文件名。"""
    base_title = (request.title or "试卷").strip().replace("/", "_").replace("\\", "_")
    suffix = "参考答案与评分标准" if request.mode == "answer" else "规范试卷"
    if suffix in base_title:
        return f"{base_title}.docx"
    return f"{base_title}-{suffix}.docx"


@router.post("/paper")
async def export_paper_docx(request: PaperExportRequest) -> Response:
    """根据结构化试卷 JSON 生成符合上海 A4 规范的 .docx 二进制流。"""
    docx_bytes = export_paper_to_docx(request)
    filename = _build_download_filename(request)
    encoded_name = quote(filename)
    fallback_ascii = "paper-answer.docx" if request.mode == "answer" else "paper.docx"

    return Response(
        content=docx_bytes,
        media_type=DOCX_MEDIA_TYPE,
        headers={
            "Content-Disposition": (
                f'attachment; filename="{fallback_ascii}"; filename*=UTF-8\'\'{encoded_name}'
            )
        },
    )
