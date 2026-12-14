"""无状态文档解析任务 API 路由（/api/v1/tasks/**）。"""

import json
from pathlib import Path
from typing import Optional

from fastapi import APIRouter, Depends, File, Form, HTTPException, Request, UploadFile, status
from fastapi.responses import FileResponse

from app.core.security import verify_internal_token
from app.schemas.task import TaskDeleteResponse, TaskStatusResponse, TaskSubmitResponse
from app.services.task_manager import (
    SUPPORTED_FILE_TYPES,
    TaskManager,
    TaskNotCompletedError,
    TaskNotFoundError,
)

router = APIRouter(dependencies=[Depends(verify_internal_token)])


def get_task_manager(request: Request) -> TaskManager:
    """从 FastAPI app.state 获取或惰性初始化全局 TaskManager。"""
    manager = getattr(request.app.state, "task_manager", None)
    if manager is None:
        manager = TaskManager()
        request.app.state.task_manager = manager
    return manager


def _resolve_file_type(filename: Optional[str], file_type: Optional[str]) -> str:
    """校验并统一解析文件类型，不支持时抛出 400 HTTPException。"""
    ext = Path(filename).suffix.lower().lstrip(".") if filename else ""
    if ext and ext not in SUPPORTED_FILE_TYPES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"不支持的文件扩展名: .{ext}，当前仅支持 .docx（PDF 解析请使用后端 OCR 流水线）",
        )

    normalized_type = (file_type or "").strip().lower().lstrip(".")
    resolved = normalized_type or ext
    if resolved not in SUPPORTED_FILE_TYPES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"不支持的 file_type: {file_type or '空'}，当前仅支持 docx",
        )

    if ext and normalized_type and ext != normalized_type:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"文件扩展名 (.{ext}) 与 file_type ({normalized_type}) 不一致",
        )

    return resolved


@router.post("/parse", response_model=TaskSubmitResponse, status_code=status.HTTP_202_ACCEPTED)
async def submit_parse_task(
    file: UploadFile = File(...),
    file_type: Optional[str] = Form(default=None),
    options: Optional[str] = Form(default=None),
    task_manager: TaskManager = Depends(get_task_manager),
) -> TaskSubmitResponse:
    """接收文档文件流并提交异步解析任务。"""
    resolved_type = _resolve_file_type(file.filename, file_type)

    parsed_options = None
    if options:
        try:
            parsed_options = json.loads(options)
            if not isinstance(parsed_options, dict):
                raise ValueError("options 必须为 JSON 对象")
        except ValueError as exc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"无效的 options 参数: {exc}",
            ) from exc

    file_bytes = await file.read()
    if not file_bytes:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="上传文件内容不能为空",
        )

    task_id = await task_manager.submit_task(
        file_bytes=file_bytes,
        filename=file.filename or f"upload.{resolved_type}",
        file_type=resolved_type,
        options=parsed_options,
    )
    return TaskSubmitResponse(taskId=task_id)


@router.get("/{task_id}", response_model=TaskStatusResponse)
async def get_task_status(
    task_id: str,
    task_manager: TaskManager = Depends(get_task_manager),
) -> TaskStatusResponse:
    """查询解析任务执行状态与进度。"""
    try:
        record = task_manager.get_task(task_id)
    except TaskNotFoundError as exc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=str(exc),
        ) from exc

    return TaskStatusResponse(
        taskId=record.task_id,
        status=record.status,
        progress=record.progress,
        error=record.error,
    )


@router.get("/{task_id}/result")
async def download_task_result(
    task_id: str,
    task_manager: TaskManager = Depends(get_task_manager),
) -> FileResponse:
    """拉取已完成任务的 ZIP 结果包（包含 content.md 与 images/*）。"""
    try:
        zip_path = task_manager.get_result_zip(task_id)
    except TaskNotFoundError as exc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=str(exc),
        ) from exc
    except TaskNotCompletedError as exc:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=str(exc),
        ) from exc

    return FileResponse(
        path=zip_path,
        media_type="application/zip",
        filename=f"{task_id}.zip",
    )


@router.delete("/{task_id}", response_model=TaskDeleteResponse)
async def delete_task(
    task_id: str,
    task_manager: TaskManager = Depends(get_task_manager),
) -> TaskDeleteResponse:
    """显式清理任务临时目录与状态记录。"""
    deleted = await task_manager.delete_task(task_id)
    if not deleted:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"任务不存在: {task_id}",
        )
    return TaskDeleteResponse(taskId=task_id, deleted=True)
