import os
import shutil
import httpx
import logging
import asyncio
from pathlib import Path
from typing import Optional
import re

from loguru import logger as loguru_logger

# MinerU 相关导入
from mineru.cli.common import prepare_env, read_fn
from mineru.data.data_reader_writer import FileBasedDataWriter
from mineru.utils.enum_class import MakeMode
from mineru.utils.engine_utils import get_vlm_engine
from mineru.backend.hybrid.hybrid_analyze import doc_analyze as hybrid_doc_analyze
from mineru.backend.vlm.vlm_middle_json_mkcontent import union_make as vlm_union_make

# 配置日志
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)


class MineruService:
    """使用 MinerU Python API 处理 PDF 文件的服务（hybrid-auto-engine backend）"""
    
    def __init__(self, upload_api_url: str):
        self.upload_api_url = upload_api_url
        # 保存图片目录路径供后续使用
        self._images_dir: Optional[Path] = None
    
    async def convert_pdf_to_markdown(
        self, 
        file_path: str, 
        output_dir: str,
        lang: str = "ch",
        parse_method: str = "ocr"
    ) -> str:
        """
        使用 MinerU Python API 将 PDF 转换为 Markdown
        
        :param file_path: PDF 文件路径
        :param output_dir: 输出目录
        :param lang: 语言选项，默认 'ch' (中文)
        :param parse_method: 解析方法，'ocr' 或 'auto' 或 'txt'
        :return: 转换后的 Markdown 内容
        """
        # 确保输出目录存在
        if not os.path.exists(output_dir):
            os.makedirs(output_dir)
        
        logger.info(f"开始使用 MinerU (hybrid-auto-engine) 处理 PDF: {file_path}")
        logger.info(f"输出目录: {output_dir}, 语言: {lang}, 方法: {parse_method}")
        
        try:
            # 在线程池中执行阻塞的 MinerU 解析（避免阻塞事件循环）
            loop = asyncio.get_event_loop()
            result = await loop.run_in_executor(
                None,
                lambda: self._do_parse(file_path, output_dir, lang, parse_method)
            )
            
            md_content, images_dir = result
            self._images_dir = images_dir
            
            logger.info(f"MinerU 解析完成，Markdown 长度: {len(md_content)}")
            return md_content
            
        except Exception as e:
            logger.error(f"MinerU 解析异常: {e}")
            raise
    
    def _do_parse(
        self, 
        file_path: str, 
        output_dir: str, 
        lang: str, 
        parse_method: str
    ) -> tuple[str, Path]:
        """
        执行实际的 MinerU 解析（同步方法，在线程池中调用）
        
        使用 hybrid-auto-engine backend 进行解析
        """
        # 读取 PDF 文件
        pdf_name = Path(file_path).stem
        pdf_bytes = read_fn(file_path)
        
        # 准备输出目录
        # 使用 hybrid_{parse_method} 作为方法名
        method_name = f"hybrid_{parse_method}"
        local_image_dir, local_md_dir = prepare_env(output_dir, pdf_name, method_name)
        image_writer = FileBasedDataWriter(local_image_dir)
        md_writer = FileBasedDataWriter(local_md_dir)
        
        logger.info(f"图片目录: {local_image_dir}")
        logger.info(f"Markdown 目录: {local_md_dir}")
        
        # 获取 VLM 引擎
        backend = get_vlm_engine(inference_engine='auto', is_async=False)
        logger.info(f"使用 VLM 引擎: {backend}")
        
        # 使用 hybrid backend 进行文档分析
        # 参数说明:
        # - pdf_bytes: PDF 字节
        # - image_writer: 图片写入器
        # - backend: VLM 引擎类型
        # - parse_method: 解析方法
        # - language: 语言
        # - inline_formula_enable: 是否启用行内公式
        middle_json, infer_result, _vlm_ocr_enable = hybrid_doc_analyze(
            pdf_bytes,
            image_writer=image_writer,
            backend=backend,
            parse_method=method_name,
            language=lang,
            inline_formula_enable=True
        )
        
        pdf_info = middle_json["pdf_info"]
        
        # 生成 Markdown 内容
        image_dir = str(os.path.basename(local_image_dir))
        md_content = vlm_union_make(pdf_info, MakeMode.MM_MD, image_dir)
        
        # 保存 Markdown 文件
        md_writer.write_string(f"{pdf_name}.md", md_content)
        logger.info(f"已保存 Markdown 到: {local_md_dir}/{pdf_name}.md")
        
        return md_content, Path(local_image_dir)
    
    async def process_images_in_markdown(self, markdown_content: str, output_dir: str) -> str:
        """
        处理 Markdown 中的图片：
        1. 扫描 ![alt](path) 引用
        2. 上传图片到 Java 后端
        3. 替换路径为远程 URL
        
        :param markdown_content: Markdown 内容
        :param output_dir: MinerU 输出目录（用于定位图片）
        :return: 处理后的 Markdown 内容
        """
        # 正则匹配图片链接: ![alt](path)
        pattern = r'!\[(.*?)\]\((.*?)\)'
        
        matches = re.findall(pattern, markdown_content)
        if not matches:
            logger.info("Markdown 中没有找到图片引用")
            return markdown_content
        
        # 建立本地路径到远程 URL 的映射
        path_map = {}
        
        # 获取 images 目录
        images_dir = self._images_dir
        if not images_dir:
            # 尝试查找 images 目录
            for img_dir in Path(output_dir).rglob("images"):
                if img_dir.is_dir():
                    images_dir = img_dir
                    break
        
        async with httpx.AsyncClient() as client:
            for alt, img_path in matches:
                # 尝试定位图片文件
                real_file_path = None
                
                # Case 1: 绝对路径
                if os.path.exists(img_path):
                    real_file_path = img_path
                # Case 2: 相对于 images 目录
                elif images_dir and os.path.exists(images_dir / img_path):
                    real_file_path = str(images_dir / img_path)
                # Case 3: 相对于 images 目录的父级（常见情况：images/xxx.png）
                elif images_dir and img_path.startswith("images/"):
                    potential_path = images_dir.parent / img_path
                    if potential_path.exists():
                        real_file_path = str(potential_path)
                # Case 4: 相对于 output_dir
                elif os.path.exists(os.path.join(output_dir, img_path)):
                    real_file_path = os.path.join(output_dir, img_path)
                # Case 5: 递归查找
                else:
                    img_name = Path(img_path).name
                    found_files = list(Path(output_dir).rglob(img_name))
                    if found_files:
                        real_file_path = str(found_files[0])
                
                if real_file_path and os.path.exists(real_file_path):
                    try:
                        # 上传文件
                        with open(real_file_path, 'rb') as f:
                            files = {'file': (os.path.basename(real_file_path), f)}
                            logger.info(f"正在上传图片: {real_file_path} 到 {self.upload_api_url}")
                            
                            try:
                                resp = await client.post(self.upload_api_url, files=files)
                                if resp.status_code == 201:
                                    # 从 Location 头获取资源 URL
                                    location = resp.headers.get('Location')
                                    if location:
                                        try:
                                            clean_loc = location.rstrip('/')
                                            resource_id = clean_loc.split('/')[-1]
                                            remote_url = f"/api/files/{resource_id}"
                                            path_map[img_path] = remote_url
                                            logger.info(f"图片映射: {img_path} -> {remote_url}")
                                        except Exception as e:
                                            logger.warning(f"解析 Location 头失败: {location}, error: {e}")
                                            if "/api/files/" in location:
                                                path_part = location[location.find("/api/files/"):]
                                                path_map[img_path] = path_part
                                            else:
                                                path_map[img_path] = location
                                    else:
                                        logger.warning(f"上传成功但缺少 Location 头: {real_file_path}")
                                else:
                                    logger.error(f"上传失败 {real_file_path}: status={resp.status_code}")
                            except Exception as req_err:
                                logger.error(f"请求发送失败: {req_err}")
                    except Exception as e:
                        logger.error(f"图片处理异常 {real_file_path}: {e}")
                else:
                    logger.warning(f"找不到图片文件: {img_path}")
        
        # 替换 Markdown 内容
        new_content = markdown_content
        for local_path, remote_url in path_map.items():
            new_content = new_content.replace(local_path, remote_url)
        
        return new_content
    
    def cleanup(self, output_dir: str):
        """清理 MinerU 输出的临时目录"""
        if os.path.exists(output_dir):
            try:
                shutil.rmtree(output_dir)
                logger.info(f"已清理临时目录: {output_dir}")
            except Exception as e:
                logger.warning(f"清理临时目录失败: {output_dir}, error: {e}")
        else:
            logger.debug(f"临时目录不存在，无需清理: {output_dir}")
