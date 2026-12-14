"""基于无头 LibreOffice 的无状态 DOCX 转 PDF 服务。"""

import asyncio
import logging
import os
import shutil
import tempfile
from pathlib import Path
from typing import Awaitable, Callable, Optional
from weakref import WeakKeyDictionary
from xml.sax.saxutils import escape as xml_escape

logger = logging.getLogger(__name__)

ConverterFn = Callable[[bytes, str], Awaitable[bytes]]


class LibreOfficeUnavailableError(RuntimeError):
    """宿主机未安装 LibreOffice 或可执行文件不可用。"""


class LibreOfficeTimeoutError(TimeoutError):
    """LibreOffice 文档转换超时。"""


class LibreOfficeConversionError(RuntimeError):
    """LibreOffice 文档转换执行失败。"""


def _default_max_concurrency() -> int:
    """获取 LibreOffice 默认最大并发转换数（缺省为 4）。"""
    raw = os.getenv("LIBREOFFICE_MAX_CONCURRENCY", "4")
    try:
        return max(1, int(raw))
    except ValueError:
        return 4


def _default_timeout_seconds() -> int:
    """获取 LibreOffice 单次转换默认超时秒数（缺省为 120s）。"""
    raw = os.getenv("LIBREOFFICE_TIMEOUT_SECONDS", "120")
    try:
        return max(10, int(raw))
    except ValueError:
        return 120


def resolve_libreoffice_bin() -> str:
    """按环境变量、系统 PATH 及 macOS 标准安装路径探测 LibreOffice 可执行文件。"""
    configured = os.getenv("LIBREOFFICE_BIN", "").strip()
    if configured:
        if os.path.isfile(configured) and os.access(configured, os.X_OK):
            return configured
        located = shutil.which(configured)
        if located:
            return located
        raise LibreOfficeUnavailableError(
            f"环境变量 LIBREOFFICE_BIN 指向的可执行文件不存在或不可执行: {configured}"
        )

    for candidate in ("soffice", "libreoffice"):
        located = shutil.which(candidate)
        if located:
            return located

    mac_default = "/Applications/LibreOffice.app/Contents/MacOS/soffice"
    if os.path.isfile(mac_default) and os.access(mac_default, os.X_OK):
        return mac_default

    raise LibreOfficeUnavailableError(
        "未检测到 LibreOffice（soffice/libreoffice），无法执行 DOCX 转 PDF；"
        "请先安装 LibreOffice 或设置环境变量 LIBREOFFICE_BIN"
    )


def _collect_system_font_dirs(soffice_bin: str) -> list[str]:
    """收集宿主机与 LibreOffice 安装包内可用的字体目录，确保 headless 下正确加载 CJK 字体。"""
    soffice_path = Path(soffice_bin).resolve()
    candidates = [
        Path("/System/Library/Fonts"),
        Path("/System/Library/Fonts/Supplemental"),
        Path("/Library/Fonts"),
        Path.home() / "Library" / "Fonts",
        Path("/usr/share/fonts"),
        Path("/usr/local/share/fonts"),
        Path.home() / ".local" / "share" / "fonts",
        Path.home() / ".fonts",
        soffice_path.parent.parent / "Resources" / "fonts",
        soffice_path.parent.parent / "share" / "fonts",
    ]
    seen: set[str] = set()
    existing: list[str] = []
    for candidate in candidates:
        resolved = str(candidate)
        if resolved not in seen and candidate.is_dir():
            seen.add(resolved)
            existing.append(resolved)
    return existing


def build_libreoffice_env(soffice_bin: str) -> dict[str, str]:
    """
    构建无头 LibreOffice 子进程环境变量。

    解决 macOS 等环境下自带 Fontconfig 未扫描系统字体目录导致的中文渲染空白问题。
    """
    env = os.environ.copy()
    if not env.get("LANG") or env.get("LANG") in ("C", "POSIX"):
        env["LANG"] = "C.UTF-8"

    if env.get("FONTCONFIG_FILE"):
        return env

    font_dirs = _collect_system_font_dirs(soffice_bin)
    if not font_dirs:
        return env

    fc_root = Path(tempfile.gettempdir()) / "quest-forge-fontconfig"
    fc_cache = fc_root / "cache"
    fc_root.mkdir(parents=True, exist_ok=True)
    fc_cache.mkdir(parents=True, exist_ok=True)

    dir_entries = "\n".join(f"  <dir>{xml_escape(d)}</dir>" for d in font_dirs)
    conf_content = (
        '<?xml version="1.0"?>\n'
        '<!DOCTYPE fontconfig SYSTEM "urn:fontconfig:fonts.dtd">\n'
        "<fontconfig>\n"
        f"{dir_entries}\n"
        f"  <cachedir>{xml_escape(str(fc_cache))}</cachedir>\n"
        "</fontconfig>\n"
    )

    conf_path = fc_root / "fonts.conf"
    if not conf_path.exists() or conf_path.read_text(encoding="utf-8") != conf_content:
        tmp_conf = fc_root / f".fonts.conf.{os.getpid()}"
        tmp_conf.write_text(conf_content, encoding="utf-8")
        os.replace(tmp_conf, conf_path)

    env["FONTCONFIG_FILE"] = str(conf_path)
    return env


