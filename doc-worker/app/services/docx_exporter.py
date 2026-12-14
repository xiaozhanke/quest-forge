"""
上海 A4 规范 Word（.docx）无状态导出服务。

严格遵循 docs/domain-standards.md 中的上海学业水平考试排版标准：
- 页面：A4 纵向（210mm × 297mm），上下页边距 2.5cm，左右页边距 2.0cm；
- 页眉：试卷名称及“学校______ 班级______ 姓名______ 学号______”学生信息栏；
- 页脚：居中标注页码（第 X 页 共 Y 页）；
- 字体：主标题黑体小二（18pt）加粗居中，大题标题黑体四号（14pt）加粗，
  正文中文宋体小四（12pt）+ 西文/数字 Times New Roman；
- 双模式：支持规范试卷（paper）与参考答案及采分点评分标准（answer）。
"""

from __future__ import annotations

import base64
import binascii
import io
import re
from typing import Optional

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_LINE_SPACING
from docx.oxml import OxmlElement, parse_xml
from docx.oxml.ns import nsdecls, qn
from docx.shared import Cm, Mm, Pt, RGBColor

from app.schemas.export import (
    ExportItem,
    ExportOption,
    ExportQuestion,
    ExportScoringPoint,
    ExportSection,
    PaperExportRequest,
)

# 版心可用最大宽度（21.0cm - 2.0cm * 2 = 17.0cm，图片最大限宽 14.5cm 留有余量）
_MAX_IMAGE_WIDTH_CM = 14.5
_DEFAULT_LINE_SPACING_PT = 20.0
_SECTION_ORDINAL_PREFIX = re.compile(r"^(?:[一二三四五六七八九十百]+[、.．\s]+|第\s*\d+\s*大题[:：、.\s]*)")

# 匹配 Markdown 图片 ![alt](url) 或 HTML <img src="url" ...>
_IMAGE_TOKEN_PATTERN = re.compile(
    r"!\[[^\]]*\]\(([^)\s]+)(?:\s+\"[^\"]*\")?\)|<img[^>]+src=[\"']([^\"']+)[\"'][^>]*>",
    re.IGNORECASE,
)
# 匹配行内加粗 **text**
_BOLD_TOKEN_PATTERN = re.compile(r"\*\*([^*]+)\*\*")


def _set_run_font(
    run,
    east_asia: str = "SimSun",
    latin: str = "Times New Roman",
    size_pt: float = 12.0,
    bold: bool = False,
    italic: bool = False,
    color: Optional[RGBColor] = None,
) -> None:
    """统一配置 Run 的中西文字体、字号及样式属性。"""
    run.font.name = latin
    run.font.size = Pt(size_pt)
    run.bold = bold
    run.italic = italic
    if color is not None:
        run.font.color.rgb = color

    r_pr = run._element.get_or_add_rPr()
    r_fonts = r_pr.rFonts
    if r_fonts is None:
        r_fonts = OxmlElement("w:rFonts")
        r_pr.insert(0, r_fonts)

    r_fonts.set(qn("w:ascii"), latin)
    r_fonts.set(qn("w:hAnsi"), latin)
    r_fonts.set(qn("w:cs"), latin)
    r_fonts.set(qn("w:eastAsia"), east_asia)


def _configure_paragraph_spacing(
    paragraph,
    align: Optional[WD_ALIGN_PARAGRAPH] = None,
    space_before_pt: float = 0.0,
    space_after_pt: float = 3.0,
    line_spacing_pt: Optional[float] = _DEFAULT_LINE_SPACING_PT,
    keep_with_next: bool = False,
) -> None:
    """配置段落对齐、段前段后间距及行距。"""
    fmt = paragraph.paragraph_format
    if align is not None:
        paragraph.alignment = align
    fmt.space_before = Pt(space_before_pt)
    fmt.space_after = Pt(space_after_pt)
    fmt.keep_with_next = keep_with_next
    if line_spacing_pt is not None:
        fmt.line_spacing_rule = WD_LINE_SPACING.EXACTLY
        fmt.line_spacing = Pt(line_spacing_pt)
    else:
        fmt.line_spacing_rule = WD_LINE_SPACING.SINGLE


