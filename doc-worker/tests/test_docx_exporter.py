"""上海 A4 规范 Word 导出服务与 /api/v1/export/paper 接口单元测试。"""

import base64
import io
import unittest
from concurrent.futures import ThreadPoolExecutor

from docx import Document
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml.ns import qn
from fastapi.testclient import TestClient

from app.core.security import DEFAULT_INTERNAL_TOKEN
from app.main import app

# 最小合法 1x1 PNG 二进制数据
_PNG_1X1_BYTES = (
    b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01"
    b"\x08\x02\x00\x00\x00\x90wS\xde\x00\x00\x00\x0cIDATx\x9cc\xf8\xcf\xc0"
    b"\x00\x00\x03\x01\x01\x00\x18\xdd\x8d\xb0\x00\x00\x00\x00IEND\xaeB`\x82"
)
_PNG_1X1_B64 = base64.b64encode(_PNG_1X1_BYTES).decode("ascii")
_PNG_1X1_DATA_URI = f"data:image/png;base64,{_PNG_1X1_B64}"

DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"


def _build_sample_payload(mode: str = "paper") -> dict:
    """构造覆盖独立题与上海特色情境题组（含内嵌图片与编号选填）的导出请求体。"""
    return {
        "mode": mode,
        "title": "2026学年上海市普通高中学业水平等级性考试生物学模拟卷",
        "subtitle": "考试时间：60分钟    满分：100分",
        "examInfo": "上海市教研室联合命题",
        "images": {
            "/api/files/1001": _PNG_1X1_DATA_URI,
            "/api/files/1002": _PNG_1X1_B64,
        },
        "sections": [
            {
                "name": "一、选择题",
                "description": "（本大题共 2 小题，每小题 2 分，共 4 分）",
                "items": [
                    {
                        "itemType": "STANDALONE",
                        "displayNo": "1",
                        "score": 2,
                        "question": {
                            "questionNo": "1",
                            "questionType": "SINGLE_CHOICE",
                            "stem": "下列细胞器中，具有双层膜结构且能进行光合作用的是",
                            "options": [
                                {"key": "A", "content": "核糖体"},
                                {"key": "B", "content": "叶绿体"},
                                {"key": "C", "content": "内质网"},
                                {"key": "D", "content": "溶酶体"},
                            ],
                            "score": 2,
                            "answer": "B",
                            "analysis": "叶绿体具有双层膜，是植物细胞进行光合作用的场所。",
                        },
                    }
                ],
            },
            {
                "name": "二、综合题",
                "description": "（本大题围绕真实科研情境命题，共 12 分）",
                "items": [
                    {
                        "itemType": "GROUP",
                        "displayNo": "2",
                        "score": 12,
                        "title": "高寒草甸生态调控与光反应机制",
                        "sharedMaterial": (
                            "青藏高原高寒草甸在放牧干扰下出现退化趋势。科研团队测定了不同放牧强度下"
                            "植物群落生产力与土壤微生物活性，实验装置示意图如下：\n"
                            "![实验装置](/api/files/1001)"
                        ),
                        "subQuestions": [
                            {
                                "questionNo": "(1)",
                                "questionType": "NUMBER_SELECTION",
                                "stem": "在生态系统中，植物属于______，微生物主要属于______（填编号）。",
                                "options": [
                                    {"key": "①", "content": "生产者"},
                                    {"key": "②", "content": "初级消费者"},
                                    {"key": "③", "content": "分解者"},
                                    {"key": "④", "content": "次级消费者"},
                                ],
                                "score": 4,
                                "answer": "①；③",
                                "analysis": "绿色植物通过光合作用固定碳，属于生产者；腐生微生物属于分解者。",
                            },
                            {
                                "questionNo": "(2)",
                                "localMaterial": "进一步测得净光合速率随光照强度变化曲线：\n![曲线图](/api/files/1002)",
                                "questionType": "ESSAY",
                                "stem": "请结合实验结果，阐明适度放牧提升群落稳定性的生态学机理。",
                                "score": 8,
                                "answer": "适度放牧可抑制优势种过度竞争，提高物种丰富度并促进物质循环。",
                                "scoringRubric": [
                                    {"point": "指出适度放牧降低优势种竞争排斥", "score": 3},
                                    {"point": "说明群落物种多样性或营养结构复杂度提高", "score": 3},
                                    {"point": "结合恢复力/抵抗力稳定性给出因果结论", "score": 2},
                                ],
                                "analysis": "从种间竞争、生物多样性与生态系统自我调节能力三个层次作答。",
                            },
                        ],
                    }
                ],
            },
        ],
    }


