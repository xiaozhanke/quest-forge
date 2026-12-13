"""
基于 HTML/CSS + 无头 Chromium 的上海 A4 规范 PDF 无状态导出服务。

设计目标：
- 完全摆脱 LibreOffice 依赖（无 macOS Dock 弹跳、无 SimSun/SimHei 缺字混杂回退）；
- 与前端 PaperDetail.vue 保持一致的 A4 印刷级排版：
  - 直接从主标题开始（无顶部学科/学校/班级/姓名/学号等冗余页眉）；
  - 英文与数字使用 Times New Roman，正文使用印刷宋体，主标题与大题使用黑体；
  - 内置离线 KaTeX + mhchem，完美渲染 LaTeX 数学与化学公式；
  - 同名大题与单一情境题组智能合并标题，绝不重复显示；
  - 底部居中自动渲染“第 X 页  共 Y 页”页码。
"""

from __future__ import annotations

import asyncio
import html
import logging
import os
import re
import shutil
import tempfile
from html.parser import HTMLParser
from pathlib import Path
from typing import Awaitable, Callable, Optional
from weakref import WeakKeyDictionary

from markdown_it import MarkdownIt

from app.schemas.export import (
    ExportItem,
    ExportOption,
    ExportQuestion,
    ExportScoringPoint,
    ExportSection,
    PaperExportRequest,
)

logger = logging.getLogger(__name__)

PdfRendererFn = Callable[[str], Awaitable[bytes]]

_KATEX_ASSETS_DIR = Path(__file__).resolve().parent.parent / "assets" / "katex"

# 保护 LaTeX 公式不被 Markdown 解析器破坏（优先匹配块级公式，再匹配行内公式）
_MATH_PATTERN = re.compile(
    r"(\$\$[\s\S]+?\$\$|\\\[[\s\S]+?\\\]|\\\([\s\S]+?\\\)|(?<!\\)\$(?!\s)([^$\n]+?)(?<!\s)(?<!\\)\$)"
)

# 去除大题前缀序号以便与单一情境题组标题智能去重
_SECTION_ORDINAL_PREFIX = re.compile(r"^(?:[一二三四五六七八九十百]+[、.．\s]+|第\s*\d+\s*大题[:：、.\s]*)")


class ChromiumUnavailableError(RuntimeError):
    """宿主机未安装 Chrome/Chromium 或可执行文件不可用。"""


class ChromiumTimeoutError(TimeoutError):
    """无头 Chromium 渲染 PDF 超时。"""


class ChromiumRenderError(RuntimeError):
    """无头 Chromium 渲染 PDF 执行失败。"""


def _default_max_concurrency() -> int:
    raw = os.getenv("CHROMIUM_MAX_CONCURRENCY", "4")
    try:
        return max(1, int(raw))
    except ValueError:
        return 4


def _default_timeout_seconds() -> int:
    raw = os.getenv("CHROMIUM_TIMEOUT_SECONDS", "60")
    try:
        return max(10, int(raw))
    except ValueError:
        return 60


def resolve_chromium_bin() -> str:
    """按环境变量、系统 PATH 及 macOS/Linux 常见路径探测 Chrome/Chromium 可执行文件。"""
    for env_key in ("CHROMIUM_BIN", "CHROME_BIN"):
        configured = os.getenv(env_key, "").strip()
        if configured:
            if os.path.isfile(configured) and os.access(configured, os.X_OK):
                return configured
            located = shutil.which(configured)
            if located:
                return located
            raise ChromiumUnavailableError(f"环境变量 {env_key} 指向的浏览器不可执行: {configured}")

    for candidate in ("google-chrome", "chromium", "chromium-browser", "chrome"):
        located = shutil.which(candidate)
        if located:
            return located

    platform_candidates = (
        "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
        "/Applications/Chromium.app/Contents/MacOS/Chromium",
        "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
        "/usr/bin/google-chrome",
        "/usr/bin/chromium",
        "/usr/bin/chromium-browser",
    )
    for path in platform_candidates:
        if os.path.isfile(path) and os.access(path, os.X_OK):
            return path

    raise ChromiumUnavailableError(
        "未检测到 Chrome/Chromium，无法渲染 PDF；请安装 Google Chrome / Chromium 或设置环境变量 CHROMIUM_BIN"
    )


def _strip_section_ordinal(name: Optional[str]) -> str:
    if not name:
        return ""
    return _SECTION_ORDINAL_PREFIX.sub("", name.strip()).strip()