def _add_styled_run(
    paragraph,
    text: str,
    east_asia: str = "SimSun",
    latin: str = "Times New Roman",
    size_pt: float = 12.0,
    bold: bool = False,
    italic: bool = False,
    color: Optional[RGBColor] = None,
):
    """向段落追加一个已完成字体配置的 Run。"""
    run = paragraph.add_run(text)
    _set_run_font(
        run,
        east_asia=east_asia,
        latin=latin,
        size_pt=size_pt,
        bold=bold,
        italic=italic,
        color=color,
    )
    return run


def _add_field_run(
    paragraph,
    field_name: str,
    east_asia: str = "SimSun",
    latin: str = "Times New Roman",
    size_pt: float = 9.5,
) -> None:
    """在段落中插入 Word 域代码（如 PAGE / NUMPAGES）。"""
    begin = paragraph.add_run()
    _set_run_font(begin, east_asia=east_asia, latin=latin, size_pt=size_pt)
    fld_begin = OxmlElement("w:fldChar")
    fld_begin.set(qn("w:fldCharType"), "begin")
    begin._element.append(fld_begin)

    instr = paragraph.add_run()
    _set_run_font(instr, east_asia=east_asia, latin=latin, size_pt=size_pt)
    instr_text = OxmlElement("w:instrText")
    instr_text.set(qn("xml:space"), "preserve")
    instr_text.text = f" {field_name} "
    instr._element.append(instr_text)

    separate = paragraph.add_run()
    _set_run_font(separate, east_asia=east_asia, latin=latin, size_pt=size_pt)
    fld_sep = OxmlElement("w:fldChar")
    fld_sep.set(qn("w:fldCharType"), "separate")
    separate._element.append(fld_sep)

    placeholder = paragraph.add_run("1")
    _set_run_font(placeholder, east_asia=east_asia, latin=latin, size_pt=size_pt)

    end = paragraph.add_run()
    _set_run_font(end, east_asia=east_asia, latin=latin, size_pt=size_pt)
    fld_end = OxmlElement("w:fldChar")
    fld_end.set(qn("w:fldCharType"), "end")
    end._element.append(fld_end)


def _add_bottom_border(paragraph, color_hex: str = "999999", sz: str = "4") -> None:
    """为段落添加底部细横线（常用于页眉分隔）。"""
    p_pr = paragraph._element.get_or_add_pPr()
    p_bdr = parse_xml(
        f'<w:pBdr {nsdecls("w")}>'
        f'<w:bottom w:val="single" w:sz="{sz}" w:space="4" w:color="{color_hex}"/>'
        f"</w:pBdr>"
    )
    p_bdr_existing = p_pr.find(qn("w:pBdr"))
    if p_bdr_existing is not None:
        p_pr.remove(p_bdr_existing)
    p_pr.append(p_bdr)


def _format_score(score: Optional[float]) -> Optional[str]:
    """格式化分值：整数去掉 .0，小数保留有效位。"""
    if score is None:
        return None
    if float(score).is_integer():
        return str(int(score))
    return f"{score:.2f}".rstrip("0").rstrip(".")


def _decode_base64_image(raw_value: str) -> Optional[bytes]:
    """解析 data URI 或纯 Base64 字符串为图片字节流。"""
    if not raw_value:
        return None
    payload = raw_value.strip()
    if payload.startswith("data:") and "," in payload:
        payload = payload.split(",", 1)[1]
    payload = re.sub(r"\s+", "", payload)
    if not payload:
        return None
    try:
        return base64.b64decode(payload, validate=True)
    except (binascii.Error, ValueError):
        try:
            return base64.b64decode(payload)
        except (binascii.Error, ValueError):
            return None


