"""使用 Python AST 对 ai-service/app 进行静态架构边界守护测试。"""

import ast
import unittest
from pathlib import Path

APP_ROOT = Path(__file__).resolve().parent.parent / "app"

FORBIDDEN_LLM_MODULES = {"openai", "deepseek"}
FORBIDDEN_DB_MODULES = {
    "psycopg",
    "psycopg2",
    "asyncpg",
    "sqlalchemy",
    "sqlmodel",
    "pymysql",
    "mysql",
    "pymongo",
    "motor",
    "sqlite3",
    "aiosqlite",
}
FORBIDDEN_HTTP_CLIENT_MODULES = {"httpx", "requests", "aiohttp"}


class TestArchitectureGuard(unittest.TestCase):
    """确保 Doc Worker 保持纯无状态、去 LLM 化、零业务与零数据库耦合。"""

    def _iter_app_py_files(self) -> list[Path]:
        files = sorted(APP_ROOT.rglob("*.py"))
        self.assertTrue(files, f"未在 {APP_ROOT} 下扫描到任何 Python 文件")
        return files

    def test_no_llm_db_or_reverse_http_imports(self) -> None:
        """AST 静态检查：禁止导入 openai/deepseek、数据库驱动以及反向 HTTP 客户端。"""
        for py_file in self._iter_app_py_files():
            source = py_file.read_text(encoding="utf-8")
            tree = ast.parse(source, filename=str(py_file))

            for node in ast.walk(tree):
                if isinstance(node, ast.Import):
                    for alias in node.names:
                        top_module = alias.name.split(".")[0].lower()
                        self.assertNotIn(
                            top_module,
                            FORBIDDEN_LLM_MODULES,
                            msg=f"{py_file} 违规导入 LLM SDK: {alias.name}",
                        )
                        self.assertNotIn(
                            top_module,
                            FORBIDDEN_DB_MODULES,
                            msg=f"{py_file} 违规导入数据库驱动: {alias.name}",
                        )
                        self.assertNotIn(
                            top_module,
                            FORBIDDEN_HTTP_CLIENT_MODULES,
                            msg=f"{py_file} 违规导入反向回调 HTTP 客户端: {alias.name}",
                        )
                elif isinstance(node, ast.ImportFrom) and node.module:
                    top_module = node.module.split(".")[0].lower()
                    self.assertNotIn(
                        top_module,
                        FORBIDDEN_LLM_MODULES,
                        msg=f"{py_file} 违规导入 LLM SDK: {node.module}",
                    )
                    self.assertNotIn(
                        top_module,
                        FORBIDDEN_DB_MODULES,
                        msg=f"{py_file} 违规导入数据库驱动: {node.module}",
                    )
                    self.assertNotIn(
                        top_module,
                        FORBIDDEN_HTTP_CLIENT_MODULES,
                        msg=f"{py_file} 违规导入反向回调 HTTP 客户端: {node.module}",
                    )

    def test_no_api_key_business_fields_or_parameters(self) -> None:
        """AST 静态检查：禁止出现 api_key 字段、参数、属性或变量。"""
        for py_file in self._iter_app_py_files():
            source = py_file.read_text(encoding="utf-8")
            tree = ast.parse(source, filename=str(py_file))

            for node in ast.walk(tree):
                if isinstance(node, ast.Name):
                    self.assertNotEqual(
                        node.id.lower(),
                        "api_key",
                        msg=f"{py_file} 中不得存在 api_key 变量或引用",
                    )
                elif isinstance(node, ast.Attribute):
                    self.assertNotEqual(
                        node.attr.lower(),
                        "api_key",
                        msg=f"{py_file} 中不得存在 api_key 属性",
                    )
                elif isinstance(node, ast.arg):
                    self.assertNotEqual(
                        node.arg.lower(),
                        "api_key",
                        msg=f"{py_file} 中不得存在 api_key 函数参数",
                    )
                elif isinstance(node, ast.Constant) and isinstance(node.value, str):
                    self.assertNotIn(
                        "api_key",
                        node.value.lower(),
                        msg=f"{py_file} 字符串常量不得包含 api_key",
                    )

    def test_mineru_service_has_no_instance_state_attributes(self) -> None:
        """AST 与运行时检查：MineruService 禁止包含 _images_dir 或 upload_api_url 实例属性。"""
        mineru_path = APP_ROOT / "services" / "mineru_service.py"
        self.assertTrue(mineru_path.exists())
        tree = ast.parse(mineru_path.read_text(encoding="utf-8"), filename=str(mineru_path))

        mineru_class_node = None
        for node in tree.body:
            if isinstance(node, ast.ClassDef) and node.name == "MineruService":
                mineru_class_node = node
                break

        self.assertIsNotNone(mineru_class_node, "未找到 MineruService 类定义")

        forbidden_attrs = {"_images_dir", "upload_api_url"}
        for node in ast.walk(mineru_class_node):
            if isinstance(node, ast.Attribute) and isinstance(node.value, ast.Name) and node.value.id == "self":
                self.assertNotIn(
                    node.attr,
                    forbidden_attrs,
                    msg=f"MineruService 仍存在禁止的实例状态属性: self.{node.attr}",
                )
            elif isinstance(node, ast.FunctionDef) and node.name == "process_images_in_markdown":
                self.fail("MineruService 不得再保留 process_images_in_markdown 反向上传方法")
            elif isinstance(node, ast.AsyncFunctionDef) and node.name == "process_images_in_markdown":
                self.fail("MineruService 不得再保留 process_images_in_markdown 反向上传方法")

        # 运行时无参实例化检查
        from app.services.mineru_service import MineruService

        instance = MineruService()
        self.assertFalse(hasattr(instance, "_images_dir"))
        self.assertFalse(hasattr(instance, "upload_api_url"))
        self.assertEqual(instance.__dict__, {})

    def test_legacy_llm_and_paper_files_removed(self) -> None:
        """确保旧版 llm_service.py、schemas/paper.py、api/paper.py 已彻底删除。"""
        self.assertFalse((APP_ROOT / "services" / "llm_service.py").exists())
        self.assertFalse((APP_ROOT / "schemas" / "paper.py").exists())
        self.assertFalse((APP_ROOT / "api" / "paper.py").exists())


if __name__ == "__main__":
    unittest.main()
