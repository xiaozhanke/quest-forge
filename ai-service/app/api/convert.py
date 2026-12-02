"""无状态文档格式转换 API 路由（/api/v1/convert/**）。"""

from pathlib import Path

from fastapi import APIRouter, Depends, File, HTTPException, Request, UploadFile, status
from fastapi.responses import Response

from app.core.security import verify_internal_token
from app.services.libreoffice_service import (
    LibreOfficeConversionError,
    LibreOfficeService,
    LibreOfficeTimeoutError,
    LibreOfficeUnavailableError,
)

router = APIRouter(dependencies=[Depends(verify_internal_token)])

PDF_MEDIA_TYPE = "application/pdf"


def get_libreoffice_service(request: Request) -> LibreOfficeService:
    """从 FastAPI app.state 获取或惰性初始化 LibreOfficeService。"""
    service = getattr(request.app.state, "libreoffice_service", None)
    if service is None:
        service = LibreOfficeService()
        request.app.state.libreoffice_service = service
    return service


@router.post("/docx-to-pdf")
async def convert_docx_to_pdf(
    file: UploadFile = File(...),
    service: LibreOfficeService = Depends(get_libreoffice_service),
) -> Response:
    """接收 DOCX 二进制流并无状态转换为固定分页的 PDF 二进制流。"""
    ext = Path(file.filename).suffix.lower() if file.filename else ""
    if ext != ".docx":
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"仅支持转换 .docx 文件，当前文件为: {file.filename or '未知'}",
        )

    file_bytes = await file.read()
    if not file_bytes:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="上传的 DOCX 文件内容不能为空",
        )

    try:
        pdf_bytes = await service.convert_docx_to_pdf(
            docx_bytes=file_bytes,
            filename=file.filename or "document.docx",
        )
    except LibreOfficeUnavailableError as exc:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(exc),
        ) from exc
    except LibreOfficeTimeoutError as exc:
        raise HTTPException(
            status_code=status.HTTP_504_GATEWAY_TIMEOUT,
            detail=str(exc),
        ) from exc
    except LibreOfficeConversionError as exc:
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=str(exc),
        ) from exc

    return Response(
        content=pdf_bytes,
        media_type=PDF_MEDIA_TYPE,
        headers={"Content-Disposition": 'inline; filename="converted.pdf"'},
    )