def _lookup_image_bytes(image_ref: str, images: dict[str, str]) -> Optional[bytes]:
    """从请求传入的 images 字典查找并解码图片。"""
    if not images or not image_ref:
        return None
    cleaned = image_ref.strip()
    candidates = [cleaned]
    if cleaned.startswith("./"):
        candidates.append(cleaned[2:])
    if not cleaned.startswith("/") and "://" not in cleaned:
        candidates.append(f"/{cleaned}")

    for key in candidates:
        if key in images:
            return _decode_base64_image(images[key])
    return None


def _compute_picture_width(image_bytes: bytes) -> Optional[Cm]:
    """计算插入 Word 的安全图片宽度，避免超宽图像溢出 A4 版心。"""
    try:
        from PIL import Image

        with Image.open(io.BytesIO(image_bytes)) as img:
            width_px, _ = img.size
            if width_px <= 0:
                return None
            # 按 96 DPI 估算物理宽度（厘米），仅当超过版心限宽时等比收缩
            width_cm = width_px * 2.54 / 96.0
            if width_cm > _MAX_IMAGE_WIDTH_CM:
                return Cm(_MAX_IMAGE_WIDTH_CM)
            return None
    except Exception:
        # 无法解析图片尺寸时不指定宽，交由 python-docx 按自身元数据安全插入
        return None


def _append_inline_markdown(
    paragraph,
    text: str,
    east_asia: str = "SimSun",
    latin: str = "Times New Roman",
    size_pt: float = 12.0,
    base_bold: bool = False,
) -> None:
    """将单行纯文本（支持 **粗体** 语法）写入段落。"""
    if not text:
        return
    last_idx = 0
    for match in _BOLD_TOKEN_PATTERN.finditer(text):
        if match.start() > last_idx:
            _add_styled_run(
                paragraph,
                text[last_idx : match.start()],
                east_asia=east_asia,
                latin=latin,
                size_pt=size_pt,
                bold=base_bold,
            )
        _add_styled_run(
            paragraph,
            match.group(1),
            east_asia=east_asia,
            latin=latin,
            size_pt=size_pt,
            bold=True,
        )
        last_idx = match.end()

    if last_idx < len(text):
        _add_styled_run(
            paragraph,
            text[last_idx:],
            east_asia=east_asia,
            latin=latin,
            size_pt=size_pt,
            bold=base_bold,
        )


def _render_rich_text(
    doc: Document,
    content: str,
    images: dict[str, str],
    prefix_text: Optional[str] = None,
    prefix_bold: bool = False,
    east_asia: str = "SimSun",
    size_pt: float = 12.0,
    space_after_pt: float = 3.0,
) -> None:
    """
    渲染支持换行、粗体与内嵌图片（Markdown/HTML 图片语法）的段落列表。

    当段落内包含图片时自动切换为单倍行距，防止固定行距裁切图片。
    """
    raw_lines = (content or "").replace("\r\n", "\n").split("\n")
    lines = [line for line in raw_lines if line.strip() != ""]
    if not lines:
        if prefix_text:
            p = doc.add_paragraph()
            _configure_paragraph_spacing(p, space_after_pt=space_after_pt)
            _add_styled_run(p, prefix_text, east_asia=east_asia, size_pt=size_pt, bold=prefix_bold)
        return

    for idx, line in enumerate(lines):
        p = doc.add_paragraph()
        has_image_in_line = False
        if idx == 0 and prefix_text:
            _add_styled_run(p, prefix_text, east_asia=east_asia, size_pt=size_pt, bold=prefix_bold)

        last_pos = 0
        for match in _IMAGE_TOKEN_PATTERN.finditer(line):
            before = line[last_pos : match.start()]
            if before:
                _append_inline_markdown(p, before, east_asia=east_asia, size_pt=size_pt)

            img_ref = match.group(1) or match.group(2) or ""
            img_bytes = _lookup_image_bytes(img_ref, images)
            if img_bytes:
                has_image_in_line = True
                run = p.add_run()
                pic_width = _compute_picture_width(img_bytes)
                if pic_width is not None:
                    run.add_picture(io.BytesIO(img_bytes), width=pic_width)
                else:
                    run.add_picture(io.BytesIO(img_bytes))
            else:
                _add_styled_run(p, f"[图片: {img_ref}]", east_asia=east_asia, size_pt=size_pt)

            last_pos = match.end()

        tail = line[last_pos:]
        if tail:
            _append_inline_markdown(p, tail, east_asia=east_asia, size_pt=size_pt)

        _configure_paragraph_spacing(
            p,
            space_after_pt=space_after_pt,
            line_spacing_pt=None if has_image_in_line else _DEFAULT_LINE_SPACING_PT,
        )


