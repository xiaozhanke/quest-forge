"""Doc Worker REST API 集成测试（鉴权、解析流、ZIP 结果包、异常分支与清理）。"""

import asyncio
import io
import os
import shutil
import tempfile
import time
import unittest
import zipfile
from pathlib import Path

from docx import Document
from docx.shared import Inches
from fastapi.testclient import TestClient

from app.core.security import DEFAULT_INTERNAL_TOKEN
from app.main import app
from app.services.task_manager import TaskManager

# 最小合法 1x1 PNG 二进制数据
_PNG_1X1_BYTES = (
    b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01"
    b"\x08\x02\x00\x00\x00\x90wS\xde\x00\x00\x00\x0cIDATx\x9cc\xf8\xcf\xc0"
    b"\x00\x00\x03\x01\x01\x00\x18\xdd\x8d\xb0\x00\x00\x00\x00IEND\xaeB`\x82"
)


async def _mock_pdf_parser(file_path: str, output_dir: str) -> tuple[str, Path]:
    """模拟 MinerU PDF 解析：产出相对路径图片与本地图片文件。"""
    out = Path(output_dir)
    img_dir = out / "hybrid_ocr" / "images"
    img_dir.mkdir(parents=True, exist_ok=True)
    (img_dir / "fig_pdf_1.png").write_bytes(_PNG_1X1_BYTES)

    md = (
        "# 模拟 PDF 试卷\n\n"
        "1. 观察下图完成填空：\n\n"
        "![题图1](/tmp/abs/ignored/fig_pdf_1.png)\n"
    )
    return md, img_dir


async def _mock_docx_parser(file_path: str, output_dir: str) -> tuple[str, Path]:
    """模拟 Pandoc DOCX 解析：产出图片与伪路径用于验证统一归集。"""
    out = Path(output_dir)
    img_dir = out / "images"
    img_dir.mkdir(parents=True, exist_ok=True)
    (img_dir / "fig_docx_1.png").write_bytes(_PNG_1X1_BYTES)

    md = (
        "# 模拟 DOCX 试卷\n\n"
        "1. 生态系统的核心成分是______。\n\n"
        "![](media/fig_docx_1.png)\n"
    )
    return md, img_dir


async def _failing_parser(file_path: str, output_dir: str) -> tuple[str, Path]:
    """模拟解析器抛出异常的场景。"""
    raise RuntimeError("模拟文档损坏导致解析失败")


