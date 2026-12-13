"""无状态文档导出 API 路由（/api/v1/export/**）。"""

from urllib.parse import quote

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import Response

from app.core.security import verify_internal_token
from app.schemas.export import PaperExportRequest
from app.services.docx_exporter import export_paper_to_docx
from app.services.pdf_exporter import (
    ChromiumPdfService,
    ChromiumRenderError,
    ChromiumTimeoutError,
    ChromiumUnavailableError,
)

router = APIRouter(dependencies=[Depends(verify_internal_token)])

DOCX_MEDIA_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
PDF_MEDIA_TYPE = "application/pdf"


def get_chromium_pdf_service(request: Request) -> ChromiumPdfService:
    """从 FastAPI app.state 获取或惰性初始化 ChromiumPdfService。"""
    service = getattr(request.app.state, "chromium_pdf_service", None)
    if service is None:
        service = ChromiumPdfService()
        request.app.state.chromium_pdf_service = service
    return service


def _build_download_filename(request: PaperExportRequest, ext: str) -> str:
    """生成带模式后缀与扩展名的安全下载文件名。"""
    base_title = (request.title or "试卷").strip().replace("/", "_").replace("\\", "_")
    suffix = "参考答案" if request.mode == "answer" else "规范试卷"
    if suffix in base_title:
        return f"{base_title}.{ext}"
    return f"{base_title}-{suffix}.{ext}"


@router.post("/paper")
async def export_paper_document(
    request: PaperExportRequest,
    pdf_service: ChromiumPdfService = Depends(get_chromium_pdf_service),
) -> Response:
    """根据结构化试卷 JSON 生成符合上海 A4 规范的 .pdf（无头 Chromium）或 .docx 二进制流。"""
    is_pdf = request.outputFormat == "pdf"
    ext = "pdf" if is_pdf else "docx"
    filename = _build_download_filename(request, ext)
    encoded_name = quote(filename)
    fallback_ascii = f"paper-answer.{ext}" if request.mode == "answer" else f"paper.{ext}"

    if is_pdf:
        try:
            content_bytes = await pdf_service.render_paper_to_pdf(request)
        except ChromiumUnavailableError as exc:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail=str(exc),
            ) from exc
        except ChromiumTimeoutError as exc:
            raise HTTPException(
                status_code=status.HTTP_504_GATEWAY_TIMEOUT,
                detail=str(exc),
            ) from exc
        except ChromiumRenderError as exc:
            raise HTTPException(
                status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
                detail=str(exc),
            ) from exc
        media_type = PDF_MEDIA_TYPE
    else:
        content_bytes = export_paper_to_docx(request)
        media_type = DOCX_MEDIA_TYPE

    return Response(
        content=content_bytes,
        media_type=media_type,
        headers={
            "Content-Disposition": (
                f'attachment; filename="{fallback_ascii}"; filename*=UTF-8\'\'{encoded_name}'
            )
        },
    )
