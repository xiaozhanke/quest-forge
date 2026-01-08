import os
import shutil
import pypandoc
import re
import httpx
import logging
from pathlib import Path
from typing import Tuple, Dict, List
from docx import Document
from docx.shared import Pt
from docx.oxml.ns import qn
from lxml import etree
import tempfile

# 配置日志
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

class PandocService:
    def __init__(self, upload_api_url: str):
        self.upload_api_url = upload_api_url
    
    def _preprocess_docx_underlines(self, file_path: str) -> str:
        """
        预处理 Word 文档：将带下划线样式的空格替换为真实的下划线字符
        
        出题老师常用 Ctrl+U 给空格加下划线作为填空位，但 Pandoc 会忽略这种格式。
        本方法扫描所有 run（包括表格中的），将连续的"下划线样式空格"替换为 ______ 。
        
        :param file_path: 原始 docx 文件路径
        :return: 处理后的临时文件路径
        """
        def process_runs(runs) -> bool:
            """处理一组 runs，返回是否有修改"""
            modified = False
            for run in runs:
                # 检查是否有下划线样式
                if run.underline and run.text:
                    # 检查是否为空格或连续空格
                    if run.text.strip() == '':
                        # 计算空格数量，每个空格替换为一个下划线
                        space_count = len(run.text)
                        # 用下划线替换（至少 6 个，最多与空格数一致）
                        underline_count = max(6, space_count)
                        run.text = '_' * underline_count
                        run.underline = False  # 移除下划线样式，避免重复
                        modified = True
                        logger.debug(f"替换了 {space_count} 个下划线空格为 {'_' * underline_count}")
            return modified
        
        try:
            doc = Document(file_path)
            modified = False
            
            # 1. 处理普通段落
            for para in doc.paragraphs:
                if process_runs(para.runs):
                    modified = True
            
            # 2. 处理表格中的段落
            for table in doc.tables:
                for row in table.rows:
                    for cell in row.cells:
                        for para in cell.paragraphs:
                            if process_runs(para.runs):
                                modified = True
            
            if modified:
                # 保存到临时文件（使用 ai-service/.tmp 目录）
                ai_service_root = Path(__file__).resolve().parent.parent.parent
                temp_dir = ai_service_root / ".tmp"
                temp_dir.mkdir(parents=True, exist_ok=True)
                temp_path = str(temp_dir / f"preprocessed_{Path(file_path).name}")
                doc.save(temp_path)
                logger.info(f"预处理完成，临时文件: {temp_path}")
                return temp_path
            else:
                logger.debug("文档中未发现需要替换的下划线空格")
                return file_path
                
        except Exception as e:
            logger.warning(f"预处理 docx 失败: {e}，使用原文件继续")
            return file_path
    
    def _extract_floating_images(self, file_path: str, media_dir: str) -> List[dict]:
        """
        提取文档中的浮动图片信息，并将图片文件复制到 media 目录
        
        Pandoc 无法处理浮动图片 (wp:anchor)，本方法提取这些图片信息，
        供后处理阶段手动添加到 Markdown 中。
        
        :param file_path: docx 文件路径
        :param media_dir: 图片提取目录
        :return: 浮动图片信息列表
        """
        from zipfile import ZipFile
        import shutil
        
        try:
            floating_images = []
            
            # 读取 document.xml
            with ZipFile(file_path, 'r') as zf:
                doc_xml = zf.read('word/document.xml')
                rels_xml = zf.read('word/_rels/document.xml.rels')
            
            tree = etree.fromstring(doc_xml)
            rels_tree = etree.fromstring(rels_xml)
            
            # 构建 rId -> 文件路径映射
            rid_to_file = {}
            for rel in rels_tree.findall('.//{http://schemas.openxmlformats.org/package/2006/relationships}Relationship'):
                rid = rel.get('Id')
                target = rel.get('Target')
                if 'media/' in target or 'image' in target.lower():
                    rid_to_file[rid] = target
            
            nsmap = {
                'w': 'http://schemas.openxmlformats.org/wordprocessingml/2006/main',
                'wp': 'http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing',
                'a': 'http://schemas.openxmlformats.org/drawingml/2006/main',
            }
            
            # 查找所有段落
            paragraphs = tree.findall('.//w:p', namespaces=nsmap)
            
            # 辅助函数：获取前后段落上下文
            def get_context(para_idx):
                prev_text = ""
                for j in range(para_idx - 1, max(0, para_idx - 5) - 1, -1):
                    p = paragraphs[j]
                    t = ''.join(elem.text or '' for elem in p.findall('.//w:t', namespaces=nsmap))
                    if t.strip():
                        prev_text = t.strip()
                        break
                
                next_text = ""
                for j in range(para_idx + 1, min(len(paragraphs), para_idx + 5)):
                    p = paragraphs[j]
                    t = ''.join(elem.text or '' for elem in p.findall('.//w:t', namespaces=nsmap))
                    if t.strip():
                        next_text = t.strip()
                        break
                
                return prev_text, next_text
            
            # 辅助函数：处理图片引用
            def process_image(para, para_idx, blip, source_type):
                embed = blip.get('{http://schemas.openxmlformats.org/officeDocument/2006/relationships}embed')
                if not embed or embed not in rid_to_file:
                    return None
                
                image_path = rid_to_file[embed]
                image_name = image_path.split('/')[-1]
                
                # 获取段落文本作为上下文
                para_text = ''.join(t.text or '' for t in para.findall('.//w:t', namespaces=nsmap))
                
                prev_text, next_text = get_context(para_idx)
                
                return {
                    'image_name': image_name,
                    'image_path': image_path,
                    'para_text': para_text.strip()[:100] if para_text else '',
                    'prev_context': prev_text[:80] if prev_text else '',
                    'next_context': next_text[:80] if next_text else '',
                    'para_index': para_idx,
                    'source_type': source_type
                }
            
            
            for para_idx, para in enumerate(paragraphs):
                # 1. 查找段落中的 anchor 元素（浮动图片，可能是组合）
                for anchor in para.findall('.//wp:anchor', namespaces=nsmap):
                    doc_pr = anchor.find('.//wp:docPr', namespaces=nsmap)
                    name = doc_pr.get('name', '') if doc_pr is not None else ''
                    
                    # 跳过文本框
                    if '文本框' in name:
                        continue
                    
                    # 获取组合中的文字标签（如果是组合的话）
                    group_text_labels = []
                    if '组合' in name:
                        # 提取组合中所有 w:t 元素（Word 文本运行）
                        for t in anchor.findall('.//w:t', namespaces=nsmap):
                            if t.text and t.text.strip():
                                group_text_labels.append(t.text.strip())
                        logger.info(f"组合 {name} 包含文字标签: {group_text_labels}")
                    
                    # 获取所有 blip（组合图片可能包含多个）
                    blips = anchor.findall('.//a:blip', namespaces=nsmap)
                    for blip_idx, blip in enumerate(blips):
                        img_info = process_image(para, para_idx, blip, 'anchor')
                        if img_info:
                            # 为组合中的图片添加文字标签
                            if group_text_labels:
                                img_info['group_labels'] = group_text_labels
                                img_info['is_grouped'] = True
                                img_info['blip_index'] = blip_idx
                            floating_images.append(img_info)
                            logger.info(f"发现浮动图片: {img_info['image_name']} (段落 {para_idx}, {name})")
                
                # 2. 查找段落中的 inline 元素（嵌入式图片，但 Pandoc 可能忽略）
                for inline in para.findall('.//wp:inline', namespaces=nsmap):
                    blip = inline.find('.//a:blip', namespaces=nsmap)
                    if blip is not None:
                        img_info = process_image(para, para_idx, blip, 'inline')
                        if img_info:
                            floating_images.append(img_info)
                            logger.info(f"发现嵌入式图片: {img_info['image_name']} (段落 {para_idx})")
            
            # 从 docx 中提取图片到 media 目录
            if floating_images:
                with ZipFile(file_path, 'r') as zf:
                    for img in floating_images:
                        src_path = f"word/{img['image_path']}"
                        if not src_path.startswith('word/media/'):
                            src_path = f"word/media/{img['image_name']}"
                        
                        try:
                            img_data = zf.read(src_path)
                            dest_path = os.path.join(media_dir, img['image_name'])
                            
                            # 只有当文件不存在时才写入（Pandoc 可能已经提取了一些）
                            if not os.path.exists(dest_path):
                                with open(dest_path, 'wb') as f:
                                    f.write(img_data)
                                logger.info(f"提取图片: {img['image_name']} -> {dest_path}")
                        except KeyError:
                            logger.warning(f"无法从 docx 提取图片: {src_path}")
            
            return floating_images
            
        except Exception as e:
            logger.warning(f"提取浮动图片失败: {e}")
            import traceback
            traceback.print_exc()
            return []
    
    def _extract_floating_object_text(self, file_path: str) -> List[dict]:
        """
        提取被浮动对象遮蔽的段落文本
        
        当 Word 文档中的文字与浮动对象（如图片）锚定在同一段落时，
        Pandoc 可能会跳过该段落的文本内容。本方法提取这些被遮蔽的文本。
        
        :param file_path: docx 文件路径
        :return: 包含遮蔽文本信息的列表，每项包含:
                 - text: 被遮蔽的文本
                 - prev_text: 前一段落的文本（用于定位）
                 - next_text: 后一段落的文本（用于定位）
        """
        try:
            doc = Document(file_path)
            floating_texts = []
            
            # 定义需要检测的浮动对象标签
            drawing_tag = qn('w:drawing')
            pict_tag = qn('w:pict')
            
            paragraphs = doc.paragraphs
            
            for i, para in enumerate(paragraphs):
                para_element = para._element
                
                # 检查段落中是否包含浮动对象
                has_floating = False
                for child in para_element.iter():
                    if child.tag == drawing_tag or child.tag == pict_tag:
                        has_floating = True
                        break
                
                if has_floating:
                    # 提取段落的纯文本（排除浮动对象内的文本）
                    para_text = self._extract_paragraph_pure_text(para_element)
                    
                    if para_text and para_text.strip():
                        # 获取前文上下文（跳过空段落）
                        prev_text = ""
                        for j in range(i - 1, -1, -1):
                            t = paragraphs[j].text.strip()
                            if t:
                                prev_text = t
                                break
                        
                        # 获取后文上下文（跳过空段落）
                        next_text = ""
                        for j in range(i + 1, len(paragraphs)):
                            t = paragraphs[j].text.strip()
                            if t:
                                next_text = t
                                break
                        
                        # 取前 50 字符作为上下文匹配
                        prev_context = prev_text[:50] if prev_text else ""
                        next_context = next_text[:50] if next_text else ""
                        
                        floating_texts.append({
                            'text': para_text.strip(),
                            'prev_context': prev_context,
                            'next_context': next_context,
                            'para_index': i
                        })
                        logger.info(f"发现被遮蔽的文本(段落{i}): {para_text[:50]}...")
                        logger.debug(f"  前文上下文: {prev_context[:30]}...")
                        logger.debug(f"  后文上下文: {next_context[:30]}...")
            
            return floating_texts
            
        except Exception as e:
            logger.warning(f"提取浮动对象文本失败: {e}")
            return []
    
    def _extract_paragraph_pure_text(self, para_element) -> str:
        """
        从段落 XML 元素中提取纯文本（排除浮动对象和文本框内的文本）
        
        :param para_element: 段落的 lxml 元素
        :return: 纯文本内容
        """
        ns = {'w': 'http://schemas.openxmlformats.org/wordprocessingml/2006/main'}
        
        def is_in_floating_container(element) -> bool:
            """检查元素是否在浮动对象容器（drawing/pict/txbxContent）内部"""
            parent = element.getparent()
            while parent is not None:
                tag_name = parent.tag.split('}')[-1] if '}' in parent.tag else parent.tag
                if tag_name in ('drawing', 'pict', 'txbxContent', 'txbx'):
                    return True
                parent = parent.getparent()
            return False
        
        # 收集不在浮动容器内的文本
        text_parts = []
        
        for run in para_element.findall('.//w:r', namespaces=ns):
            # 检查 run 是否在浮动对象容器内
            if is_in_floating_container(run):
                continue
            
            # 检查 run 本身是否包含浮动对象
            has_floating = (
                run.find('.//w:drawing', namespaces=ns) is not None or
                run.find('.//w:pict', namespaces=ns) is not None
            )
            
            if not has_floating:
                # 提取 run 中的文本
                for text_elem in run.findall('.//w:t', namespaces=ns):
                    if text_elem.text:
                        text_parts.append(text_elem.text)
        
        return ''.join(text_parts)
    
    def _restore_floating_text_to_markdown(self, markdown: str, floating_texts: List[dict]) -> str:
        """
        将被遮蔽的文本还原到 Markdown 的正确位置
        
        通过上下文匹配找到正确位置并插入遗漏的文本。
        
        :param markdown: Pandoc 输出的 Markdown
        :param floating_texts: 被遮蔽的文本列表
        :return: 修复后的 Markdown
        """
        if not floating_texts:
            return markdown
        
        lines = markdown.split('\n')
        
        for item in floating_texts:
            text = item['text']
            prev_context = item['prev_context']
            next_context = item['next_context']
            
            # 直接使用原始文本（暂不处理公式转换）
            clean_text = text
            
            # 检查该文本是否已存在于 Markdown 中
            text_key = text[:40] if len(text) > 40 else text
            if any(text_key in l for l in lines):
                logger.debug(f"文本已存在，跳过: {text[:30]}...")
                continue
            
            # 尝试通过上下文定位
            inserted = False
            
            # 策略 1: 通过前文上下文匹配（使用更短的关键词）
            if prev_context and len(prev_context) >= 10:
                # 使用前一段落的多个关键片段尝试匹配
                search_keys = [prev_context[:15], prev_context[-15:]] if len(prev_context) > 15 else [prev_context]
                
                for key in search_keys:
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            # 找到匹配，在后面寻找插入位置
                            insert_pos = i + 1
                            
                            # 跳过空行和图片行，但不要跳过表格标题
                            while insert_pos < len(lines) and lines[insert_pos].strip() == '':
                                insert_pos += 1
                            
                            # 检查是否在表格之前（表格标题通常是 **xxx** 格式）
                            if insert_pos < len(lines) and lines[insert_pos].strip().startswith('**'):
                                # 在表格标题之前插入
                                lines.insert(insert_pos, '')
                                lines.insert(insert_pos, clean_text)
                                logger.info(f"还原文本到表格标题前(行 {insert_pos}): {clean_text[:50]}...")
                                inserted = True
                                break
                            elif insert_pos < len(lines) and lines[insert_pos].strip().startswith('<table'):
                                # 在 HTML 表格之前插入
                                lines.insert(insert_pos, '')
                                lines.insert(insert_pos, clean_text)
                                logger.info(f"还原文本到 HTML 表格前(行 {insert_pos}): {clean_text[:50]}...")
                                inserted = True
                                break
            
            # 策略 2: 通过后文上下文匹配
            if not inserted and next_context and len(next_context) >= 10:
                search_keys = [next_context[:15], next_context[-15:]] if len(next_context) > 15 else [next_context]
                
                for key in search_keys:
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            # 在该行之前插入
                            lines.insert(i, '')
                            lines.insert(i, clean_text)
                            logger.info(f"还原文本到后文上下文前(行 {i}): {clean_text[:50]}...")
                            inserted = True
                            break
            
            if not inserted:
                logger.warning(f"未能定位遗漏文本的位置: {text[:50]}... (prev: {prev_context[:20] if prev_context else 'N/A'}, next: {next_context[:20] if next_context else 'N/A'})")
        
        return '\n'.join(lines)
    
    def _restore_floating_images_to_markdown(self, markdown: str, floating_images: List[dict], media_dir: str) -> str:
        """
        将浮动图片补充到 Markdown 中
        
        通过上下文匹配找到正确位置并插入图片引用。
        
        :param markdown: Pandoc 输出的 Markdown
        :param floating_images: 浮动图片信息列表
        :param media_dir: 图片目录
        :return: 补充图片后的 Markdown
        """
        if not floating_images:
            return markdown
        
        lines = markdown.split('\n')
        
        # 检查 Markdown 中已有的图片（含路径）
        existing_images = set()
        existing_image_paths = []
        for line in lines:
            matches = re.findall(r'!\[.*?\]\((.*?)\)', line)
            for path in matches:
                name = path.split('/')[-1]
                existing_images.add(name)
                if os.path.exists(path):
                    existing_image_paths.append(path)
        
        # 计算现有图片的 MD5，用于内容去重
        import hashlib
        existing_hashes = set()
        for path in existing_image_paths:
            try:
                with open(path, 'rb') as f:
                    h = hashlib.md5(f.read()).hexdigest()
                    existing_hashes.add(h)
            except Exception:
                pass
        
        for item in floating_images:
            image_name = item['image_name']
            prev_context = item['prev_context']
            next_context = item['next_context']
            para_text = item.get('para_text', '')
            
            # 检查图片名称是否已存在
            if image_name in existing_images:
                logger.debug(f"图片已存在（名称匹配），跳过: {image_name}")
                continue
            
            # 检查图片文件是否存在
            image_path = os.path.join(media_dir, image_name)
            if not os.path.exists(image_path):
                logger.warning(f"图片文件不存在: {image_path}")
                continue
            
            # 检查图片内容是否已存在（通过 MD5 比较）
            try:
                with open(image_path, 'rb') as f:
                    h = hashlib.md5(f.read()).hexdigest()
                if h in existing_hashes:
                    logger.info(f"图片内容已存在（MD5 匹配），跳过: {image_name}")
                    continue
                # 将该图片加入已有集合
                existing_hashes.add(h)
            except Exception:
                pass
            
            # 构建图片引用（使用 media 目录下的路径）
            # 如果是组合图片，添加文字标签
            is_grouped = item.get('is_grouped', False)
            group_labels = item.get('group_labels', [])
            blip_index = item.get('blip_index', 0)
            
            if is_grouped and group_labels:
                # 为组合中的每张图片添加对应的文字标签
                # 通常第一张对应第一个标签，第二张对应后续标签
                label_text = ' '.join(group_labels)
                img_ref = f"![]({image_path})\n\n{label_text}"
            else:
                img_ref = f"![]({image_path})"
            
            inserted = False
            
            # 生成多个搜索关键词
            def generate_search_keys(text, min_len=10):
                if not text or len(text) < min_len:
                    return []
                keys = []
                # 开头
                keys.append(text[:20])
                # 结尾
                if len(text) > 20:
                    keys.append(text[-20:])
                # 中间
                if len(text) > 40:
                    keys.append(text[len(text)//2-10:len(text)//2+10])
                return [k for k in keys if len(k) >= min_len]
            
            # 策略 1: 通过前文上下文匹配
            if prev_context:
                search_keys = generate_search_keys(prev_context)
                for key in search_keys:
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            # 在该行后插入图片
                            insert_pos = i + 1
                            
                            # 跳过空行和已有图片行
                            while insert_pos < len(lines) and (
                                lines[insert_pos].strip() == '' or 
                                lines[insert_pos].strip().startswith('![')
                            ):
                                insert_pos += 1
                            
                            lines.insert(insert_pos, '')
                            lines.insert(insert_pos + 1, img_ref)
                            logger.info(f"插入浮动图片到行 {insert_pos} (前文匹配): {image_name}")
                            inserted = True
                            break
            
            # 策略 2: 通过后文上下文匹配
            if not inserted and next_context:
                search_keys = generate_search_keys(next_context)
                for key in search_keys:
                    if inserted:
                        break
                    for i, line in enumerate(lines):
                        if key in line:
                            # 在该行前插入图片
                            lines.insert(i, img_ref)
                            lines.insert(i + 1, '')
                            logger.info(f"插入浮动图片到行 {i} 之前 (后文匹配): {image_name}")
                            inserted = True
                            break
            
            # 策略 3: 通过段落文本中的关键词匹配
            if not inserted and para_text:
                # 提取段落中的关键词（如"图X"）
                fig_match = re.search(r'图(\d+)', para_text)
                if fig_match:
                    fig_num = fig_match.group(0)  # 如 "图11"
                    for i, line in enumerate(lines):
                        if fig_num in line and not line.strip().startswith('!['):
                            # 在该行后插入
                            insert_pos = i + 1
                            while insert_pos < len(lines) and lines[insert_pos].strip() == '':
                                insert_pos += 1
                            lines.insert(insert_pos, '')
                            lines.insert(insert_pos + 1, img_ref)
                            logger.info(f"插入浮动图片到行 {insert_pos} (关键词 {fig_num} 匹配): {image_name}")
                            inserted = True
                            break
            
            # 策略 4: 如果仍未插入，追加到文档末尾
            if not inserted:
                lines.append('')
                lines.append(f"<!-- 浮动图片 (位置待确定) -->")
                lines.append(img_ref)
                logger.warning(f"无法定位浮动图片位置，追加到末尾: {image_name}")
        
        return '\n'.join(lines)
    
    def _normalize_question_numbers(self, markdown: str) -> str:
        """
        规范化题号格式：
        - 6\\. → 6. 
        - 22． → 22.
        - 1 . → 1.
        """
        # 移除反斜杠转义
        markdown = re.sub(r'(\d+)\\\.', r'\1.', markdown)
        
        # 中文句号替换为英文点号
        markdown = re.sub(r'(\d+)．', r'\1.', markdown)
        
        # 移除数字与点号之间的空格
        markdown = re.sub(r'(\d+)\s+\.', r'\1.', markdown)
        
        return markdown
    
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
        
        # 预处理 1：提取浮动图片信息（供后处理使用）
        floating_images = self._extract_floating_images(file_path, media_dir)
        
        # 预处理 2：提取可能被浮动对象遮蔽的文本
        floating_texts = self._extract_floating_object_text(file_path)
        
        # 预处理 3：将下划线样式的空格替换为真实下划线
        processed_file_path = self._preprocess_docx_underlines(file_path)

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
                processed_file_path,  # 使用预处理后的文件
                to=output_format,
                format='docx',
                extra_args=extra_args
            )
            
            # 清理临时文件
            if processed_file_path != file_path and os.path.exists(processed_file_path):
                os.remove(processed_file_path)
            
            # 后处理 1：还原被浮动对象遮蔽的文本
            if floating_texts:
                output = self._restore_floating_text_to_markdown(output, floating_texts)
            
            # 后处理 2：补充浮动图片到 Markdown
            if floating_images:
                output = self._restore_floating_images_to_markdown(output, floating_images, media_dir)
            
            # 后处理 3：清除 Pandoc 生成的图片尺寸属性
            # 例如: ![](image.png){width="5.5in" height="2.1in"} -> ![](image.png)
            output = re.sub(r'(!\[.*?\]\(.*?\))\s*\{.*?\}', r'\1', output)
            
            # 后处理 4：规范化题号格式
            output = self._normalize_question_numbers(output)
            
            # 后处理 5：将伪公式转换为 LaTeX 格式
            # 例如: ×10^3^J/hm^2^·a -> $\times 10^{3}\text{J/hm}^{2}\cdot\text{a}$
            output = self._convert_pseudo_formulas_to_latex(output)
            
            # 后处理 6：清除图片 alt 文本（如 "AI 生成的内容可能不正确。"）
            # 例如: ![图示 AI 生成的内容可能不正确。](path) -> ![](path)
            output = re.sub(r'!\[[^\]]*\]\(', r'![](', output)
            
            return output
        except Exception as e:
            logger.error(f"Pandoc 转换失败: {e}")
            raise RuntimeError(f"Pandoc 转换失败: {e}")
    
    def _convert_plain_text_formulas(self, text: str) -> str:
        """
        将纯文本中的公式表达式转换为 LaTeX 格式
        
        从 Word 直接提取的文本不包含 Pandoc 的上下标标记（^3^），而是普通数字。
        例如: ×103J/hm2·a (实际上应该是 ×10³J/hm²·a)
        
        本方法识别这些常见的科学表达式模式并转换为 LaTeX。
        
        :param text: 纯文本内容
        :return: 处理后的文本
        """
        # 匹配完整的单位表达式: ×103J/hm2·a
        # 模式: ×10数字 + 单位/单位数字 + ·单位
        def convert_full_expression(match):
            full = match.group(0)
            
            # 构建 LaTeX 表达式
            result = full
            
            # ×10数字 -> \times 10^{数字}
            result = re.sub(r'×10(\d+)', r'\\times 10^{\1}', result)
            
            # 单位后的数字 -> 单位^{数字} (J, hm, km, cm, mm, m, g, kg, L, mol, s, min, h, a)
            result = re.sub(r'(J|hm|km|cm|mm|g|kg|L|mol|min|m|s|h|a)(\d)', r'\1^{\2}', result)
            
            # · -> \cdot
            result = result.replace('·', r'\cdot ')
            
            return f'${result}$'
        
        # 匹配完整的单位表达式
        # 例如: ×103J/hm2·a, ×10-3mol/L
        pattern = r'×10[-]?\d+[A-Za-z0-9/·×]+'
        
        result = re.sub(pattern, convert_full_expression, text)
        
        return result
    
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