def _setup_a4_page_and_styles(doc: Document, request: PaperExportRequest) -> None:
    """初始化上海 A4 纵向页面规格、默认字体样式与页眉页脚。"""
    normal_style = doc.styles["Normal"]
    normal_style.font.name = "Times New Roman"
    normal_style.font.size = Pt(12)
    r_pr = normal_style._element.get_or_add_rPr()
    r_fonts = r_pr.rFonts
    if r_fonts is None:
        r_fonts = OxmlElement("w:rFonts")
        r_pr.insert(0, r_fonts)
    r_fonts.set(qn("w:ascii"), "Times New Roman")
    r_fonts.set(qn("w:hAnsi"), "Times New Roman")
    r_fonts.set(qn("w:cs"), "Times New Roman")
    r_fonts.set(qn("w:eastAsia"), "SimSun")

    section = doc.sections[0]
    section.page_width = Mm(210)
    section.page_height = Mm(297)
    section.top_margin = Cm(2.5)
    section.bottom_margin = Cm(2.5)
    section.left_margin = Cm(2.0)
    section.right_margin = Cm(2.0)
    section.header_distance = Cm(1.2)
    section.footer_distance = Cm(1.2)

    # 仅保留居中页码页脚，不添加顶部学科/学校/班级/姓名/学号等冗余页眉（直接从主标题开始）
    footer = section.footer
    footer_p = footer.paragraphs[0]
    _configure_paragraph_spacing(
        footer_p,
        align=WD_ALIGN_PARAGRAPH.CENTER,
        space_after_pt=0.0,
        line_spacing_pt=None,
    )
    _add_styled_run(footer_p, "第 ", east_asia="SimSun", size_pt=9.5)
    _add_field_run(footer_p, "PAGE", east_asia="SimSun", size_pt=9.5)
    _add_styled_run(footer_p, " 页 共 ", east_asia="SimSun", size_pt=9.5)
    _add_field_run(footer_p, "NUMPAGES", east_asia="SimSun", size_pt=9.5)
    _add_styled_run(footer_p, " 页", east_asia="SimSun", size_pt=9.5)


