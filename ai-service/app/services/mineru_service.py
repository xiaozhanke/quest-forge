"""基于 MinerU 的无状态 PDF 转 Markdown 服务。"""

import asyncio
import logging
import os
import shutil
from pathlib import Path

from app.services.markdown_utils import normalize_markdown_image_paths

logger = logging.getLogger(__name__)


class MineruService:
    """使用 MinerU Python API 处理 PDF 文件的无状态服务。"""

    def __init__(self) -> None:
        # 严格保持无状态：严禁保存任何任务级临时路径或业务配置
        pass

    async def convert_pdf_to_markdown(
        self,
        file_path: str,
        output_dir: str,
        lang: str = "ch",
        parse_method: str = "ocr",
    ) -> tuple[str, Path]:
        """
        使用 MinerU Python API 将 PDF 异步转换为 Markdown。

        :param file_path: PDF 文件路径
        :param output_dir: 本次任务独立的输出目录
        :param lang: 语言选项，默认 'ch'（中文）
        :param parse_method: 解析方法，'ocr' / 'auto' / 'txt'
        :return: (规范化图片引用后的 Markdown 内容, 实际图片目录 Path)
        """
        os.makedirs(output_dir, exist_ok=True)

        logger.info("开始使用 MinerU (hybrid-auto-engine) 处理 PDF: %s", file_path)
        logger.info("输出目录: %s, 语言: %s, 方法: %s", output_dir, lang, parse_method)

        loop = asyncio.get_running_loop()
        md_content, images_dir = await loop.run_in_executor(
            None,
            lambda: self._do_parse(file_path, output_dir, lang, parse_method),
        )

        # 统一规范化 Markdown 图片引用为相对路径 images/<filename>
        normalized_md = normalize_markdown_image_paths(md_content)
        logger.info("MinerU 解析完成，Markdown 长度: %d", len(normalized_md))
        return normalized_md, images_dir

    def _do_parse(
        self,
        file_path: str,
        output_dir: str,
        lang: str,
        parse_method: str,
    ) -> tuple[str, Path]:
        """执行实际的 MinerU 解析（同步方法，在线程池中调用，按需延迟加载重型依赖）。"""
        from mineru.backend.hybrid.hybrid_analyze import doc_analyze as hybrid_doc_analyze
        from mineru.backend.vlm.vlm_middle_json_mkcontent import union_make as vlm_union_make
        from mineru.cli.common import prepare_env, read_fn
        from mineru.data.data_reader_writer import FileBasedDataWriter
        from mineru.utils.engine_utils import get_vlm_engine
        from mineru.utils.enum_class import MakeMode

        pdf_name = Path(file_path).stem
        pdf_bytes = read_fn(file_path)

        method_name = f"hybrid_{parse_method}"
        local_image_dir, local_md_dir = prepare_env(output_dir, pdf_name, method_name)
        image_writer = FileBasedDataWriter(local_image_dir)
        md_writer = FileBasedDataWriter(local_md_dir)

        logger.info("图片目录: %s, Markdown 目录: %s", local_image_dir, local_md_dir)

        backend = get_vlm_engine(inference_engine="auto", is_async=False)
        logger.info("使用 VLM 引擎: %s", backend)

        middle_json, _infer_result, _vlm_ocr_enable = hybrid_doc_analyze(
            pdf_bytes,
            image_writer=image_writer,
            backend=backend,
            parse_method=method_name,
            language=lang,
            inline_formula_enable=True,
        )

        pdf_info = middle_json["pdf_info"]
        image_dir_name = os.path.basename(local_image_dir)
        md_content = vlm_union_make(pdf_info, MakeMode.MM_MD, str(image_dir_name))

        md_writer.write_string(f"{pdf_name}.md", md_content)
        logger.info("已保存 MinerU 中间 Markdown 到: %s/%s.md", local_md_dir, pdf_name)

        return md_content, Path(local_image_dir)

    @staticmethod
    def cleanup(output_dir: str) -> None:
        """清理本次任务的临时输出目录。"""
        if os.path.exists(output_dir):
            try:
                shutil.rmtree(output_dir)
                logger.info("已清理临时目录: %s", output_dir)
            except Exception as exc:
                logger.warning("清理临时目录失败: %s, error: %s", output_dir, exc)


async def convert_pdf_to_markdown(
    file_path: str,
    output_dir: str,
    lang: str = "ch",
    parse_method: str = "ocr",
) -> tuple[str, Path]:
    """无状态函数入口：将 PDF 转换为标准化 Markdown 与图片目录。"""
    service = MineruService()
    return await service.convert_pdf_to_markdown(
        file_path=file_path,
        output_dir=output_dir,
        lang=lang,
        parse_method=parse_method,
    )
