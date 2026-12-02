"""DOCX 转 PDF 转换端点（/api/v1/convert/docx-to-pdf）单元测试。"""

import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from fastapi.testclient import TestClient

from app.core.security import DEFAULT_INTERNAL_TOKEN
from app.main import app
from app.services.libreoffice_service import (
    LibreOfficeConversionError,
    LibreOfficeService,
    LibreOfficeTimeoutError,
    LibreOfficeUnavailableError,
    build_libreoffice_env,
    resolve_libreoffice_bin,
)


class TestConvertApi(unittest.TestCase):
    """验证无状态 LibreOffice DOCX 转 PDF 接口契约与异常映射。"""

    def setUp(self) -> None:
        self.headers = {"X-Internal-Token": DEFAULT_INTERNAL_TOKEN}
        self.client = TestClient(app)
        self.client.__enter__()

    def tearDown(self) -> None:
        self.client.__exit__(None, None, None)
        app.state.libreoffice_service = None

    def test_auth_required_for_convert_endpoint(self) -> None:
        """缺少或错误的 X-Internal-Token 必须被拒绝。"""
        files = {
            "file": (
                "paper.docx",
                b"PK\x03\x04 mock docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            )
        }
        resp_missing = self.client.post("/api/v1/convert/docx-to-pdf", files=files)
        self.assertEqual(resp_missing.status_code, 401)

        resp_wrong = self.client.post(
            "/api/v1/convert/docx-to-pdf",
            files=files,
            headers={"X-Internal-Token": "invalid-token"},
        )
        self.assertEqual(resp_wrong.status_code, 403)

    def test_invalid_extension_or_empty_file_returns_400(self) -> None:
        """非 .docx 文件或空文件应返回 400。"""
        resp_pdf = self.client.post(
            "/api/v1/convert/docx-to-pdf",
            files={"file": ("paper.pdf", b"%PDF-1.4", "application/pdf")},
            headers=self.headers,
        )
        self.assertEqual(resp_pdf.status_code, 400)

        resp_empty = self.client.post(
            "/api/v1/convert/docx-to-pdf",
            files={"file": ("empty.docx", b"", "application/octet-stream")},
            headers=self.headers,
        )
        self.assertEqual(resp_empty.status_code, 400)

    def test_convert_docx_to_pdf_success(self) -> None:
        """注入成功转换器时返回 application/pdf 二进制流。"""
        expected_pdf = b"%PDF-1.4\n%fake-converted-content\n"

        async def mock_converter(docx_bytes: bytes, filename: str) -> bytes:
            self.assertTrue(docx_bytes.startswith(b"PK"))
            self.assertEqual(filename, "exam.docx")
            return expected_pdf

        app.state.libreoffice_service = LibreOfficeService(converter=mock_converter)

        resp = self.client.post(
            "/api/v1/convert/docx-to-pdf",
            files={
                "file": (
                    "exam.docx",
                    b"PK\x03\x04 real-docx-bytes",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                )
            },
            headers=self.headers,
        )
        self.assertEqual(resp.status_code, 200)
        self.assertIn("application/pdf", resp.headers.get("content-type", ""))
        self.assertEqual(resp.content, expected_pdf)

    def test_error_status_mapping_when_libreoffice_unavailable_timeout_or_failed(self) -> None:
        """验证未安装(503)、超时(504)与转换异常(500)的状态码映射。"""
        files = {
            "file": (
                "exam.docx",
                b"PK\x03\x04 docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            )
        }

        async def unavailable(_bytes: bytes, _name: str) -> bytes:
            raise LibreOfficeUnavailableError("未检测到 LibreOffice")

        app.state.libreoffice_service = LibreOfficeService(converter=unavailable)
        resp_503 = self.client.post("/api/v1/convert/docx-to-pdf", files=files, headers=self.headers)
        self.assertEqual(resp_503.status_code, 503)

        async def timeout(_bytes: bytes, _name: str) -> bytes:
            raise LibreOfficeTimeoutError("转换超时")

        app.state.libreoffice_service = LibreOfficeService(converter=timeout)
        resp_504 = self.client.post("/api/v1/convert/docx-to-pdf", files=files, headers=self.headers)
        self.assertEqual(resp_504.status_code, 504)

        async def failed(_bytes: bytes, _name: str) -> bytes:
            raise LibreOfficeConversionError("退出码 1")

        app.state.libreoffice_service = LibreOfficeService(converter=failed)
        resp_500 = self.client.post("/api/v1/convert/docx-to-pdf", files=files, headers=self.headers)
        self.assertEqual(resp_500.status_code, 500)

    def test_resolve_libreoffice_bin_missing_raises_unavailable_error(self) -> None:
        """当 PATH 与默认路径均无 LibreOffice 时应抛出 LibreOfficeUnavailableError。"""
        with (
            patch.dict(os.environ, {"LIBREOFFICE_BIN": ""}, clear=False),
            patch("app.services.libreoffice_service.shutil.which", return_value=None),
            patch("app.services.libreoffice_service.os.path.isfile", return_value=False),
        ):
            with self.assertRaises(LibreOfficeUnavailableError):
                resolve_libreoffice_bin()

    def test_subprocess_cleanup_removes_temp_dir_on_failure(self) -> None:
        """即使子进程返回非零退出码，临时目录也必须被清理。"""
        created_dirs: list[Path] = []
        orig_mkdtemp = tempfile.mkdtemp

        def tracking_mkdtemp(*args, **kwargs) -> str:
            path = orig_mkdtemp(*args, **kwargs)
            created_dirs.append(Path(path))
            return path

        class FakeProc:
            returncode = 1

            async def communicate(self):
                return b"", b"convert error"

            def kill(self) -> None:
                pass

            async def wait(self) -> int:
                return 1

        async def run_test() -> None:
            service = LibreOfficeService()
            with (
                patch("app.services.libreoffice_service.resolve_libreoffice_bin", return_value="/usr/bin/soffice"),
                patch("app.services.libreoffice_service.tempfile.mkdtemp", side_effect=tracking_mkdtemp),
                patch("app.services.libreoffice_service.asyncio.create_subprocess_exec", return_value=FakeProc()),
            ):
                with self.assertRaises(LibreOfficeConversionError):
                    await service.convert_docx_to_pdf(b"PK\x03\x04 test", "paper.docx")

        import asyncio

        asyncio.run(run_test())
        self.assertEqual(len(created_dirs), 1)
        self.assertFalse(created_dirs[0].exists())

    def test_build_libreoffice_env_generates_and_respects_fontconfig(self) -> None:
        """未设置 FONTCONFIG_FILE 时自动生成含字体目录的 fonts.conf；已设置时保持不变。"""
        with tempfile.TemporaryDirectory() as tmp:
            font_dir = Path(tmp) / "fonts"
            font_dir.mkdir(parents=True, exist_ok=True)
            with (
                patch.dict(os.environ, {"FONTCONFIG_FILE": ""}, clear=False),
                patch("app.services.libreoffice_service._collect_system_font_dirs", return_value=[str(font_dir)]),
            ):
                env = build_libreoffice_env("/Applications/LibreOffice.app/Contents/MacOS/soffice")
                conf_path = Path(env["FONTCONFIG_FILE"])
                self.assertTrue(conf_path.exists())
                conf_xml = conf_path.read_text(encoding="utf-8")
                self.assertIn("<fontconfig>", conf_xml)
                self.assertIn(f"<dir>{font_dir}</dir>", conf_xml)
                self.assertIn("<cachedir>", conf_xml)

        with patch.dict(os.environ, {"FONTCONFIG_FILE": "/custom/fonts.conf"}, clear=False):
            env = build_libreoffice_env("/usr/bin/soffice")
            self.assertEqual(env["FONTCONFIG_FILE"], "/custom/fonts.conf")


if __name__ == "__main__":
    unittest.main()
