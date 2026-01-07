import os
import shutil
import pypandoc
import re
import httpx
import logging
from pathlib import Path
from typing import Tuple, Dict

# 配置日志
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

class PandocService:
    def __init__(self, upload_api_url: str):
        self.upload_api_url = upload_api_url

    async def convert_docx_to_markdown(self, file_path: str, media_dir: str) -> str:
        """
        将 docx 转换为 markdown，并提取图片到指定目录
        
        :param file_path: docx 文件路径
        :param media_dir: 图片提取的临时目录
        :return: 转换后的 markdown 内容
        """
        # 确保 media 目录存在
        if not os.path.exists(media_dir):
            os.makedirs(media_dir)

        # 构建 output_format 字符串
        # 1. 基础格式: markdown
        # 2. +tex_math_dollars: 确保公式用 $ 包裹
        # 3. +pipe_tables: 尝试生成漂亮的管道表
        # 4. -simple_tables: 禁用易误判的简单表
        # 5. -grid_tables: 禁用栅格表，防止大段文字撑爆排版
        output_format = "markdown+tex_math_dollars+pipe_tables-simple_tables-grid_tables"

        # 额外参数
        extra_args = [
            # 提取图片到 media 目录
            f'--extract-media={media_dir}',
            # 禁止自动换行，方便后续正则处理
            '--wrap=none',
            '--standalone'
        ]

        # 调用 pandoc 进行转换
        # -f docx: 输入格式
        # -t markdown-grid_tables+pipe_tables: 输出格式 (关键：禁用 grid，启用 pipe)
        # --wrap=none: 禁止自动换行，方便后续行处理
        try:
            output = pypandoc.convert_file(
                file_path,
                to=output_format,
                format='docx',
                extra_args=extra_args
            )
            
            # 后处理：清除 Pandoc 生成的图片尺寸属性
            # 例如: ![](image.png){width="5.5in" height="2.1in"} -> ![](image.png)
            output = re.sub(r'(!\[.*?\]\(.*?\))\s*\{.*?\}', r'\1', output)
            
            # 后处理：将伪公式转换为 LaTeX 格式
            # 例如: ×10^3^J/hm^2^·a -> $\times 10^{3}\text{J/hm}^{2}\cdot\text{a}$
            output = self._convert_pseudo_formulas_to_latex(output)
            
            # 后处理：清除图片 alt 文本（如 "AI 生成的内容可能不正确。"）
            # 例如: ![图示 AI 生成的内容可能不正确。](path) -> ![](path)
            output = re.sub(r'!\[[^\]]*\]\(', r'![](', output)
            
            return output
        except Exception as e:
            logger.error(f"Pandoc 转换失败: {e}")
            raise RuntimeError(f"Pandoc 转换失败: {e}")
    
    def _convert_pseudo_formulas_to_latex(self, content: str) -> str:
        """
        将 Pandoc 生成的伪公式转换为 LaTeX 格式
        
        Pandoc 会将 Word 中的上标/下标转换为 Markdown 的 ^上标^ 和 ~下标~ 语法，
        这导致类似 "×10^3^J/hm^2^·a" 的科学表达式无法正确渲染。
        
        本方法识别这些伪公式并转换为标准 LaTeX 格式。
        
        :param content: 原始 Markdown 内容
        :return: 处理后的 Markdown 内容
        """
        # 匹配包含科学计数法或单位上下标的伪公式
        # 模式: 包含 ^...^ (上标) 或 ~...~ (下标) 且带有数字或单位的表达式
        # 示例: ×10^3^J/hm^2^·a, CO~2~, m^2^, 10^-3^
        
        def convert_match(match: re.Match) -> str:
            """
            将单个伪公式匹配转换为 LaTeX
            """
            text = match.group(0)
            
            # 替换特殊符号为 LaTeX 命令
            result = text
            # × -> \times
            result = result.replace('×', r'\times ')
            # · -> \cdot
            result = result.replace('·', r'\cdot ')
            # ± -> \pm
            result = result.replace('±', r'\pm ')
            
            # 转换 Pandoc 上标 ^...^ 为 LaTeX ^{...}
            result = re.sub(r'\^([^^\s]+?)\^', r'^{\1}', result)
            
            # 转换 Pandoc 下标 ~...~ 为 LaTeX _{...}
            result = re.sub(r'~([^~\s]+?)~', r'_{\1}', result)
            
            # 用 $ 包裹成行内公式
            return f'${result}$'
        
        # 核心正则：匹配包含 Pandoc 上下标语法的伪公式片段
        # 
        # 关键：只匹配英文字母/数字/符号组成的科学表达式，不匹配中文
        # 
        # 匹配示例:
        # - ×10^3^J/hm^2^·a (完整的单位表达式)
        # - 10^3^ (简单的幂次)
        # - CO~2~ (下标，化学式)
        # - m^2^ (平方米)
        # - hm^2^ (公顷)
        # 
        # 不匹配:
        # - 提高CO~2~吸收 (整句话，只匹配 CO~2~ 部分)
        
        # 模式解释:
        # (?<!\$)           - 负向后瞻：确保前面不是 $ (避免处理已有的 LaTeX)
        # [×·±]?            - 可选的数学运算符开头
        # [A-Za-z0-9./-]*   - 前缀：只允许英文字母、数字、点、斜杠、短横线（不含中文）
        # (?:\^[^^]+?\^|~[^~]+?~)  - 必须包含上标或下标
        # [A-Za-z0-9./*·×±-]*     - 后缀：只允许英文字母、数字等（不含中文）
        # (?!\$)            - 负向前瞻：确保后面不是 $ (避免处理已有的 LaTeX)
        
        pattern = r'(?<!\$)[×·±]?[A-Za-z0-9./-]*(?:\^[^^]+?\^|~[^~]+?~)[A-Za-z0-9./*·×±^~-]*(?:\^[^^]+?\^|~[^~]+?~)?[A-Za-z0-9./*·×±-]*(?!\$)'
        
        result = re.sub(pattern, convert_match, content)
        
        return result
    
    async def process_images_in_markdown(self, markdown_content: str, media_dir: str) -> str:
        """
        处理 Markdown 中的图片：
        1. 扫描 ![alt](path) 引用
        2. 上传图片到 Java 后端
        3. 替换路径为远程 URL
        """
        # 匹配 markdown 图片语法: ![alt](path)
        # Pandoc 生成的通常是 ![](media/image1.png)
        
        # 正则匹配图片链接
        pattern = r'!\[(.*?)\]\((.*?)\)'
        
        matches = re.findall(pattern, markdown_content)
        if not matches:
            return markdown_content

        # 建立本地路径到远程 URL 的映射
        path_map = {}

        async with httpx.AsyncClient() as client:
            for alt, img_path in matches:
                # img_path 可能是相对路径或绝对路径
                
                # 尝试拼接路径
                real_file_path = None
                
                # Case 1: img_path 已经是绝对路径
                if os.path.exists(img_path):
                    real_file_path = img_path
                # Case 2: 相对路径，相对于 media_dir 的父级？或者当前工作目录？
                elif os.path.exists(os.path.join(media_dir, img_path)):
                     real_file_path = os.path.join(media_dir, img_path)
                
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
                                            
                                            # 上传成功后立即删除临时文件
                                            try:
                                                os.remove(real_file_path)
                                                logger.debug(f"已删除临时图片: {real_file_path}")
                                            except Exception as del_err:
                                                logger.warning(f"删除临时图片失败: {del_err}")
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

    def cleanup(self, media_dir: str):
        """清理临时目录及其所有内容"""
        if os.path.exists(media_dir):
            try:
                shutil.rmtree(media_dir)
                logger.info(f"已清理临时目录: {media_dir}")
            except Exception as e:
                logger.warning(f"清理临时目录失败: {media_dir}, error: {e}")
        else:
            logger.debug(f"临时目录不存在，无需清理: {media_dir}")