def _render_document_header(doc: Document, request: PaperExportRequest) -> None:
    """渲染试卷主标题、副标题及可选的卷首“考生注意”（参考答案模式标题后直接加“参考答案”，不显示副标题）。"""
    title_p = doc.add_paragraph()
    _configure_paragraph_spacing(
        title_p,
        align=WD_ALIGN_PARAGRAPH.CENTER,
        space_before_pt=2.0,
        space_after_pt=8.0 if request.mode == "answer" else 4.0,
        line_spacing_pt=None,
    )
    base_title = (request.title or "未命名试卷").strip()
    display_title = (
        base_title
        if (request.mode != "answer" or base_title.endswith("参考答案"))
        else f"{base_title}参考答案"
    )
    # 主标题：黑体小二（18pt）加粗居中
    _add_styled_run(title_p, display_title, east_asia="SimHei", size_pt=18.0, bold=True)

    if request.mode == "paper" and request.subtitle and request.subtitle.strip():
        sub_p = doc.add_paragraph()
        _configure_paragraph_spacing(
            sub_p,
            align=WD_ALIGN_PARAGRAPH.CENTER,
            space_before_pt=0.0,
            space_after_pt=8.0,
            line_spacing_pt=None,
        )
        _add_styled_run(
            sub_p,
            request.subtitle.strip(),
            east_asia="SimSun",
            size_pt=12.0,
            bold=False,
        )

    # 试卷模式下若存在“考生注意”，按上海标准排版在副标题下方渲染
    if request.mode == "paper" and request.examNotice and request.examNotice.strip():
        lines = [line.strip() for line in request.examNotice.strip().splitlines() if line.strip()]
        if lines:
            has_heading = lines[0].startswith(("考生注意", "注意事项"))
            if not has_heading:
                notice_head_p = doc.add_paragraph()
                _configure_paragraph_spacing(
                    notice_head_p,
                    space_before_pt=2.0,
                    space_after_pt=2.0,
                    keep_with_next=True,
                )
                _add_styled_run(notice_head_p, "考生注意：", east_asia="SimSun", size_pt=11.0, bold=True)

            for idx, line in enumerate(lines):
                is_first_heading = idx == 0 and has_heading
                notice_p = doc.add_paragraph()
                _configure_paragraph_spacing(
                    notice_p,
                    space_before_pt=2.0 if is_first_heading else 0.0,
                    space_after_pt=6.0 if idx == len(lines) - 1 else 2.0,
                    keep_with_next=is_first_heading,
                )
                if not is_first_heading:
                    notice_p.paragraph_format.left_indent = Cm(0.74)
                _add_styled_run(
                    notice_p,
                    line,
                    east_asia="SimSun",
                    size_pt=11.0,
                    bold=is_first_heading,
                )


def _format_question_prefix(
    no: Optional[str],
    fallback_index: int,
    is_sub: bool = False,
) -> str:
    """规范化题号或子问编号前缀。"""
    raw = (no or "").strip()
    if not raw:
        return f"（{fallback_index}）" if is_sub else f"{fallback_index}. "

    if is_sub:
        if raw.startswith(("(", "（")):
            return f"{raw} "
        if raw.isdigit():
            return f"（{raw}）"
        return f"{raw} "

    if raw.endswith((".", "．", "、")):
        return f"{raw} "
    return f"{raw}. "


def _format_option_label(key: str, is_number_selection: bool) -> str:
    """格式化选项标签，编号选填保留原始编号（如 ①②③），常规选择题添加点号。"""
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


def _render_options(
    doc: Document,
    options: list[ExportOption],
    question_type: str,
    images: dict[str, str],
) -> None:
    """渲染选择题或编号选填备选池选项。"""
    if not options:
        return

    upper_type = (question_type or "").strip().upper()
    is_num_sel = upper_type == "NUMBER_SELECTION" or any(
        opt.key.strip().startswith(("①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧"))
        for opt in options
    )

    has_image = any(_IMAGE_TOKEN_PATTERN.search(opt.content or "") for opt in options)
    formatted_items = [
        f"{_format_option_label(opt.key, is_num_sel)} {opt.content.strip()}".strip()
        for opt in options
    ]

    # 编号选填且不含图片且单行总长适中时横向合并排布
    if not has_image and is_num_sel and sum(len(item) for item in formatted_items) <= 44:
        p = doc.add_paragraph()
        _configure_paragraph_spacing(p, space_after_pt=3.0)
        _add_styled_run(p, "    " + "    ".join(formatted_items), east_asia="SimSun", size_pt=12.0)
        return

    # 常规客观题短选项支持两列并排，长选项每行一条
    if not has_image and len(formatted_items) == 4 and all(len(item) <= 16 for item in formatted_items):
        row1 = doc.add_paragraph()
        _configure_paragraph_spacing(row1, space_after_pt=2.0)
        _add_styled_run(
            row1,
            f"    {formatted_items[0]:<18}    {formatted_items[1]}",
            east_asia="SimSun",
            size_pt=12.0,
        )
        row2 = doc.add_paragraph()
        _configure_paragraph_spacing(row2, space_after_pt=3.0)
        _add_styled_run(
            row2,
            f"    {formatted_items[2]:<18}    {formatted_items[3]}",
            east_asia="SimSun",
            size_pt=12.0,
        )
        return

    for item_text in formatted_items:
        _render_rich_text(
            doc,
            item_text,
            images=images,
            prefix_text="    ",
            size_pt=12.0,
            space_after_pt=2.0,
        )