class LibreOfficeService:
    """无状态 DOCX 转 PDF 服务，每次转换使用独立临时工作目录与独立配置目录。"""

    def __init__(
        self,
        max_concurrency: Optional[int] = None,
        timeout_seconds: Optional[int] = None,
        converter: Optional[ConverterFn] = None,
    ) -> None:
        self._max_concurrency = (
            max(1, max_concurrency)
            if max_concurrency is not None
            else _default_max_concurrency()
        )
        self._timeout_seconds = (
            max(10, timeout_seconds)
            if timeout_seconds is not None
            else _default_timeout_seconds()
        )
        self._converter = converter
        self._loop_semaphores: WeakKeyDictionary[asyncio.AbstractEventLoop, asyncio.Semaphore] = (
            WeakKeyDictionary()
        )

    def _get_semaphore(self) -> asyncio.Semaphore:
        """获取绑定到当前运行事件循环的有界信号量。"""
        loop = asyncio.get_running_loop()
        semaphore = self._loop_semaphores.get(loop)
        if semaphore is None:
            semaphore = asyncio.Semaphore(self._max_concurrency)
            self._loop_semaphores[loop] = semaphore
        return semaphore

    async def convert_docx_to_pdf(self, docx_bytes: bytes, filename: str = "document.docx") -> bytes:
        """
        将 DOCX 二进制流无状态转换为 PDF 二进制流。

        每次调用创建独立的临时目录与 LibreOffice UserInstallation 配置目录，转换完成后立即清理。
        """
        if not docx_bytes:
            raise ValueError("上传的 DOCX 文件内容不能为空")

        if self._converter is not None:
            async with self._get_semaphore():
                return await self._converter(docx_bytes, filename)

        soffice_bin = resolve_libreoffice_bin()
        async with self._get_semaphore():
            return await self._run_soffice_conversion(soffice_bin, docx_bytes, filename)

    async def _run_soffice_conversion(
        self,
        soffice_bin: str,
        docx_bytes: bytes,
        filename: str,
    ) -> bytes:
        """在独立临时目录内调用无头 LibreOffice 完成 DOCX 到 PDF 的格式固定转换。"""
        tmp_dir = Path(tempfile.mkdtemp(prefix="qf-lo-"))
        process: Optional[asyncio.subprocess.Process] = None
        try:
            in_dir = tmp_dir / "in"
            out_dir = tmp_dir / "out"
            profile_dir = tmp_dir / "lo_profile"
            in_dir.mkdir(parents=True, exist_ok=True)
            out_dir.mkdir(parents=True, exist_ok=True)
            profile_dir.mkdir(parents=True, exist_ok=True)

            safe_stem = Path(filename).stem if filename else "document"
            safe_stem = "".join(ch if ch.isalnum() or ch in ("-", "_") else "_" for ch in safe_stem).strip("_")
            if not safe_stem:
                safe_stem = "document"

            input_path = in_dir / f"{safe_stem}.docx"
            input_path.write_bytes(docx_bytes)

            cmd = [
                soffice_bin,
                "--headless",
                "--nologo",
                "--nodefault",
                "--nofirststartwizard",
                f"-env:UserInstallation={profile_dir.as_uri()}",
                "--convert-to",
                "pdf",
                "--outdir",
                str(out_dir),
                str(input_path),
            ]
            logger.info("开始调用 LibreOffice 转换 DOCX 到 PDF: [file=%s, bin=%s]", input_path.name, soffice_bin)

            process = await asyncio.create_subprocess_exec(
                *cmd,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
                env=build_libreoffice_env(soffice_bin),
            )

            try:
                stdout, stderr = await asyncio.wait_for(
                    process.communicate(),
                    timeout=self._timeout_seconds,
                )
            except asyncio.TimeoutError as exc:
                if process.returncode is None:
                    process.kill()
                    await process.wait()
                raise LibreOfficeTimeoutError(
                    f"LibreOffice DOCX 转 PDF 超时（>{self._timeout_seconds}s）"
                ) from exc

            if process.returncode != 0:
                stderr_text = stderr.decode("utf-8", errors="replace").strip()
                stdout_text = stdout.decode("utf-8", errors="replace").strip()
                detail = stderr_text or stdout_text or f"退出码 {process.returncode}"
                raise LibreOfficeConversionError(f"LibreOffice DOCX 转 PDF 失败: {detail}")

            expected_pdf = out_dir / f"{safe_stem}.pdf"
            if not expected_pdf.exists():
                pdf_candidates = sorted(out_dir.glob("*.pdf"))
                if not pdf_candidates:
                    raise LibreOfficeConversionError("LibreOffice 转换完成但未生成 PDF 文件")
                expected_pdf = pdf_candidates[0]

            pdf_bytes = expected_pdf.read_bytes()
            if not pdf_bytes:
                raise LibreOfficeConversionError("LibreOffice 生成的 PDF 文件为空")

            logger.info("LibreOffice DOCX 转 PDF 完成: [pdfBytes=%d]", len(pdf_bytes))
            return pdf_bytes
        finally:
            if process is not None and process.returncode is None:
                try:
                    process.kill()
                    await process.wait()
                except ProcessLookupError:
                    pass
            shutil.rmtree(tmp_dir, ignore_errors=True)
