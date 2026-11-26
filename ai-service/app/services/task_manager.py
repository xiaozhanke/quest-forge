"""无状态异步文档解析任务管理器，提供有界并发、独立工作目录与 ZIP 结果打包。"""

import asyncio
import inspect
import logging
import os
import shutil
import uuid
import zipfile
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Awaitable, Callable, Optional, Union
from weakref import WeakKeyDictionary

from app.schemas.task import TaskStatus
from app.services.markdown_utils import collect_images_to_dir, normalize_markdown_image_paths
from app.services.mineru_service import MineruService
from app.services.pandoc_service import PandocService

logger = logging.getLogger(__name__)

ParserResult = tuple[str, Path]
ParserFn = Callable[[str, str], Union[ParserResult, Awaitable[ParserResult]]]

SUPPORTED_FILE_TYPES = {"pdf", "docx"}


class TaskNotFoundError(KeyError):
    """任务不存在异常。"""


class TaskNotCompletedError(RuntimeError):
    """任务尚未完成或已失败，无法拉取结果包。"""


def _default_work_root() -> Path:
    """获取默认临时工作根目录。"""
    configured = os.getenv("WORKER_TMP_DIR")
    if configured:
        return Path(configured)
    ai_service_root = Path(__file__).resolve().parent.parent.parent
    return ai_service_root / ".tmp"


def _default_max_concurrency() -> int:
    """获取默认最大并发解析数（缺省为 2）。"""
    raw = os.getenv("WORKER_MAX_CONCURRENCY", "2")
    try:
        return max(1, int(raw))
    except ValueError:
        return 2


@dataclass
class TaskRecord:
    """单个解析任务的运行时状态记录（按 task_id 隔离）。"""

    task_id: str
    file_type: str
    status: TaskStatus
    progress: int
    work_dir: Path
    error: Optional[str] = None
    zip_path: Optional[Path] = None
    async_task: Optional[asyncio.Task[Any]] = None