def _is_merged_single_group_section(section: ExportSection) -> bool:
    """判断大题栏目是否仅包含 1 个同名情境题组（合并标题层避免重复输出）。"""
    if len(section.items) != 1:
        return False
    only = section.items[0]
    if only.itemType != "GROUP":
        return False
    sec_title = _strip_section_ordinal(section.name)
    group_title = (only.title or "").strip()
    if not sec_title or not group_title:
        return False
    return sec_title == group_title or sec_title in group_title or group_title in sec_title


def _format_score(score: Optional[float]) -> Optional[str]:
    if score is None:
        return None
    if float(score).is_integer():
        return str(int(score))
    return f"{score:.1f}".rstrip("0").rstrip(".")


def _normalize_image_data_uri(raw: str) -> str:
    cleaned = (raw or "").strip()
    if not cleaned:
        return ""
    if cleaned.startswith("data:image/"):
        return cleaned
    return f"data:image/png;base64,{cleaned}"


# 允许通过白名单清洗的排版 HTML 标签（完整支持 OCR 输出的表格、换行、居中图注、上下标等）
_ALLOWED_HTML_TAGS = frozenset({
    "p", "br", "div", "span", "center",
    "strong", "b", "em", "i", "u", "s", "del", "sub", "sup",
    "ul", "ol", "li", "blockquote", "pre", "code",
    "h1", "h2", "h3", "h4", "h5", "h6", "hr",
    "table", "thead", "tbody", "tfoot", "tr", "th", "td", "caption", "colgroup", "col",
    "img",
})
_VOID_HTML_TAGS = frozenset({"br", "hr", "img", "col"})
_DROP_CONTENT_TAGS = frozenset({"script", "style", "iframe", "object", "embed", "noscript"})
_ALLOWED_ATTRS_BY_TAG: dict[str, frozenset[str]] = {
    "td": frozenset({"colspan", "rowspan", "align", "valign"}),
    "th": frozenset({"colspan", "rowspan", "align", "valign"}),
    "table": frozenset({"align"}),
    "col": frozenset({"span"}),
    "colgroup": frozenset({"span"}),
    "img": frozenset({"src", "alt", "width", "height"}),
}


class _SafeHtmlSanitizer(HTMLParser):
    """基于白名单的轻量 HTML 清洗器：保留 OCR 表格/居中/上下标等排版标签，过滤脚本与外部链接。"""

    def __init__(self, images: dict[str, str]) -> None:
        super().__init__(convert_charrefs=False)
        self._images = images
        self._out: list[str] = []
        self._drop_depth = 0

    def handle_starttag(self, tag: str, attrs: list[tuple[str, Optional[str]]]) -> None:
        lower = tag.lower()
        if lower in _DROP_CONTENT_TAGS:
            self._drop_depth += 1
            return
        if self._drop_depth > 0 or lower not in _ALLOWED_HTML_TAGS:
            return
        rendered_attrs = self._filter_attrs(lower, attrs)
        if lower == "img" and not rendered_attrs:
            return
        attr_str = (" " + " ".join(rendered_attrs)) if rendered_attrs else ""
        self._out.append(f"<{lower}{attr_str}>")

    def handle_startendtag(self, tag: str, attrs: list[tuple[str, Optional[str]]]) -> None:
        lower = tag.lower()
        if lower in _DROP_CONTENT_TAGS or self._drop_depth > 0 or lower not in _ALLOWED_HTML_TAGS:
            return
        rendered_attrs = self._filter_attrs(lower, attrs)
        if lower == "img" and not rendered_attrs:
            return
        attr_str = (" " + " ".join(rendered_attrs)) if rendered_attrs else ""
        if lower in _VOID_HTML_TAGS:
            self._out.append(f"<{lower}{attr_str} />")
        else:
            self._out.append(f"<{lower}{attr_str}></{lower}>")

    def handle_endtag(self, tag: str) -> None:
        lower = tag.lower()
        if lower in _DROP_CONTENT_TAGS:
            if self._drop_depth > 0:
                self._drop_depth -= 1
            return
        if self._drop_depth > 0 or lower not in _ALLOWED_HTML_TAGS or lower in _VOID_HTML_TAGS:
            return
        self._out.append(f"</{lower}>")

    def handle_data(self, data: str) -> None:
        if self._drop_depth == 0:
            self._out.append(html.escape(data, quote=False))

    def handle_entityref(self, name: str) -> None:
        if self._drop_depth == 0:
            self._out.append(f"&{name};")

    def handle_charref(self, name: str) -> None:
        if self._drop_depth == 0:
            self._out.append(f"&#{name};")

    def _filter_attrs(self, tag: str, attrs: list[tuple[str, Optional[str]]]) -> list[str]:
        allowed = _ALLOWED_ATTRS_BY_TAG.get(tag, frozenset())
        cleaned: list[str] = []
        has_safe_src = False
        for key, raw_val in attrs:
            attr_name = (key or "").lower()
            if attr_name not in allowed:
                continue
            val = (raw_val or "").strip()
            if tag == "img" and attr_name == "src":
                resolved = self._resolve_safe_img_src(val)
                if not resolved:
                    continue
                val = resolved
                has_safe_src = True
            elif attr_name in ("colspan", "rowspan", "span", "width", "height"):
                if not re.fullmatch(r"\d+(?:%|px)?", val):
                    continue
            elif attr_name in ("align", "valign"):
                if val.lower() not in ("left", "center", "right", "justify", "top", "middle", "bottom"):
                    continue
            cleaned.append(f'{attr_name}="{html.escape(val, quote=True)}"')
        if tag == "img" and not has_safe_src:
            return []
        return cleaned

    def _resolve_safe_img_src(self, raw_src: str) -> str:
        if not raw_src:
            return ""
        unescaped = html.unescape(raw_src).strip()
        if unescaped.startswith("data:image/"):
            return unescaped
        mapped = self._images.get(unescaped) or self._images.get(unescaped.split("?", 1)[0])
        if mapped:
            return _normalize_image_data_uri(mapped)
        return ""

    def get_html(self) -> str:
        return "".join(self._out)