def _render_question_for_paper(
    doc: Document,
    question: ExportQuestion,
    display_no: Optional[str],
    item_score: Optional[float],
    fallback_index: int,
    is_sub: bool,
    images: dict[str, str],
) -> None:
    """在 paper 模式下渲染单道独立题或情境题组子题。"""
    if question.localMaterial and question.localMaterial.strip():
        _render_rich_text(
            doc,
            question.localMaterial,
            images=images,
            size_pt=12.0,
            space_after_pt=3.0,
        )

    effective_no = display_no if not is_sub else (question.questionNo or display_no)
    if not effective_no and not is_sub:
        effective_no = question.questionNo
    no_prefix = _format_question_prefix(effective_no, fallback_index, is_sub=is_sub)

    effective_score = question.score if question.score is not None else item_score
    score_str = _format_score(effective_score)
    score_prefix = f"（{score_str}分）" if score_str else ""

    stem = question.stem or ""
    q_type = (question.questionType or "").strip().upper()
    if q_type == "FILL_IN_THE_BLANK" and "_" not in stem:
        stem = f"{stem} ______".strip()

    _render_rich_text(
        doc,
        stem,
        images=images,
        prefix_text=f"{no_prefix}{score_prefix}",
        size_pt=12.0,
        space_after_pt=3.0,
    )

    _render_options(doc, question.options, q_type, images)

    # 简答/探究类主观题预留留白作答区
    if q_type in ("ESSAY", "SHORT_ANSWER", "CALCULATION", "EXPERIMENT"):
        for blank_idx in range(2):
            blank_p = doc.add_paragraph()
            _configure_paragraph_spacing(blank_p, space_after_pt=3.0)
            if blank_idx == 0:
                _add_styled_run(blank_p, "答：", east_asia="SimSun", size_pt=12.0)


def _is_merged_single_group_section(section: ExportSection) -> bool:
    """判断大题栏目是否仅包含 1 个同名情境题组，若是则跳过题组重复标题行。"""
    if len(section.items) != 1:
        return False
    only = section.items[0]
    if only.itemType != "GROUP":
        return False
    sec_title = _SECTION_ORDINAL_PREFIX.sub("", (section.name or "").strip()).strip()
    group_title = (only.title or "").strip()
    if not sec_title or not group_title:
        return False
    return sec_title == group_title or sec_title in group_title or group_title in sec_title


def _render_paper_section(
    doc: Document,
    section: ExportSection,
    images: dict[str, str],
    running_no: int,
) -> int:
    """在 paper 模式下渲染一个大题栏目及其全部题目。"""
    merged_single = _is_merged_single_group_section(section)
    sec_p = doc.add_paragraph()
    _configure_paragraph_spacing(
        sec_p,
        space_before_pt=10.0,
        space_after_pt=4.0,
        line_spacing_pt=None,
        keep_with_next=True,
    )
    sec_text = section.name
    if section.description and section.description.strip():
        sec_text = f"{sec_text}  {section.description.strip()}"
    # 大题标题：黑体四号（14pt）加粗
    _add_styled_run(sec_p, sec_text, east_asia="SimHei", size_pt=14.0, bold=True)

    for item in section.items:
        if item.itemType == "STANDALONE":
            if item.question is None:
                continue
            _render_question_for_paper(
                doc=doc,
                question=item.question,
                display_no=item.displayNo,
                item_score=item.score,
                fallback_index=running_no,
                is_sub=False,
                images=images,
            )
            running_no += 1
        else:
            _render_group_for_paper(doc, item, images, running_no, skip_group_title=merged_single)
            running_no += 1

    return running_no