class TaskManager:
    """管理文档转换异步任务、有界信号量并发控制与 ZIP 结果归集。"""

    def __init__(
        self,
        max_concurrency: Optional[int] = None,
        work_root: Optional[Path | str] = None,
        pdf_parser: Optional[ParserFn] = None,
        docx_parser: Optional[ParserFn] = None,
    ) -> None:
        self._max_concurrency = (
            max(1, max_concurrency)
            if max_concurrency is not None
            else _default_max_concurrency()
        )
        self._work_root = Path(work_root) if work_root is not None else _default_work_root()
        self._pdf_parser = pdf_parser
        self._docx_parser = docx_parser
        self._tasks: dict[str, TaskRecord] = {}
        # 按运行中事件循环懒创建信号量，避免跨测试事件循环绑定冲突
        self._loop_semaphores: WeakKeyDictionary[asyncio.AbstractEventLoop, asyncio.Semaphore] = (
            WeakKeyDictionary()
        )

    @property
    def max_concurrency(self) -> int:
        """返回当前配置的并发上限。"""
        return self._max_concurrency

    @property
    def work_root(self) -> Path:
        """返回任务临时工作根目录。"""
        return self._work_root

    def set_parsers(
        self,
        pdf_parser: Optional[ParserFn] = None,
        docx_parser: Optional[ParserFn] = None,
    ) -> None:
        """动态替换解析器函数（主要用于测试注入）。"""
        if pdf_parser is not None:
            self._pdf_parser = pdf_parser
        if docx_parser is not None:
            self._docx_parser = docx_parser

    def _get_semaphore(self) -> asyncio.Semaphore:
        """获取绑定到当前运行事件循环的有界信号量。"""
        loop = asyncio.get_running_loop()
        semaphore = self._loop_semaphores.get(loop)
        if semaphore is None:
            semaphore = asyncio.Semaphore(self._max_concurrency)
            self._loop_semaphores[loop] = semaphore
        return semaphore

    def _resolve_parser(self, file_type: str) -> ParserFn:
        """根据文件类型选择无状态解析器。"""
        if file_type == "pdf":
            return self._pdf_parser or MineruService().convert_pdf_to_markdown
        if file_type == "docx":
            return self._docx_parser or PandocService().convert_docx_to_markdown
        raise ValueError(f"不支持的文件类型: {file_type}")

    async def submit_task(
        self,
        file_bytes: bytes,
        filename: str,
        file_type: str,
        options: Optional[dict[str, Any]] = None,
    ) -> str:
        """保存上传文件到独立任务目录并提交后台异步转换任务。"""
        normalized_type = file_type.strip().lower().lstrip(".")
        if normalized_type not in SUPPORTED_FILE_TYPES:
            raise ValueError(f"不支持的文件类型: {file_type}")

        task_id = uuid.uuid4().hex
        task_dir = self._work_root / task_id
        task_dir.mkdir(parents=True, exist_ok=True)

        # 仅保留安全文件名后缀，避免路径穿越
        safe_name = Path(filename).name if filename else f"source.{normalized_type}"
        if not safe_name.lower().endswith(f".{normalized_type}"):
            safe_name = f"source.{normalized_type}"
        input_path = task_dir / safe_name
        input_path.write_bytes(file_bytes)

        record = TaskRecord(
            task_id=task_id,
            file_type=normalized_type,
            status=TaskStatus.PENDING,
            progress=0,
            work_dir=task_dir,
        )
        self._tasks[task_id] = record

        async_task = asyncio.create_task(
            self._execute_task(task_id, input_path, normalized_type, options or {})
        )
        record.async_task = async_task
        return task_id

    async def _execute_task(
        self,
        task_id: str,
        input_path: Path,
        file_type: str,
        options: dict[str, Any],
    ) -> None:
        """在信号量保护下执行文档转换并生成 result.zip。"""
        semaphore = self._get_semaphore()
        try:
            async with semaphore:
                record = self._tasks.get(task_id)
                if record is None:
                    return

                record.status = TaskStatus.PROCESSING
                record.progress = 15

                parse_output_dir = record.work_dir / "parsed"
                parse_output_dir.mkdir(parents=True, exist_ok=True)

                parser = self._resolve_parser(file_type)
                maybe_result = parser(str(input_path), str(parse_output_dir))
                if inspect.isawaitable(maybe_result):
                    markdown_content, source_images_dir = await maybe_result
                else:
                    markdown_content, source_images_dir = maybe_result

                record = self._tasks.get(task_id)
                if record is None:
                    return

                record.progress = 75
                zip_path = await asyncio.to_thread(
                    self._package_result,
                    record.work_dir,
                    markdown_content,
                    Path(source_images_dir) if source_images_dir else None,
                )

                record = self._tasks.get(task_id)
                if record is None:
                    return

                record.zip_path = zip_path
                record.progress = 100
                record.status = TaskStatus.COMPLETED
                logger.info("[%s] 文档转换并打包完成: %s", task_id, zip_path)

        except asyncio.CancelledError:
            logger.info("[%s] 任务已被取消", task_id)
            raise
        except Exception as exc:
            logger.error("[%s] 文档转换失败: %s", task_id, exc, exc_info=True)
            record = self._tasks.get(task_id)
            if record is not None:
                record.status = TaskStatus.FAILED
                record.error = str(exc)

    def _package_result(
        self,
        work_dir: Path,
        markdown_content: str,
        source_images_dir: Optional[Path],
    ) -> Path:
        """将标准化的 content.md 与 images/* 打包为 result.zip。"""
        package_dir = work_dir / "package"
        images_dir = package_dir / "images"
        package_dir.mkdir(parents=True, exist_ok=True)
        images_dir.mkdir(parents=True, exist_ok=True)

        normalized_md = normalize_markdown_image_paths(markdown_content)
        content_file = package_dir / "content.md"
        content_file.write_text(normalized_md, encoding="utf-8")

        collected_images: list[Path] = []
        if source_images_dir is not None and source_images_dir.exists():
            collected_images = collect_images_to_dir(source_images_dir, images_dir)

        zip_path = work_dir / "result.zip"
        with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
            zf.write(content_file, arcname="content.md")
            if collected_images:
                for img_file in collected_images:
                    zf.write(img_file, arcname=f"images/{img_file.name}")
            else:
                # 保证无图片时包内也显式存在 images/ 目录条目
                dir_info = zipfile.ZipInfo("images/")
                zf.writestr(dir_info, b"")

        return zip_path

    def get_task(self, task_id: str) -> TaskRecord:
        """获取任务状态记录，不存在时抛出 TaskNotFoundError。"""
        record = self._tasks.get(task_id)
        if record is None:
            raise TaskNotFoundError(f"任务不存在: {task_id}")
        return record

    def get_result_zip(self, task_id: str) -> Path:
        """获取已完成的任务 ZIP 结果包路径，未完成或失败时抛出 TaskNotCompletedError。"""
        record = self.get_task(task_id)
        if record.status != TaskStatus.COMPLETED:
            raise TaskNotCompletedError(
                f"任务尚未完成（当前状态: {record.status.value}）"
            )
        if record.zip_path is None or not record.zip_path.exists():
            raise TaskNotCompletedError("任务结果文件不存在")
        return record.zip_path

    async def delete_task(self, task_id: str) -> bool:
        """显式清理任务状态记录与其独立临时工作目录。"""
        record = self._tasks.pop(task_id, None)
        if record is None:
            return False

        if record.async_task is not None and not record.async_task.done():
            record.async_task.cancel()
            try:
                await record.async_task
            except (asyncio.CancelledError, Exception):
                pass

        if record.work_dir.exists():
            shutil.rmtree(record.work_dir, ignore_errors=True)
        logger.info("[%s] 已清理任务临时目录与状态记录", task_id)
        return True
