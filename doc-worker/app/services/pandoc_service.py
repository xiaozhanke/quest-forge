"""基于 Pandoc 与 python-docx 的无状态 Word 转 Markdown 服务。"""

import asyncio
import hashlib
import logging
import os
import re
import shutil
from pathlib import Path
from typing import List
from zipfile import ZipFile

import pypandoc
from docx import Document
from docx.oxml.ns import qn
from lxml import etree

from app.services.markdown_utils import collect_images_to_dir, normalize_markdown_image_paths

logger = logging.getLogger(__name__)


class PandocService:
    """无状态 DOCX 文档转换服务：输出标准化 content.md 与 images/ 目录。"""

    def __init__(self) -> None:
        # 严格保持无状态，不持有上传 URL 或任何任务级状态
        pass

    def _preprocess_docx_underlines(self, file_path: str, work_dir: Path) -> str:
        """
        预处理 Word 文档：将带下划线样式的空格替换为真实下划线字符。

        预处理后的临时文件写入任务独立的 `work_dir` 内，避免并发覆盖。
        """

        def process_runs(runs) -> bool:
            modified = False
            for run in runs:
                if run.underline and run.text and run.text.strip() == "":
                    space_count = len(run.text)
                    underline_count = max(6, space_count)
                    run.text = "_" * underline_count
                    run.underline = False
                    modified = True
            return modified

        try:
            doc = Document(file_path)
            modified = False

            for para in doc.paragraphs:
                if process_runs(para.runs):
                    modified = True

            for table in doc.tables:
                for row in table.rows:
                    for cell in row.cells:
                        for para in cell.paragraphs:
                            if process_runs(para.runs):
                                modified = True

            if modified:
                work_dir.mkdir(parents=True, exist_ok=True)
                temp_path = str(work_dir / f"_preprocessed_{Path(file_path).name}")
                doc.save(temp_path)
                logger.info("预处理下划线完成，临时文件: %s", temp_path)
                return temp_path

            return file_path
        except Exception as exc:
            logger.warning("预处理 docx 失败: %s，使用原文件继续", exc)
            return file_path

    def _extract_floating_images(self, file_path: str, media_dir: str) -> List[dict]:
        """提取文档中的浮动图片信息，并将图片文件复制到指定媒体目录。"""
        try:
            floating_images: List[dict] = []
            os.makedirs(media_dir, exist_ok=True)

            with ZipFile(file_path, "r") as zf:
                doc_xml = zf.read("word/document.xml")
                rels_xml = zf.read("word/_rels/document.xml.rels")

            tree = etree.fromstring(doc_xml)
            rels_tree = etree.fromstring(rels_xml)

            rid_to_file = {}
            rel_tag = ".//{http://schemas.openxmlformats.org/package/2006/relationships}Relationship"
            for rel in rels_tree.findall(rel_tag):
                rid = rel.get("Id")
                target = rel.get("Target") or ""
                if "media/" in target or "image" in target.lower():
                    rid_to_file[rid] = target

            nsmap = {
                "w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main",
                "wp": "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing",
                "a": "http://schemas.openxmlformats.org/drawingml/2006/main",
            }

            paragraphs = tree.findall(".//w:p", namespaces=nsmap)

            def get_context(para_idx: int) -> tuple[str, str]:
                prev_text = ""
                for j in range(para_idx - 1, max(0, para_idx - 5) - 1, -1):
                    p = paragraphs[j]
                    t = "".join(elem.text or "" for elem in p.findall(".//w:t", namespaces=nsmap))
                    if t.strip():
                        prev_text = t.strip()
                        break

                next_text = ""
                for j in range(para_idx + 1, min(len(paragraphs), para_idx + 5)):
                    p = paragraphs[j]
                    t = "".join(elem.text or "" for elem in p.findall(".//w:t", namespaces=nsmap))
                    if t.strip():
                        next_text = t.strip()
                        break

                return prev_text, next_text

            def process_image(para, para_idx: int, blip, source_type: str):
                embed = blip.get("{http://schemas.openxmlformats.org/officeDocument/2006/relationships}embed")
                if not embed or embed not in rid_to_file:
                    return None

                image_path = rid_to_file[embed]
                image_name = image_path.split("/")[-1]
                para_text = "".join(t.text or "" for t in para.findall(".//w:t", namespaces=nsmap))
                prev_text, next_text = get_context(para_idx)

                return {
                    "image_name": image_name,
                    "image_path": image_path,
                    "para_text": para_text.strip()[:100] if para_text else "",
                    "prev_context": prev_text[:80] if prev_text else "",
                    "next_context": next_text[:80] if next_text else "",
                    "para_index": para_idx,
                    "source_type": source_type,
                }

            for para_idx, para in enumerate(paragraphs):
                for anchor in para.findall(".//wp:anchor", namespaces=nsmap):
                    doc_pr = anchor.find(".//wp:docPr", namespaces=nsmap)
                    name = doc_pr.get("name", "") if doc_pr is not None else ""
                    if "文本框" in name:
                        continue

                    group_text_labels = []
                    if "组合" in name:
                        for t in anchor.findall(".//w:t", namespaces=nsmap):
                            if t.text and t.text.strip():
                                group_text_labels.append(t.text.strip())

                    blips = anchor.findall(".//a:blip", namespaces=nsmap)
                    for blip_idx, blip in enumerate(blips):
                        img_info = process_image(para, para_idx, blip, "anchor")
                        if img_info:
                            if group_text_labels:
                                img_info["group_labels"] = group_text_labels
                                img_info["is_grouped"] = True
                                img_info["blip_index"] = blip_idx
                            floating_images.append(img_info)

                for inline in para.findall(".//wp:inline", namespaces=nsmap):
                    blip = inline.find(".//a:blip", namespaces=nsmap)
                    if blip is not None:
                        img_info = process_image(para, para_idx, blip, "inline")
                        if img_info:
                            floating_images.append(img_info)

            if floating_images:
                with ZipFile(file_path, "r") as zf:
                    for img in floating_images:
                        src_path = f"word/{img['image_path'].lstrip('/')}"
                        if not src_path.startswith("word/media/"):
                            src_path = f"word/media/{img['image_name']}"
                        try:
                            img_data = zf.read(src_path)
                            dest_path = os.path.join(media_dir, img["image_name"])
                            if not os.path.exists(dest_path):
                                with open(dest_path, "wb") as f:
                                    f.write(img_data)
                        except KeyError:
                            logger.warning("无法从 docx 提取图片: %s", src_path)

            return floating_images
        except Exception as exc:
            logger.warning("提取浮动图片失败: %s", exc, exc_info=True)
            return []

    def _extract_floating_object_text(self, file_path: str) -> List[dict]:
        """提取被浮动对象遮蔽的段落文本。"""
        try:
            doc = Document(file_path)
            floating_texts: List[dict] = []
            drawing_tag = qn("w:drawing")
            pict_tag = qn("w:pict")
            paragraphs = doc.paragraphs

            for i, para in enumerate(paragraphs):
                para_element = para._element
                has_floating = any(
                    child.tag in (drawing_tag, pict_tag)
                    for child in para_element.iter()
                )
                if not has_floating:
                    continue

                para_text = self._extract_paragraph_pure_text(para_element)
                if not para_text or not para_text.strip():
                    continue

                prev_text = ""
                for j in range(i - 1, -1, -1):
                    t = paragraphs[j].text.strip()
                    if t:
                        prev_text = t
                        break

                next_text = ""
                for j in range(i + 1, len(paragraphs)):
                    t = paragraphs[j].text.strip()
                    if t:
                        next_text = t
                        break

                floating_texts.append(
                    {
                        "text": para_text.strip(),
                        "prev_context": prev_text[:50] if prev_text else "",
                        "next_context": next_text[:50] if next_text else "",
                        "para_index": i,
                    }
                )

            return floating_texts
        except Exception as exc:
            logger.warning("提取浮动对象文本失败: %s", exc)
            return []

    def _extract_paragraph_pure_text(self, para_element) -> str:
        """从段落 XML 元素中提取纯文本（排除浮动对象和文本框内的文本）。"""
        ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}

        def is_in_floating_container(element) -> bool:
            parent = element.getparent()
            while parent is not None:
                tag_name = parent.tag.split("}")[-1] if "}" in parent.tag else parent.tag
                if tag_name in ("drawing", "pict", "txbxContent", "txbx"):
                    return True
                parent = parent.getparent()
            return False

        text_parts: List[str] = []
        for run in para_element.findall(".//w:r", namespaces=ns):
            if is_in_floating_container(run):
                continue
            has_floating = (
                run.find(".//w:drawing", namespaces=ns) is not None
                or run.find(".//w:pict", namespaces=ns) is not None
            )
            if not has_floating:
                for text_elem in run.findall(".//w:t", namespaces=ns):
                    if text_elem.text:
                        text_parts.append(text_elem.text)

        return "".join(text_parts)

    def _restore_floating_text_to_markdown(self, markdown: str, floating_texts: List[dict]) -> str:
        """将被浮动对象遮蔽的文本按上下文位置还原到 Markdown 中。"""
        if not floating_texts:
            return markdown

        lines = markdown.split("\n")

        for item in floating_texts:
            text = item["text"]
            prev_context = item["prev_context"]
            next_context = item["next_context"]

            text_key = text[:40] if len(text) > 40 else text
            if any(text_key in line for line in lines):
                continue

            inserted = False

            if prev_context and len(prev_context) >= 10:
                search_keys = (
                    [prev_context[:15], prev_context[-15:]]
                    if len(prev_context) > 15
                    else [prev_context]
                )
                for key in search_keys:
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            insert_pos = i + 1
                            while insert_pos < len(lines) and lines[insert_pos].strip() == "":
                                insert_pos += 1
                            if insert_pos < len(lines) and (
                                lines[insert_pos].strip().startswith("**")
                                or lines[insert_pos].strip().startswith("<table")
                            ):
                                lines.insert(insert_pos, "")
                                lines.insert(insert_pos, text)
                                inserted = True
                                break

            if not inserted and next_context and len(next_context) >= 10:
                search_keys = (
                    [next_context[:15], next_context[-15:]]
                    if len(next_context) > 15
                    else [next_context]
                )
                for key in search_keys:
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            lines.insert(i, "")
                            lines.insert(i, text)
                            inserted = True
                            break

            if not inserted:
                logger.warning("未能定位遗漏文本位置: %s...", text[:50])

        return "\n".join(lines)

    def _resolve_existing_image_path(self, raw_path: str, media_dir: str) -> str | None:
        """在媒体目录下解析已有图片路径，避免依赖当前工作目录。"""
        if os.path.exists(raw_path):
            return raw_path

        media_root = Path(media_dir)
        candidate = media_root / raw_path
        if candidate.exists():
            return str(candidate)

        filename = Path(raw_path).name
        for found in media_root.rglob(filename):
            if found.is_file():
                return str(found)
        return None

    def _restore_floating_images_to_markdown(
        self,
        markdown: str,
        floating_images: List[dict],
        media_dir: str,
    ) -> str:
        """将 Pandoc 遗漏的浮动图片补充回 Markdown 中，引用的路径统一规范为 images/<filename>。"""
        if not floating_images:
            return markdown

        lines = markdown.split("\n")
        existing_images = set()
        existing_image_paths: List[str] = []

        for line in lines:
            for path in re.findall(r"!\[.*?\]\((.*?)\)", line):
                existing_images.add(Path(path).name)
                resolved = self._resolve_existing_image_path(path, media_dir)
                if resolved:
                    existing_image_paths.append(resolved)

        existing_hashes = set()
        for path in existing_image_paths:
            try:
                with open(path, "rb") as f:
                    existing_hashes.add(hashlib.md5(f.read()).hexdigest())
            except Exception:
                pass

        def generate_search_keys(text: str, min_len: int = 10) -> List[str]:
            if not text or len(text) < min_len:
                return []
            keys = [text[:20]]
            if len(text) > 20:
                keys.append(text[-20:])
            if len(text) > 40:
                mid = len(text) // 2
                keys.append(text[mid - 10 : mid + 10])
            return [k for k in keys if len(k) >= min_len]

        for item in floating_images:
            image_name = item["image_name"]
            if image_name in existing_images:
                continue

            image_path = os.path.join(media_dir, image_name)
            if not os.path.exists(image_path):
                continue

            try:
                with open(image_path, "rb") as f:
                    digest = hashlib.md5(f.read()).hexdigest()
                if digest in existing_hashes:
                    continue
                existing_hashes.add(digest)
            except Exception:
                pass

            is_grouped = item.get("is_grouped", False)
            group_labels = item.get("group_labels", [])
            base_ref = f"![](images/{image_name})"
            img_ref = (
                f"{base_ref}\n\n{' '.join(group_labels)}"
                if is_grouped and group_labels
                else base_ref
            )

            prev_context = item["prev_context"]
            next_context = item["next_context"]
            para_text = item.get("para_text", "")
            inserted = False

            if prev_context:
                for key in generate_search_keys(prev_context):
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            insert_pos = i + 1
                            while insert_pos < len(lines) and (
                                lines[insert_pos].strip() == ""
                                or lines[insert_pos].strip().startswith("![")
                            ):
                                insert_pos += 1
                            lines.insert(insert_pos, "")
                            lines.insert(insert_pos + 1, img_ref)
                            inserted = True
                            break

            if not inserted and next_context:
                for key in generate_search_keys(next_context):
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            lines.insert(i, img_ref)
                            lines.insert(i + 1, "")
                            inserted = True
                            break

            if not inserted and para_text:
                fig_match = re.search(r"图(\d+)", para_text)
                if fig_match:
                    fig_num = fig_match.group(0)
                    for i, line in enumerate(lines):
                        if fig_num in line and not line.strip().startswith("!["):
                            insert_pos = i + 1
                            while insert_pos < len(lines) and lines[insert_pos].strip() == "":
                                insert_pos += 1
                            lines.insert(insert_pos, "")
                            lines.insert(insert_pos + 1, img_ref)
                            inserted = True
                            break

            if not inserted:
                lines.append("")
                lines.append("<!-- 浮动图片 (位置待确定) -->")
                lines.append(img_ref)

        return "\n".join(lines)

    def _normalize_question_numbers(self, markdown: str) -> str:
        """规范化题号格式（去除反斜杠转义、全角句号与多余空格）。"""
        markdown = re.sub(r"(\d+)\\\.", r"\1.", markdown)
        markdown = re.sub(r"(\d+)．", r"\1.", markdown)
        markdown = re.sub(r"(\d+)\s+\.", r"\1.", markdown)
        return markdown

    def _convert_pseudo_formulas_to_latex(self, content: str) -> str:
        """将 Pandoc 生成的上下标伪公式转换为标准行内 LaTeX 格式。"""

        def convert_match(match: re.Match) -> str:
            text = match.group(0)
            result = (
                text.replace("×", r"\times ")
                .replace("·", r"\cdot ")
                .replace("±", r"\pm ")
            )
            result = re.sub(r"\^([^^\s]+?)\^", r"^{\1}", result)
            result = re.sub(r"~([^~\s]+?)~", r"_{\1}", result)
            return f"${result}$"

        pattern = (
            r"(?<!\$)[×·±]?[A-Za-z0-9./-]*"
            r"(?:\^[^^]+?\^|~[^~]+?~)"
            r"[A-Za-z0-9./*·×±^~-]*"
            r"(?:\^[^^]+?\^|~[^~]+?~)?"
            r"[A-Za-z0-9./*·×±-]*(?!\$)"
        )
        return re.sub(pattern, convert_match, content)

    async def convert_docx_to_markdown(self, file_path: str, output_dir: str) -> tuple[str, Path]:
        """
        将 DOCX 文档无状态转换为标准化 Markdown 与图片目录。

        - 在 `output_dir` 下输出 `content.md`（所有本地图片引用均为 `images/<filename>`）
        - 将所有提取的图片统一归集到 `output_dir/images/` 目录

        :param file_path: DOCX 文件路径
        :param output_dir: 任务独立工作目录
        :return: (规范化后的 Markdown 文本, images 目录 Path)
        """
        work_dir = Path(output_dir)
        work_dir.mkdir(parents=True, exist_ok=True)
        raw_media_dir = work_dir / "_raw_media"
        images_dir = work_dir / "images"
        raw_media_dir.mkdir(parents=True, exist_ok=True)
        images_dir.mkdir(parents=True, exist_ok=True)

        floating_images = self._extract_floating_images(file_path, str(raw_media_dir))
        floating_texts = self._extract_floating_object_text(file_path)
        processed_file_path = self._preprocess_docx_underlines(file_path, work_dir)

        output_format = "markdown+tex_math_dollars+pipe_tables-simple_tables-grid_tables"
        extra_args = [
            f"--extract-media={raw_media_dir}",
            "--wrap=none",
            "--standalone",
        ]

        try:
            output = await asyncio.to_thread(
                pypandoc.convert_file,
                processed_file_path,
                to=output_format,
                format="docx",
                extra_args=extra_args,
            )

            if floating_texts:
                output = self._restore_floating_text_to_markdown(output, floating_texts)

            if floating_images:
                output = self._restore_floating_images_to_markdown(
                    output,
                    floating_images,
                    str(raw_media_dir),
                )

            # 清除 Pandoc 生成的图片尺寸属性与冗余 alt 文本
            output = re.sub(r"(!\[.*?\]\(.*?\))\s*\{.*?\}", r"\1", output)
            output = self._normalize_question_numbers(output)
            output = self._convert_pseudo_formulas_to_latex(output)

            # 统一收集图片到 work_dir/images/ 并规范化链接为 images/<filename>
            collect_images_to_dir(raw_media_dir, images_dir)
            output = normalize_markdown_image_paths(output, clear_alt=True)

            content_path = work_dir / "content.md"
            content_path.write_text(output, encoding="utf-8")

            return output, images_dir
        except Exception as exc:
            logger.error("Pandoc 转换失败: %s", exc)
            raise RuntimeError(f"Pandoc 转换失败: {exc}") from exc
        finally:
            if processed_file_path != file_path and os.path.exists(processed_file_path):
                try:
                    os.remove(processed_file_path)
                except OSError:
                    pass
            shutil.rmtree(raw_media_dir, ignore_errors=True)

    @staticmethod
    def cleanup(output_dir: str) -> None:
        """清理任务临时输出目录。"""
        if os.path.exists(output_dir):
            try:
                shutil.rmtree(output_dir)
                logger.info("已清理临时目录: %s", output_dir)
            except Exception as exc:
                logger.warning("清理临时目录失败: %s, error: %s", output_dir, exc)