def _build_markdown_renderer() -> MarkdownIt:
    return MarkdownIt("gfm-like", {"html": True, "breaks": True, "linkify": False})


def _render_markdown_html(
    text: Optional[str],
    images: dict[str, str],
    md: MarkdownIt,
    inline: bool = False,
) -> str:
    """将含 LaTeX 公式、GFM/HTML 表格、居中图注与内嵌图片引用的 Markdown 安全渲染为 HTML。"""
    if not text or not text.strip():
        return ""

    placeholders: list[str] = []

    def _stash_math(match: re.Match[str]) -> str:
        idx = len(placeholders)
        placeholders.append(match.group(0))
        return f"QFMATHTK{idx}END"

    protected = _MATH_PATTERN.sub(_stash_math, text.strip())
    rendered = md.renderInline(protected) if inline else md.render(protected)

    sanitizer = _SafeHtmlSanitizer(images or {})
    sanitizer.feed(rendered)
    sanitizer.close()
    safe_html = sanitizer.get_html()

    # 还原被保护的 LaTeX 公式（HTML 转义后交由离线 KaTeX auto-render 渲染）
    for idx, raw_math in enumerate(placeholders):
        safe_html = safe_html.replace(f"QFMATHTK{idx}END", html.escape(raw_math, quote=False))

    return safe_html


def _format_option_label(key: str, is_number_selection: bool) -> str:
    clean_key = (key or "").strip()
    if not clean_key:
        return ""
    if is_number_selection:
        return clean_key
    if clean_key.endswith((".", "．", "、")):
        return clean_key
    if clean_key.isascii() and clean_key.isalnum():
        return f"{clean_key}."
    return clean_key


def _render_options_html(
    options: list[ExportOption],
    question_type: str,
    images: dict[str, str],
    md: MarkdownIt,
) -> str:
    if not options:
        return ""
    upper_type = (question_type or "").strip().upper()
    is_num_sel = upper_type == "NUMBER_SELECTION" or any(
        opt.key.strip().startswith(("①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧"))
        for opt in options
    )

    parts: list[str] = ['<div class="question-options">']
    for opt in options:
        label = _format_option_label(opt.key, is_num_sel)
        content_html = _render_markdown_html(opt.content, images, md, inline=True)
        prefix = f'<span class="opt-key">{html.escape(label)}</span> ' if label else ""
        parts.append(f'<div class="option-line">{prefix}<span class="opt-body">{content_html}</span></div>')
    parts.append("</div>")
    return "".join(parts)