def _render_group_for_paper(
    doc: Document,
    item: ExportItem,
    images: dict[str, str],
    fallback_index: int,
    skip_group_title: bool = False,
) -> None:
    """在 paper 模式下渲染情境题组（主题、共享材料与递进子题）。"""
    if not skip_group_title:
        no_prefix = _format_question_prefix(item.displayNo, fallback_index, is_sub=False)
        score_str = _format_score(item.score)
        score_suffix = f"（共 {score_str} 分）" if score_str else ""
        group_title = (item.title or "综合情境题").strip()

        header_p = doc.add_paragraph()
        _configure_paragraph_spacing(
            header_p,
            space_before_pt=6.0,
            space_after_pt=3.0,
            keep_with_next=True,
        )
        _add_styled_run(
            header_p,
            f"{no_prefix}{group_title}{score_suffix}",
            east_asia="SimSun",
            size_pt=12.0,
            bold=True,
        )

    if item.sharedMaterial and item.sharedMaterial.strip():
        _render_rich_text(
            doc,
            item.sharedMaterial,
            images=images,
            size_pt=12.0,
            space_after_pt=4.0,
        )

    for sub_idx, sub in enumerate(item.subQuestions, start=1):
        _render_question_for_paper(
            doc=doc,
            question=sub,
            display_no=None,
            item_score=None,
            fallback_index=sub_idx,
            is_sub=True,
            images=images,
        )


def _render_scoring_rubric_table(
    doc: Document,
    rubric: list[ExportScoringPoint],
) -> None:
    """渲染分步采分点评分标准明细表。"""
    if not rubric:
        return

    table = doc.add_table(rows=1, cols=3)
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    table.style = "Table Grid"

    col_widths = (Cm(2.2), Cm(12.3), Cm(2.5))
    headers = ("序号", "采分点与评分细则", "分值")

    header_cells = table.rows[0].cells
    for idx, text in enumerate(headers):
        cell = header_cells[idx]
        cell.width = col_widths[idx]
        shading = parse_xml(f'<w:shd {nsdecls("w")} w:fill="F2F4F7"/>')
        cell._tc.get_or_add_tcPr().append(shading)
        p = cell.paragraphs[0]
        _configure_paragraph_spacing(
            p,
            align=WD_ALIGN_PARAGRAPH.CENTER if idx != 1 else WD_ALIGN_PARAGRAPH.LEFT,
            space_after_pt=1.0,
            line_spacing_pt=None,
        )
        _add_styled_run(p, text, east_asia="SimSun", size_pt=10.5, bold=True)

    for step_idx, sp in enumerate(rubric, start=1):
        row_cells = table.add_row().cells
        row_cells[0].width = col_widths[0]
        row_cells[1].width = col_widths[1]
        row_cells[2].width = col_widths[2]

        p0 = row_cells[0].paragraphs[0]
        _configure_paragraph_spacing(p0, align=WD_ALIGN_PARAGRAPH.CENTER, space_after_pt=1.0, line_spacing_pt=None)
        _add_styled_run(p0, f"采分点 {step_idx}", east_asia="SimSun", size_pt=10.5)

        point_text = sp.point.strip()
        if sp.note and sp.note.strip():
            point_text = f"{point_text}（{sp.note.strip()}）"
        p1 = row_cells[1].paragraphs[0]
        _configure_paragraph_spacing(p1, align=WD_ALIGN_PARAGRAPH.LEFT, space_after_pt=1.0, line_spacing_pt=None)
        _add_styled_run(p1, point_text, east_asia="SimSun", size_pt=10.5)

        score_val = _format_score(sp.score)
        score_text = f"{score_val} 分" if score_val is not None else "-"
        p2 = row_cells[2].paragraphs[0]
        _configure_paragraph_spacing(p2, align=WD_ALIGN_PARAGRAPH.CENTER, space_after_pt=1.0, line_spacing_pt=None)
        _add_styled_run(p2, score_text, east_asia="SimSun", size_pt=10.5)

    spacer = doc.add_paragraph()
    _configure_paragraph_spacing(spacer, space_after_pt=2.0, line_spacing_pt=None)


