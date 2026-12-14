"""Doc Worker 无状态并发隔离与有界信号量测试。"""

import asyncio
import shutil
import tempfile
import unittest
import zipfile
from pathlib import Path

from app.schemas.task import TaskStatus
from app.services.task_manager import TaskManager


class TestStatelessConcurrency(unittest.IsolatedAsyncioTestCase):
    """验证并发任务目录/图片彻底隔离，以及 asyncio.Semaphore 并发限流生效。"""

    async def asyncSetUp(self) -> None:
        self.temp_dir = Path(tempfile.mkdtemp(prefix="doc_worker_conc_test_"))

    async def asyncTearDown(self) -> None:
        shutil.rmtree(self.temp_dir, ignore_errors=True)

    async def test_concurrent_tasks_isolate_directories_and_images(self) -> None:
        """
        并发执行两个任务（输出同名图片 `images/diagram.png` 但字节内容不同），
        验证最终两个任务各自 ZIP 包中的图片与 Markdown 互不污染。
        """

        async def isolated_parser(file_path: str, output_dir: str) -> tuple[str, Path]:
            payload_marker = Path(file_path).read_bytes()
            await asyncio.sleep(0.05)

            img_dir = Path(output_dir) / "images"
            img_dir.mkdir(parents=True, exist_ok=True)
            # 故意写入同名文件 diagram.png，但内容绑定各自输入文件内容
            (img_dir / "diagram.png").write_bytes(b"IMG:" + payload_marker)
            md = f"标记={payload_marker.decode('utf-8')}\n\n![](ignored_prefix/diagram.png)\n"
            return md, img_dir

        manager = TaskManager(
            max_concurrency=2,
            work_root=self.temp_dir,
            docx_parser=isolated_parser,
        )

        task_a = await manager.submit_task(b"TASK_ALPHA", "same_name.docx", "docx")
        task_b = await manager.submit_task(b"TASK_BETA", "same_name.docx", "docx")

        # 等待两个任务完成
        for tid in (task_a, task_b):
            for _ in range(100):
                rec = manager.get_task(tid)
                if rec.status == TaskStatus.COMPLETED:
                    break
                await asyncio.sleep(0.02)
            self.assertEqual(manager.get_task(tid).status, TaskStatus.COMPLETED)

        zip_a = manager.get_result_zip(task_a)
        zip_b = manager.get_result_zip(task_b)
        self.assertNotEqual(zip_a.parent, zip_b.parent)

        with zipfile.ZipFile(zip_a, "r") as zfa, zipfile.ZipFile(zip_b, "r") as zfb:
            self.assertEqual(zfa.read("images/diagram.png"), b"IMG:TASK_ALPHA")
            self.assertEqual(zfb.read("images/diagram.png"), b"IMG:TASK_BETA")
            self.assertIn("标记=TASK_ALPHA", zfa.read("content.md").decode("utf-8"))
            self.assertIn("标记=TASK_BETA", zfb.read("content.md").decode("utf-8"))
            self.assertIn("![](images/diagram.png)", zfa.read("content.md").decode("utf-8"))

    async def test_semaphore_caps_concurrent_execution(self) -> None:
        """设置 max_concurrency=2 并提交 5 个任务，验证同一时刻活跃解析数绝不超过 2。"""
        active_count = 0
        peak_concurrency = 0
        lock = asyncio.Lock()

        async def bounded_parser(file_path: str, output_dir: str) -> tuple[str, Path]:
            nonlocal active_count, peak_concurrency
            async with lock:
                active_count += 1
                peak_concurrency = max(peak_concurrency, active_count)

            try:
                await asyncio.sleep(0.08)
                img_dir = Path(output_dir) / "images"
                img_dir.mkdir(parents=True, exist_ok=True)
                return "# ok", img_dir
            finally:
                async with lock:
                    active_count -= 1

        manager = TaskManager(
            max_concurrency=2,
            work_root=self.temp_dir,
            docx_parser=bounded_parser,
        )

        task_ids = [
            await manager.submit_task(f"doc-{i}".encode("utf-8"), f"doc-{i}.docx", "docx")
            for i in range(5)
        ]

        # 等待全部任务完成
        for tid in task_ids:
            for _ in range(150):
                rec = manager.get_task(tid)
                if rec.status in (TaskStatus.COMPLETED, TaskStatus.FAILED):
                    break
                await asyncio.sleep(0.02)
            self.assertEqual(manager.get_task(tid).status, TaskStatus.COMPLETED)

        self.assertGreaterEqual(peak_concurrency, 2)
        self.assertLessEqual(peak_concurrency, 2)


if __name__ == "__main__":
    unittest.main()