def _render_paper_question_html(
    question: ExportQuestion,
    seq_no: int,
    item_score: Optional[float],
    images: dict[str, str],
    md: MarkdownIt,
) -> str:
    blocks: list[str] = []

    if question.localMaterial and question.localMaterial.strip():
        mat_html = _render_markdown_html(question.localMaterial, images, md)
        blocks.append(f'<div class="material-prose local-material">{mat_html}</div>')

    effective_score = question.score if question.score is not None else item_score
    score_str = _format_score(effective_score)
    score_badge = f"（{score_str}分）" if score_str else ""

    stem = (question.stem or "").strip()
    q_type = (question.questionType or "").strip().upper()
    if q_type == "FILL_IN_THE_BLANK" and "_" not in stem:
        stem = f"{stem} ______".strip()

    stem_html = _render_markdown_html(f"{score_badge}{stem}", images, md)
    options_html = _render_options_html(question.options, q_type, images, md)

    blocks.append(
        '<div class="question-row">'
        f'<span class="question-no">{seq_no}.</span>'
        '<div class="question-main">'
        f'<div class="stem-prose">{stem_html}</div>'
        f"{options_html}"
        "</div>"
        "</div>"
    )
    return "".join(blocks)


def _render_rubric_table_html(rubric: list[ExportScoringPoint], images: dict[str, str], md: MarkdownIt) -> str:
    if not rubric:
        return ""
    rows: list[str] = [
        '<table class="rubric-table"><thead><tr>'
        '<th style="width:10%">序号</th><th style="width:74%">评分采分点</th><th style="width:16%">分值</th>'
        "</tr></thead><tbody>"
    ]
    for idx, sp in enumerate(rubric, start=1):
        score_str = _format_score(sp.score)
        score_cell = f"{score_str} 分" if score_str else "-"
        point_text = sp.point or ""
        if sp.note and sp.note.strip():
            point_text = f"{point_text}（{sp.note.strip()}）"
        point_html = _render_markdown_html(point_text, images, md, inline=True)
        rows.append(
            f"<tr><td class='cell-center'>{idx}</td><td>{point_html}</td><td class='cell-center'>{html.escape(score_cell)}</td></tr>"
        )
    rows.append("</tbody></table>")
    return "".join(rows)


def _build_document_title(request: PaperExportRequest) -> str:
    base_title = (request.title or "未命名试卷").strip()
    if request.mode == "answer":
        if base_title.endswith("参考答案"):
            return base_title
        return f"{base_title}参考答案"
    return base_title


def _render_answer_question_html(
    question: ExportQuestion,
    seq_no: int,
    item_score: Optional[float],
    images: dict[str, str],
    md: MarkdownIt,
) -> str:
    effective_score = question.score if question.score is not None else item_score
    score_str = _format_score(effective_score)
    score_badge = f"（{score_str}分）" if score_str else ""
    answer_raw = (question.answer or "").strip() or "略"
    answer_html = _render_markdown_html(f"{score_badge}{answer_raw}", images, md)

    parts: list[str] = [
        '<div class="answer-item">',
        '<div class="answer-line">'
        f'<span class="question-no">{seq_no}.</span>'
        '<div class="question-main">'
        f'<div class="stem-prose">{answer_html}</div>',
    ]
    if question.scoringRubric:
        parts.append('<div class="rubric-title">评分标准</div>')
        parts.append(_render_rubric_table_html(question.scoringRubric, images, md))
    parts.append("</div></div></div>")
    return "".join(parts)


def _render_notice_html(request: PaperExportRequest) -> str:
    if request.mode != "paper" or not request.examNotice or not request.examNotice.strip():
        return ""
    lines = [line.strip() for line in request.examNotice.strip().splitlines() if line.strip()]
    if not lines:
        return ""
    has_heading = lines[0].startswith(("考生注意", "注意事项"))
    parts: list[str] = ['<div class="exam-notice">']
    if not has_heading:
        parts.append('<p class="notice-heading">考生注意：</p>')
    for idx, line in enumerate(lines):
        cls = "notice-heading" if (idx == 0 and has_heading) else "notice-line"
        parts.append(f'<p class="{cls}">{html.escape(line)}</p>')
    parts.append("</div>")
    return "".join(parts)