def _collect_all_document_text(doc: Document) -> str:
    """提取文档段落与表格中的全部文本。"""
    parts: list[str] = [p.text for p in doc.paragraphs]
    for table in doc.tables:
        for row in table.rows:
            for cell in row.cells:
                parts.append(cell.text)
    return "\n".join(parts)


class TestDocxExporter(unittest.TestCase):
    """验证 /api/v1/export/paper 接口鉴权、上海 A4 排版规范及双模式导出能力。"""

    def setUp(self) -> None:
        self.headers = {"X-Internal-Token": DEFAULT_INTERNAL_TOKEN}
        self.client = TestClient(app)
        self.client.__enter__()

    def tearDown(self) -> None:
        self.client.__exit__(None, None, None)

    def test_export_requires_valid_internal_token(self) -> None:
        """无 Token 或错误 Token 调用导出接口应被拦截（401 / 403）。"""
        payload = _build_sample_payload(mode="paper")

        resp_missing = self.client.post("/api/v1/export/paper", json=payload)
        self.assertEqual(resp_missing.status_code, 401)

        resp_wrong = self.client.post(
            "/api/v1/export/paper",
            json=payload,
            headers={"X-Internal-Token": "invalid-token"},
        )
        self.assertEqual(resp_wrong.status_code, 403)

    def test_export_paper_mode_shanghai_a4_and_images(self) -> None:
        """paper 模式应返回符合上海 A4 规范、含页眉页脚、情境题组、编号选填与内嵌图片的 .docx。"""
        payload = _build_sample_payload(mode="paper")
        resp = self.client.post("/api/v1/export/paper", json=payload, headers=self.headers)
        self.assertEqual(resp.status_code, 200)
        self.assertIn(DOCX_MIME, resp.headers.get("content-type", ""))
        self.assertIn("attachment;", resp.headers.get("content-disposition", ""))

        doc = Document(io.BytesIO(resp.content))
        section = doc.sections[0]

        # 校验 A4 纵向宽高与页边距（210mm × 297mm，上下 2.5cm，左右 2.0cm）
        self.assertAlmostEqual(section.page_width.mm, 210.0, delta=0.5)
        self.assertAlmostEqual(section.page_height.mm, 297.0, delta=0.5)
        self.assertAlmostEqual(section.top_margin.cm, 2.5, delta=0.05)
        self.assertAlmostEqual(section.bottom_margin.cm, 2.5, delta=0.05)
        self.assertAlmostEqual(section.left_margin.cm, 2.0, delta=0.05)
        self.assertAlmostEqual(section.right_margin.cm, 2.0, delta=0.05)

        # 校验无多余顶部页眉（不含学校/班级/姓名/学号），保留居中页码页脚
        header_text = "\n".join(p.text for p in section.header.paragraphs).strip()
        self.assertEqual(header_text, "")
        self.assertNotIn("学校", header_text)

        footer_p = section.footer.paragraphs[0]
        self.assertEqual(footer_p.alignment, WD_ALIGN_PARAGRAPH.CENTER)
        self.assertIn("第", footer_p.text)
        self.assertIn("页", footer_p.text)
        footer_xml = footer_p._element.xml
        self.assertIn("PAGE", footer_xml)
        self.assertIn("NUMPAGES", footer_xml)

        # 校验字体字号规范：主标题黑体 18pt 加粗居中，大题标题黑体 14pt 加粗，正文宋体+Times New Roman 12pt
        title_p = doc.paragraphs[0]
        self.assertEqual(title_p.alignment, WD_ALIGN_PARAGRAPH.CENTER)
        title_run = title_p.runs[0]
        self.assertEqual(title_run.font.size.pt, 18.0)
        self.assertTrue(title_run.bold)
        self.assertEqual(title_run._element.rPr.rFonts.get(qn("w:eastAsia")), "SimHei")

        section_para = next(p for p in doc.paragraphs if "一、选择题" in p.text)
        sec_run = section_para.runs[0]
        self.assertEqual(sec_run.font.size.pt, 14.0)
        self.assertTrue(sec_run.bold)
        self.assertEqual(sec_run._element.rPr.rFonts.get(qn("w:eastAsia")), "SimHei")

        stem_para = next(p for p in doc.paragraphs if "下列细胞器中" in p.text)
        stem_run = stem_para.runs[0]
        self.assertEqual(stem_run.font.size.pt, 12.0)
        self.assertEqual(stem_run.font.name, "Times New Roman")
        self.assertEqual(stem_run._element.rPr.rFonts.get(qn("w:eastAsia")), "SimSun")

        # 校验全部业务内容与内嵌图片（1x1 PNG Base64 与 data URI 均嵌入成功）
        full_text = _collect_all_document_text(doc)
        self.assertIn(payload["title"], full_text)
        self.assertIn("考试时间：60分钟", full_text)
        self.assertIn("一、选择题", full_text)
        self.assertIn("二、综合题", full_text)
        self.assertIn("高寒草甸生态调控与光反应机制", full_text)
        self.assertIn("青藏高原高寒草甸在放牧干扰下出现退化趋势", full_text)
        self.assertIn("进一步测得净光合速率随光照强度变化曲线", full_text)
        self.assertIn("① 生产者", full_text)
        self.assertIn("③ 分解者", full_text)
        self.assertGreaterEqual(len(doc.inline_shapes), 2)

    def test_export_answer_mode_includes_answers_and_scoring_rubric(self) -> None:
        """answer 模式标题后直接拼接“参考答案”、不显示考试时间/满分与解析，仅输出简洁答案及评分标准。"""
        payload = _build_sample_payload(mode="answer")
        resp = self.client.post("/api/v1/export/paper", json=payload, headers=self.headers)
        self.assertEqual(resp.status_code, 200)
        self.assertIn(DOCX_MIME, resp.headers.get("content-type", ""))

        doc = Document(io.BytesIO(resp.content))
        full_text = _collect_all_document_text(doc)

        self.assertIn(f"{payload['title']}参考答案", full_text)
        self.assertNotIn("考试时间：", full_text)
        self.assertNotIn("【参考答案】", full_text)
        self.assertNotIn("【解析】", full_text)
        self.assertIn("一、选择题", full_text)
        self.assertIn("二、综合题", full_text)
        self.assertIn("1. （2分）B", full_text)
        self.assertIn("①；③", full_text)
        self.assertIn("适度放牧可抑制优势种过度竞争", full_text)
        self.assertIn("指出适度放牧降低优势种竞争排斥", full_text)
        self.assertIn("3 分", full_text)
        self.assertIn("2 分", full_text)
        self.assertGreaterEqual(len(doc.tables), 1)

    def test_export_stateless_concurrent_requests_do_not_bleed(self) -> None:
        """并发请求导出不同试卷时，输出文档互相完全独立。"""
        payload_a = _build_sample_payload(mode="paper")
        payload_a["title"] = "并发导出测试卷A"
        payload_b = _build_sample_payload(mode="answer")
        payload_b["title"] = "并发导出测试卷B"

        def _post(body: dict) -> bytes:
            response = self.client.post("/api/v1/export/paper", json=body, headers=self.headers)
            self.assertEqual(response.status_code, 200)
            return response.content

        with ThreadPoolExecutor(max_workers=2) as pool:
            fut_a = pool.submit(_post, payload_a)
            fut_b = pool.submit(_post, payload_b)
            bytes_a = fut_a.result()
            bytes_b = fut_b.result()

        text_a = _collect_all_document_text(Document(io.BytesIO(bytes_a)))
        text_b = _collect_all_document_text(Document(io.BytesIO(bytes_b)))
        self.assertIn("并发导出测试卷A", text_a)
        self.assertNotIn("并发导出测试卷B", text_a)
        self.assertIn("并发导出测试卷B", text_b)
        self.assertNotIn("并发导出测试卷A", text_b)

    def test_export_paper_exam_notice_optional(self) -> None:
        """paper 模式下传入 examNotice 应按上海规范渲染“考生注意”，未传时不渲染该标题。"""
        payload_without_notice = _build_sample_payload(mode="paper")
        resp_empty = self.client.post("/api/v1/export/paper", json=payload_without_notice, headers=self.headers)
        self.assertEqual(resp_empty.status_code, 200)
        text_empty = _collect_all_document_text(Document(io.BytesIO(resp_empty.content)))
        self.assertNotIn("考生注意：", text_empty)

        payload_with_notice = _build_sample_payload(mode="paper")
        payload_with_notice["examNotice"] = (
            "1. 本考试分设试卷和答题纸。作答必须涂或写在答题纸上。\n"
            "2. “单选”指每题只有一个选项为正确答案。"
        )
        resp_notice = self.client.post("/api/v1/export/paper", json=payload_with_notice, headers=self.headers)
        self.assertEqual(resp_notice.status_code, 200)
        text_notice = _collect_all_document_text(Document(io.BytesIO(resp_notice.content)))
        self.assertIn("考生注意：", text_notice)
        self.assertIn("本考试分设试卷和答题纸", text_notice)
        self.assertIn("“单选”指每题只有一个选项为正确答案", text_notice)

    def test_export_paper_pdf_mode_renders_html_via_chromium_without_libreoffice(self) -> None:
        """outputFormat=pdf 应通过无头 Chromium 渲染印刷级 HTML（不含顶部冗余页眉、合并同名大题、保护公式）。"""
        from app.services.pdf_exporter import ChromiumPdfService

        captured: dict[str, str] = {}

        async def _fake_renderer(html_content: str) -> bytes:
            captured["html"] = html_content
            return b"%PDF-1.4\n%quest-forge-chromium-test\n%%EOF"

        prev_service = getattr(app.state, "chromium_pdf_service", None)
        app.state.chromium_pdf_service = ChromiumPdfService(renderer=_fake_renderer)
        try:
            payload = _build_sample_payload(mode="paper")
            payload["outputFormat"] = "pdf"
            payload["sections"][1]["name"] = "二、高寒草甸生态调控与光反应机制"
            payload["sections"][0]["items"][0]["question"]["stem"] = "下列细胞器中，能合成 $\\text{CO}_2$ 与 ATP 的是（  ）"
            response = self.client.post("/api/v1/export/paper", json=payload, headers=self.headers)
        finally:
            if prev_service is None:
                if hasattr(app.state, "chromium_pdf_service"):
                    delattr(app.state, "chromium_pdf_service")
            else:
                app.state.chromium_pdf_service = prev_service

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.headers.get("content-type"), "application/pdf")
        self.assertIn("paper.pdf", response.headers.get("content-disposition", ""))
        self.assertTrue(response.content.startswith(b"%PDF-1.4"))

        rendered_html = captured.get("html", "")
        self.assertIn(payload["title"], rendered_html)
        self.assertNotIn("学校______", rendered_html)
        self.assertNotIn("学科：生物学", rendered_html)
        # 同名大题“二、高寒草甸生态调控与光反应机制”下不再重复输出 group-title
        self.assertNotIn('<h3 class="group-title">', rendered_html)
        # 内嵌图片与 LaTeX 公式均完整保留
        self.assertIn("data:image/png;base64,", rendered_html)
        self.assertIn("$\\text{CO}_2$", rendered_html)
        self.assertIn("Songti SC", rendered_html)
        self.assertIn("Times New Roman", rendered_html)

    def test_pdf_html_renders_ocr_html_table_center_and_strips_unsafe_tags(self) -> None:
        """PDF HTML 渲染器应正确保留 OCR 输出的 HTML 表格、<br/> 与 <center> 图注，并剔除脚本注入。"""
        from app.schemas.export import PaperExportRequest
        from app.services.pdf_exporter import render_paper_html

        payload = _build_sample_payload(mode="paper")
        payload["sections"][1]["items"][0]["sharedMaterial"] = (
            "<center>图5</center>\n\n"
            "<table><tr><td rowspan=\"2\">实验目的</td><td>实验操作</td></tr>"
            "<tr><td>(1) 对照组<br/>(2) 实验组</td></tr></table>"
            "<script>alert(1)</script>"
        )
        rendered_html = render_paper_html(PaperExportRequest.model_validate(payload))

        self.assertIn("<center>图5</center>", rendered_html)
        self.assertIn('<td rowspan="2">实验目的</td>', rendered_html)
        self.assertIn("<br />", rendered_html)
        self.assertNotIn("&lt;table&gt;", rendered_html)
        self.assertNotIn("&lt;center&gt;", rendered_html)
        self.assertNotIn("alert(1)", rendered_html)

    def test_pdf_answer_mode_omits_subtitle_analysis_and_redundant_label(self) -> None:
        """PDF 参考答案模式标题直接拼“参考答案”，不显示考试时间/满分、【参考答案】与解析，保留评分标准。"""
        from app.schemas.export import PaperExportRequest
        from app.services.pdf_exporter import render_paper_html

        payload = _build_sample_payload(mode="answer")
        rendered_html = render_paper_html(PaperExportRequest.model_validate(payload))

        self.assertIn(f"{payload['title']}参考答案", rendered_html)
        self.assertNotIn("考试时间：", rendered_html)
        self.assertNotIn("满分：", rendered_html)
        self.assertNotIn("【参考答案】", rendered_html)
        self.assertNotIn("【解析】", rendered_html)
        self.assertIn("评分标准", rendered_html)
        self.assertIn("指出适度放牧降低优势种竞争排斥", rendered_html)


if __name__ == "__main__":
    unittest.main()