def _render_question_for_answer(
    doc: Document,
    question: ExportQuestion,
    display_no: Optional[str],
    item_score: Optional[float],
    fallback_index: int,
    is_sub: bool,
    images: dict[str, str],
) -> None:
    """在 answer 模式下输出参考答案、分步采分点明细表及解析。"""
    effective_no = display_no if not is_sub else (question.questionNo or display_no)
    if not effective_no and not is_sub:
        effective_no = question.questionNo
    no_prefix = _format_question_prefix(effective_no, fallback_index, is_sub=is_sub)

    effective_score = question.score if question.score is not None else item_score
    score_str = _format_score(effective_score)
    score_prefix = f"（{score_str}分）" if score_str else ""

    answer_text = (question.answer or "").strip() or "略"
    _render_rich_text(
        doc,
        answer_text,
        images=images,
        prefix_text=f"{no_prefix}{score_prefix}",
        prefix_bold=False,
        size_pt=12.0,
        space_after_pt=3.0,
    )

    if question.scoringRubric:
        rubric_title_p = doc.add_paragraph()
        _configure_paragraph_spacing(rubric_title_p, space_after_pt=2.0, keep_with_next=True)
        _add_styled_run(rubric_title_p, "评分标准", east_asia="SimSun", size_pt=12.0, bold=True)
        _render_scoring_rubric_table(doc, question.scoringRubric)


def _render_answer_section(
    doc: Document,
    section: ExportSection,
    images: dict[str, str],
    running_no: int,
) -> int:
    """在 answer 模式下渲染一个大题栏目及其参考答案与评分标准。"""
    merged_single = _is_merged_single_group_section(section)
    sec_p = doc.add_paragraph()
    _configure_paragraph_spacing(
        sec_p,
        space_before_pt=10.0,
        space_after_pt=4.0,
        line_spacing_pt=None,
        keep_with_next=True,
    )
    _add_styled_run(sec_p, section.name, east_asia="SimHei", size_pt=14.0, bold=True)

    for item in section.items:
        if item.itemType == "STANDALONE":
            if item.question is None:
                continue
            _render_question_for_answer(
                doc=doc,
                question=item.question,
                display_no=item.displayNo,
                item_score=item.score,
                fallback_index=running_no,
                is_sub=False,
                images=images,
            )
            running_no += 1
        else:
            if not merged_single:
                no_prefix = _format_question_prefix(item.displayNo, running_no, is_sub=False)
                score_str = _format_score(item.score)
                score_suffix = f"（共 {score_str} 分）" if score_str else ""
                group_title = (item.title or "综合情境题").strip()

                gp = doc.add_paragraph()
                _configure_paragraph_spacing(gp, space_before_pt=6.0, space_after_pt=3.0, keep_with_next=True)
                _add_styled_run(
                    gp,
                    f"{no_prefix}{group_title}{score_suffix}",
                    east_asia="SimSun",
                    size_pt=12.0,
                    bold=True,
                )

            for sub_idx, sub in enumerate(item.subQuestions, start=1):
                _render_question_for_answer(
                    doc=doc,
                    question=sub,
                    display_no=None,
                    item_score=None,
                    fallback_index=sub_idx,
                    is_sub=True,
                    images=images,
                )
            running_no += 1

    return running_no


def export_paper_to_docx(request: PaperExportRequest) -> bytes:
    """
    无状态导出上海 A4 规范 Word 文档字节流。

    每次调用均在独立内存 Document 实例中构建，不保留任何共享或全局变量状态。
    """
    doc = Document()
    _setup_a4_page_and_styles(doc, request)
    _render_document_header(doc, request)

    running_no = 1
    for section in request.sections:
        if request.mode == "answer":
            running_no = _render_answer_section(doc, section, request.images, running_no)
        else:
            running_no = _render_paper_section(doc, section, request.images, running_no)

    output_stream = io.BytesIO()
    doc.save(output_stream)
    return output_stream.getvalue()