def _build_katex_head_tags() -> str:
    """加载内置离线 KaTeX 样式与脚本；若资产目录不存在则安全回退为空。"""
    css_file = _KATEX_ASSETS_DIR / "katex.min.css"
    js_file = _KATEX_ASSETS_DIR / "katex.min.js"
    mhchem_file = _KATEX_ASSETS_DIR / "mhchem.min.js"
    auto_file = _KATEX_ASSETS_DIR / "auto-render.min.js"
    if not (css_file.exists() and js_file.exists() and auto_file.exists()):
        return ""

    tags = [
        f'<link rel="stylesheet" href="{css_file.as_uri()}">',
        f'<script src="{js_file.as_uri()}"></script>',
    ]
    if mhchem_file.exists():
        tags.append(f'<script src="{mhchem_file.as_uri()}"></script>')
    tags.append(f'<script src="{auto_file.as_uri()}"></script>')
    return "\n".join(tags)


def render_paper_html(request: PaperExportRequest) -> str:
    """将结构化试卷请求渲染为可直接交由无头 Chromium 打印的上海 A4 标准 HTML 文档。"""
    md = _build_markdown_renderer()
    images = request.images or {}

    doc_title = _build_document_title(request)

    subtitle_html = (
        f'<div class="paper-subtitle">{html.escape(request.subtitle.strip())}</div>'
        if request.mode == "paper" and request.subtitle and request.subtitle.strip()
        else ""
    )
    notice_html = _render_notice_html(request)

    sections_html: list[str] = []
    seq_no = 1
    for section in request.sections:
        merged_single = _is_merged_single_group_section(section)
        sec_blocks: list[str] = ['<section class="paper-section">']
        sec_title = (section.name or "").strip()
        if sec_title:
            sec_blocks.append(f'<h2 class="section-title">{html.escape(sec_title)}</h2>')
        if section.description and section.description.strip():
            desc_html = _render_markdown_html(section.description, images, md)
            sec_blocks.append(f'<div class="material-prose section-material">{desc_html}</div>')

        for item in section.items:
            if item.itemType == "STANDALONE":
                if item.question is None:
                    continue
                if request.mode == "answer":
                    sec_blocks.append(_render_answer_question_html(item.question, seq_no, item.score, images, md))
                else:
                    sec_blocks.append(_render_paper_question_html(item.question, seq_no, item.score, images, md))
                seq_no += 1
            else:
                sec_blocks.append('<div class="question-group">')
                if not merged_single and item.title and item.title.strip():
                    score_str = _format_score(item.score)
                    score_suffix = f"（共 {score_str} 分）" if score_str else ""
                    sec_blocks.append(
                        f'<h3 class="group-title">{html.escape(item.title.strip() + score_suffix)}</h3>'
                    )
                if request.mode == "paper" and item.sharedMaterial and item.sharedMaterial.strip():
                    mat_html = _render_markdown_html(item.sharedMaterial, images, md)
                    sec_blocks.append(f'<div class="material-prose shared-material">{mat_html}</div>')
                for sub in item.subQuestions:
                    if request.mode == "answer":
                        sec_blocks.append(_render_answer_question_html(sub, seq_no, None, images, md))
                    else:
                        sec_blocks.append(_render_paper_question_html(sub, seq_no, None, images, md))
                    seq_no += 1
                sec_blocks.append("</div>")

        sec_blocks.append("</section>")
        sections_html.append("".join(sec_blocks))

    katex_tags = _build_katex_head_tags()
    katex_boot = """
<script>
  document.addEventListener("DOMContentLoaded", function () {
    if (typeof renderMathInElement === "function") {
      renderMathInElement(document.body, {
        delimiters: [
          { left: "$$", right: "$$", display: true },
          { left: "\\\\[", right: "\\\\]", display: true },
          { left: "$", right: "$", display: false },
          { left: "\\\\(", right: "\\\\)", display: false }
        ],
        throwOnError: false,
        strict: false
      });
    }
  });
</script>
"""

    return f"""<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <title>{html.escape(doc_title)}</title>
  {katex_tags}
  <style>
    @page {{
      size: A4 portrait;
      margin: 22mm 20mm 22mm 20mm;
      @bottom-center {{
        content: "第 " counter(page) " 页  共 " counter(pages) " 页";
        font-family: "Times New Roman", Times, "Songti SC", "STSong", "SimSun", "Noto Serif CJK SC", serif;
        font-size: 9pt;
        color: #4b5563;
      }}
    }}

    * {{
      box-sizing: border-box;
    }}

    html, body {{
      margin: 0;
      padding: 0;
      color: #000000;
      background: #ffffff;
      font-family: "Times New Roman", Times, "Songti SC", "STSong", "SimSun", "Noto Serif CJK SC", serif;
      font-size: 11pt;
      line-height: 1.75;
      -webkit-print-color-adjust: exact;
      print-color-adjust: exact;
    }}

    .paper-header {{
      margin-bottom: 10pt;
    }}

    .paper-title {{
      margin: 0 0 6pt 0;
      text-align: center;
      font-family: "Heiti SC", "STHeiti", "PingFang SC", "SimHei", "Microsoft YaHei", "Noto Sans CJK SC", sans-serif;
      font-size: 17pt;
      font-weight: 700;
      line-height: 1.4;
      color: #000000;
    }}

    .paper-subtitle {{
      margin: 0 0 8pt 0;
      text-align: center;
      font-size: 11pt;
      color: #111827;
    }}

    .exam-notice {{
      margin: 6pt 0 10pt 0;
      font-size: 10.5pt;
      line-height: 1.65;
    }}

    .exam-notice p {{
      margin: 0 0 2pt 0;
    }}

    .notice-heading {{
      font-weight: 700;
    }}

    .notice-line {{
      padding-left: 2em;
    }}

    .paper-section {{
      margin-top: 12pt;
    }}

    .section-title {{
      margin: 0 0 6pt 0;
      font-family: "Heiti SC", "STHeiti", "PingFang SC", "SimHei", "Microsoft YaHei", "Noto Sans CJK SC", sans-serif;
      font-size: 13pt;
      font-weight: 700;
      line-height: 1.45;
      color: #000000;
      break-after: avoid;
      page-break-after: avoid;
    }}

    .group-title {{
      margin: 8pt 0 4pt 0;
      font-size: 11.5pt;
      font-weight: 700;
      line-height: 1.5;
      break-after: avoid;
      page-break-after: avoid;
    }}

    .material-prose {{
      margin: 0 0 6pt 0;
    }}

    .material-prose p {{
      margin: 0 0 4pt 0;
    }}

    .material-prose p:not(:has(img)) {{
      text-indent: 2em;
    }}

    .material-prose p:has(img) {{
      text-align: center;
      text-indent: 0;
      margin: 6pt 0;
    }}

    center {{
      display: block;
      text-align: center;
      text-indent: 0;
      margin: 2pt 0 6pt 0;
      font-size: 10.5pt;
    }}

    .material-prose p:has(center),
    .material-prose table,
    .material-prose table p {{
      text-indent: 0;
    }}

    .question-row, .answer-item {{
      display: flex;
      align-items: flex-start;
      margin: 0 0 6pt 0;
    }}

    .answer-line {{
      display: flex;
      align-items: flex-start;
      width: 100%;
    }}

    .question-no {{
      flex: 0 0 auto;
      margin-right: 4pt;
      font-variant-numeric: tabular-nums;
    }}

    .question-main {{
      flex: 1 1 auto;
      min-width: 0;
    }}

    .stem-prose p, .analysis-prose p {{
      margin: 0 0 3pt 0;
    }}

    .stem-prose p:last-child, .analysis-prose p:last-child {{
      margin-bottom: 0;
    }}

    .stem-prose p:has(img) {{
      text-align: center;
      margin: 5pt 0;
    }}

    .question-options {{
      margin-top: 2pt;
    }}

    .option-line {{
      padding-left: 1.4em;
      text-indent: -1.4em;
      margin-bottom: 1.5pt;
      word-break: break-word;
    }}

    .opt-body p {{
      display: inline;
      margin: 0;
    }}

    img {{
      max-width: 145mm;
      max-height: 105mm;
      width: auto;
      height: auto;
      display: inline-block;
      vertical-align: middle;
      break-inside: avoid;
      page-break-inside: avoid;
    }}

    table {{
      border-collapse: collapse;
      margin: 6pt auto;
      font-size: 10pt;
      line-height: 1.5;
      max-width: 100%;
      break-inside: avoid;
      page-break-inside: avoid;
    }}

    th, td {{
      border: 0.75pt solid #4b5563;
      padding: 3.5pt 7pt;
      text-align: left;
      vertical-align: middle;
    }}

    th {{
      background-color: #f3f4f6;
      font-weight: 700;
      text-align: center;
    }}

    .rubric-table {{
      width: 100%;
      margin: 4pt 0 6pt 0;
    }}

    .cell-center {{
      text-align: center;
    }}

    .rubric-title {{
      margin-top: 4pt;
      font-weight: 700;
    }}

    .analysis-prose {{
      margin-top: 4pt;
    }}

    .katex {{
      font-size: 1.02em;
    }}
  </style>
</head>
<body>
  <header class="paper-header">
    <h1 class="paper-title">{html.escape(doc_title)}</h1>
    {subtitle_html}
    {notice_html}
  </header>
  <main class="paper-content">
    {"".join(sections_html)}
  </main>
  {katex_boot}
</body>
</html>
"""


