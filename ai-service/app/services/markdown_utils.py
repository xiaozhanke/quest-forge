"""Markdown 图片路径规范化与图片目录整理的无状态辅助工具。"""

import re
import shutil
from pathlib import Path
from urllib.parse import unquote

_IMAGE_LINK_PATTERN = re.compile(r'!\[(.*?)\]\((.*?)\)')
_REMOTE_PREFIXES = ("http://", "https://", "data:")


def normalize_markdown_image_paths(markdown_content: str, clear_alt: bool = False) -> str:
    """
    将 Markdown 中的本地图片引用统一规范化为相对路径 `images/<filename>`。

    保留 `http://`、`https://`、`data:` 链接不变。
    """

    def _replace(match: re.Match) -> str:
        alt = "" if clear_alt else match.group(1)
        raw_target = match.group(2).strip()
        if not raw_target:
            return match.group(0)

        lower_target = raw_target.lower()
        if lower_target.startswith(_REMOTE_PREFIXES):
            return match.group(0)

        # 去掉可选 title（如 `path "title"`）以及 query/fragment，统一提取纯文件名
        clean_path = raw_target.split()[0].split("?")[0].split("#")[0]
        clean_path = unquote(clean_path).replace("\\", "/")
        filename = Path(clean_path).name
        if not filename:
            return match.group(0)

        return f"![{alt}](images/{filename})"

    return _IMAGE_LINK_PATTERN.sub(_replace, markdown_content)


def collect_images_to_dir(source_dir: Path, target_images_dir: Path) -> list[Path]:
    """
    将源目录（含嵌套子目录）下的所有文件统一收集到目标 `images/` 目录。

    如文件已在目标路径则跳过复制，返回收集后的目标文件路径列表。
    """
    target_images_dir.mkdir(parents=True, exist_ok=True)
    collected: list[Path] = []

    if not source_dir.exists() or not source_dir.is_dir():
        return collected

    target_resolved = target_images_dir.resolve()
    for item in sorted(source_dir.rglob("*")):
        if not item.is_file() or item.name.startswith("."):
            continue

        dest = target_images_dir / item.name
        if item.resolve() != dest.resolve():
            shutil.copy2(item, dest)
        if dest.resolve().parent == target_resolved:
            collected.append(dest)

    return collected
