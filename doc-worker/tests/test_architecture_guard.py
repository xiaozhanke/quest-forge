"""使用 Python AST 对 doc-worker/app 进行静态架构边界守护测试。"""

import ast
import unittest
from pathlib import Path

APP_ROOT = Path(__file__).resolve().parent.parent / "app"

FORBIDDEN_LLM_MODULES = {"openai", "deepseek"}
FORBIDDEN_OCR_MODULES = {"mineru"}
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
                            FORBIDDEN_OCR_MODULES,
                            msg=f"{py_file} 违规导入已移除的 MinerU 依赖: {alias.name}",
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
                        FORBIDDEN_OCR_MODULES,
                        msg=f"{py_file} 违规导入已移除的 MinerU 依赖: {node.module}",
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

    def test_legacy_llm_mineru_and_paper_files_removed(self) -> None:
        """确保旧版 llm_service.py、mineru_service.py、schemas/paper.py、api/paper.py 已彻底删除，且 requirements.txt 不含 mineru。"""
        self.assertFalse((APP_ROOT / "services" / "llm_service.py").exists())
        self.assertFalse((APP_ROOT / "services" / "mineru_service.py").exists())
        self.assertFalse((APP_ROOT / "schemas" / "paper.py").exists())
        self.assertFalse((APP_ROOT / "api" / "paper.py").exists())

        requirements_path = APP_ROOT.parent / "requirements.txt"
        self.assertTrue(requirements_path.exists())
        requirements_text = requirements_path.read_text(encoding="utf-8").lower()
        self.assertNotIn("mineru", requirements_text)


if __name__ == "__main__":
    unittest.main()