class ChromiumPdfService:
    """无状态 HTML 转 PDF 渲染服务，每次调用使用独立临时目录与独立浏览器配置目录。"""

    def __init__(
        self,
        max_concurrency: Optional[int] = None,
        timeout_seconds: Optional[int] = None,
        renderer: Optional[PdfRendererFn] = None,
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
        self._renderer = renderer
        self._loop_semaphores: WeakKeyDictionary[asyncio.AbstractEventLoop, asyncio.Semaphore] = (
            WeakKeyDictionary()
        )

    def _get_semaphore(self) -> asyncio.Semaphore:
        loop = asyncio.get_running_loop()
        semaphore = self._loop_semaphores.get(loop)
        if semaphore is None:
            semaphore = asyncio.Semaphore(self._max_concurrency)
            self._loop_semaphores[loop] = semaphore
        return semaphore

    async def render_paper_to_pdf(self, request: PaperExportRequest) -> bytes:
        """将结构化试卷请求渲染为无状态上海 A4 印刷 PDF 字节流。"""
        html_content = render_paper_html(request)
        if self._renderer is not None:
            async with self._get_semaphore():
                return await self._renderer(html_content)

        chromium_bin = resolve_chromium_bin()
        async with self._get_semaphore():
            return await self._run_chromium_print(chromium_bin, html_content)

    async def _run_chromium_print(self, chromium_bin: str, html_content: str) -> bytes:
        """调用静默无头 Chromium（--headless=new）将本地 HTML 打印为 A4 PDF。"""
        tmp_dir = Path(tempfile.mkdtemp(prefix="qf-pdf-"))
        process: Optional[asyncio.subprocess.Process] = None
        try:
            profile_dir = tmp_dir / "profile"
            profile_dir.mkdir(parents=True, exist_ok=True)
            input_html = tmp_dir / "paper.html"
            output_pdf = tmp_dir / "paper.pdf"
            input_html.write_text(html_content, encoding="utf-8")

            cmd = [
                chromium_bin,
                "--headless=new",
                "--disable-gpu",
                "--no-sandbox",
                "--disable-dev-shm-usage",
                "--disable-extensions",
                "--disable-background-networking",
                "--disable-sync",
                "--metrics-recording-only",
                "--no-first-run",
                "--no-default-browser-check",
                "--allow-file-access-from-files",
                "--no-pdf-header-footer",
                "--virtual-time-budget=5000",
                f"--user-data-dir={profile_dir}",
                f"--print-to-pdf={output_pdf}",
                input_html.as_uri(),
            ]
            logger.info("开始调用无头 Chromium 渲染试卷 PDF: [bin=%s]", chromium_bin)

            process = await asyncio.create_subprocess_exec(
                *cmd,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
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
                raise ChromiumTimeoutError(
                    f"无头 Chromium 渲染 PDF 超时（>{self._timeout_seconds}s）"
                ) from exc

            if process.returncode != 0:
                stderr_text = stderr.decode("utf-8", errors="replace").strip()
                stdout_text = stdout.decode("utf-8", errors="replace").strip()
                detail = stderr_text or stdout_text or f"退出码 {process.returncode}"
                raise ChromiumRenderError(f"无头 Chromium 渲染 PDF 失败: {detail}")

            if not output_pdf.exists():
                raise ChromiumRenderError("无头 Chromium 执行完成但未生成 PDF 文件")

            pdf_bytes = output_pdf.read_bytes()
            if not pdf_bytes or not pdf_bytes.startswith(b"%PDF"):
                raise ChromiumRenderError("无头 Chromium 生成的 PDF 内容无效")

            logger.info("无头 Chromium 渲染试卷 PDF 完成: [pdfBytes=%d]", len(pdf_bytes))
            return pdf_bytes
        finally:
            if process is not None and process.returncode is None:
                try:
                    process.kill()
                    await process.wait()
                except ProcessLookupError:
                    pass
            shutil.rmtree(tmp_dir, ignore_errors=True)