class TestWorkerApi(unittest.TestCase):
    """验证 /api/v1/tasks/** 全部端点的契约与状态流转。"""

    def setUp(self) -> None:
        self.temp_dir = Path(tempfile.mkdtemp(prefix="doc_worker_api_test_"))
        self.headers = {"X-Internal-Token": DEFAULT_INTERNAL_TOKEN}
        self.manager = TaskManager(
            max_concurrency=2,
            work_root=self.temp_dir,
            pdf_parser=_mock_pdf_parser,
            docx_parser=_mock_docx_parser,
        )
        app.state.task_manager = self.manager
        self.client = TestClient(app)
        self.client.__enter__()

    def tearDown(self) -> None:
        self.client.__exit__(None, None, None)
        app.state.task_manager = None
        shutil.rmtree(self.temp_dir, ignore_errors=True)

    def _poll_until_terminal(self, task_id: str, timeout: float = 5.0) -> dict:
        """轮询任务状态直到 COMPLETED 或 FAILED。"""
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            resp = self.client.get(f"/api/v1/tasks/{task_id}", headers=self.headers)
            self.assertEqual(resp.status_code, 200)
            payload = resp.json()
            if payload["status"] in ("COMPLETED", "FAILED"):
                return payload
            time.sleep(0.02)
        self.fail(f"任务 {task_id} 在 {timeout}s 内未进入终态")

    def test_internal_token_authentication(self) -> None:
        """验证缺失/错误 X-Internal-Token 被拒绝，以及环境变量覆盖生效。"""
        files = {"file": ("paper.pdf", b"%PDF-1.4 mock", "application/pdf")}

        # 缺失 Token -> 401
        resp_missing = self.client.post("/api/v1/tasks/parse", files=files, data={"file_type": "pdf"})
        self.assertEqual(resp_missing.status_code, 401)

        # 错误 Token -> 403
        resp_wrong = self.client.post(
            "/api/v1/tasks/parse",
            files=files,
            data={"file_type": "pdf"},
            headers={"X-Internal-Token": "wrong-token"},
        )
        self.assertEqual(resp_wrong.status_code, 403)

        # 动态环境变量覆盖 Token
        old_token = os.environ.get("INTERNAL_TOKEN")
        os.environ["INTERNAL_TOKEN"] = "custom-secret-token"
        try:
            resp_old = self.client.get("/api/v1/tasks/nonexistent", headers=self.headers)
            self.assertEqual(resp_old.status_code, 403)

            resp_custom = self.client.get(
                "/api/v1/tasks/nonexistent",
                headers={"X-Internal-Token": "custom-secret-token"},
            )
            self.assertEqual(resp_custom.status_code, 404)
        finally:
            if old_token is None:
                os.environ.pop("INTERNAL_TOKEN", None)
            else:
                os.environ["INTERNAL_TOKEN"] = old_token

    def test_unsupported_extension_returns_400(self) -> None:
        """不支持的扩展名或空文件应返回 400。"""
        resp_txt = self.client.post(
            "/api/v1/tasks/parse",
            files={"file": ("notes.txt", b"hello", "text/plain")},
            data={"file_type": "txt"},
            headers=self.headers,
        )
        self.assertEqual(resp_txt.status_code, 400)

        resp_mismatch = self.client.post(
            "/api/v1/tasks/parse",
            files={"file": ("notes.txt", b"hello", "text/plain")},
            data={"file_type": "pdf"},
            headers=self.headers,
        )
        self.assertEqual(resp_mismatch.status_code, 400)

        resp_empty = self.client.post(
            "/api/v1/tasks/parse",
            files={"file": ("empty.pdf", b"", "application/pdf")},
            data={"file_type": "pdf"},
            headers=self.headers,
        )
        self.assertEqual(resp_empty.status_code, 400)

    def test_pdf_and_docx_full_lifecycle_and_zip_contract(self) -> None:
        """测试上传 .pdf / .docx -> 轮询状态 -> 拉取 ZIP 解压校验 -> DELETE 清理。"""
        cases = [
            ("sample.pdf", b"%PDF-1.4 fake", "pdf", "fig_pdf_1.png"),
            ("sample.docx", b"PK\x03\x04 fake", "docx", "fig_docx_1.png"),
        ]

        for filename, content, file_type, expected_img in cases:
            with self.subTest(file_type=file_type):
                submit_resp = self.client.post(
                    "/api/v1/tasks/parse",
                    files={"file": (filename, content, "application/octet-stream")},
                    data={"file_type": file_type},
                    headers=self.headers,
                )
                self.assertEqual(submit_resp.status_code, 202)
                task_id = submit_resp.json()["taskId"]
                self.assertTrue(task_id)

                status_payload = self._poll_until_terminal(task_id)
                self.assertEqual(status_payload["status"], "COMPLETED")
                self.assertEqual(status_payload["progress"], 100)
                self.assertIsNone(status_payload["error"])

                # 拉取 ZIP 结果包
                zip_resp = self.client.get(f"/api/v1/tasks/{task_id}/result", headers=self.headers)
                self.assertEqual(zip_resp.status_code, 200)
                self.assertIn("application/zip", zip_resp.headers.get("content-type", ""))

                with zipfile.ZipFile(io.BytesIO(zip_resp.content), "r") as zf:
                    names = zf.namelist()
                    self.assertIn("content.md", names)
                    self.assertIn(f"images/{expected_img}", names)

                    md_text = zf.read("content.md").decode("utf-8")
                    self.assertIn(f"(images/{expected_img})", md_text)
                    self.assertNotIn("/tmp/abs/", md_text)
                    self.assertNotIn("media/", md_text)

                    img_bytes = zf.read(f"images/{expected_img}")
                    self.assertEqual(img_bytes, _PNG_1X1_BYTES)

                # 清理前临时目录存在
                task_dir = self.temp_dir / task_id
                self.assertTrue(task_dir.exists())

                # DELETE 显式清理
                del_resp = self.client.delete(f"/api/v1/tasks/{task_id}", headers=self.headers)
                self.assertEqual(del_resp.status_code, 200)
                self.assertEqual(del_resp.json(), {"taskId": task_id, "deleted": True})
                self.assertFalse(task_dir.exists())

                # 清理后再次查询返回 404
                after_del = self.client.get(f"/api/v1/tasks/{task_id}", headers=self.headers)
                self.assertEqual(after_del.status_code, 404)

    def test_result_before_completion_returns_409(self) -> None:
        """任务未完成时拉取结果应返回 409 Conflict。"""
        gate = asyncio.Event()

        async def slow_parser(file_path: str, output_dir: str) -> tuple[str, Path]:
            await gate.wait()
            img_dir = Path(output_dir) / "images"
            img_dir.mkdir(parents=True, exist_ok=True)
            return "# done", img_dir

        self.manager.set_parsers(docx_parser=slow_parser)

        submit_resp = self.client.post(
            "/api/v1/tasks/parse",
            files={"file": ("slow.docx", b"PK\x03\x04", "application/octet-stream")},
            data={"file_type": "docx"},
            headers=self.headers,
        )
        self.assertEqual(submit_resp.status_code, 202)
        task_id = submit_resp.json()["taskId"]

        # 任务阻塞在 slow_parser，结果接口必须返回 409
        result_resp = self.client.get(f"/api/v1/tasks/{task_id}/result", headers=self.headers)
        self.assertEqual(result_resp.status_code, 409)

        # 清理阻塞中的任务
        del_resp = self.client.delete(f"/api/v1/tasks/{task_id}", headers=self.headers)
        self.assertEqual(del_resp.status_code, 200)

    def test_failed_task_returns_failed_status_and_error_message(self) -> None:
        """解析异常分支应将状态置为 FAILED 并记录错误信息，拉取结果返回 409。"""
        self.manager.set_parsers(pdf_parser=_failing_parser)

        submit_resp = self.client.post(
            "/api/v1/tasks/parse",
            files={"file": ("broken.pdf", b"%PDF-broken", "application/pdf")},
            data={"file_type": "pdf"},
            headers=self.headers,
        )
        self.assertEqual(submit_resp.status_code, 202)
        task_id = submit_resp.json()["taskId"]

        status_payload = self._poll_until_terminal(task_id)
        self.assertEqual(status_payload["status"], "FAILED")
        self.assertIn("模拟文档损坏导致解析失败", status_payload["error"] or "")

        result_resp = self.client.get(f"/api/v1/tasks/{task_id}/result", headers=self.headers)
        self.assertEqual(result_resp.status_code, 409)

    def test_real_pandoc_docx_end_to_end_without_http_callback(self) -> None:
        """使用真实 PandocService 转换包含图片与下划线空位的真实 DOCX 文档。"""
        # 使用真实默认的 PandocService（注入 None 回退到默认无状态 PandocService）
        real_manager = TaskManager(max_concurrency=2, work_root=self.temp_dir)
        app.state.task_manager = real_manager

        # 动态生成一个包含下划线空格和内嵌 PNG 图片的真实 .docx
        docx_buffer = io.BytesIO()
        img_file = self.temp_dir / "embedded.png"
        img_file.write_bytes(_PNG_1X1_BYTES)

        doc = Document()
        p = doc.add_paragraph("1. 下划线填空测试：")
        underline_run = p.add_run("      ")
        underline_run.underline = True
        doc.add_picture(str(img_file), width=Inches(1.0))
        doc.save(docx_buffer)

        submit_resp = self.client.post(
            "/api/v1/tasks/parse",
            files={"file": ("real_exam.docx", docx_buffer.getvalue(), "application/vnd.openxmlformats-officedocument.wordprocessingml.document")},
            data={"file_type": "docx"},
            headers=self.headers,
        )
        self.assertEqual(submit_resp.status_code, 202)
        task_id = submit_resp.json()["taskId"]

        status_payload = self._poll_until_terminal(task_id, timeout=10.0)
        self.assertEqual(status_payload["status"], "COMPLETED", msg=f"任务失败: {status_payload}")

        zip_resp = self.client.get(f"/api/v1/tasks/{task_id}/result", headers=self.headers)
        self.assertEqual(zip_resp.status_code, 200)

        with zipfile.ZipFile(io.BytesIO(zip_resp.content), "r") as zf:
            names = zf.namelist()
            self.assertIn("content.md", names)
            image_entries = [n for n in names if n.startswith("images/") and not n.endswith("/")]
            self.assertGreaterEqual(len(image_entries), 1)

            md_text = zf.read("content.md").decode("utf-8")
            self.assertIn("______", md_text.replace("\\_", "_"))
            self.assertIn("](images/", md_text)


if __name__ == "__main__":
    unittest.main()
