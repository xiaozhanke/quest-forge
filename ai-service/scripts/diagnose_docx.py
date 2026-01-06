#!/usr/bin/env python3
"""
Word 文档结构诊断工具
用于分析 docx 文件中可能导致 Pandoc 转换丢失内容的元素
"""

import sys
from pathlib import Path
from zipfile import ZipFile
from xml.etree import ElementTree as ET

# Word 文档 XML 命名空间
NAMESPACES = {
    'w': 'http://schemas.openxmlformats.org/wordprocessingml/2006/main',
    'wp': 'http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing',
    'a': 'http://schemas.openxmlformats.org/drawingml/2006/main',
    'v': 'urn:schemas-microsoft-com:vml',
    'wps': 'http://schemas.microsoft.com/office/word/2010/wordprocessingShape',
    'mc': 'http://schemas.openxmlformats.org/markup-compatibility/2006',
}

def analyze_docx(docx_path: str, search_text: str = None):
    """
    分析 docx 文件结构，查找可能导致 Pandoc 丢失内容的元素
    """
    print(f"\n{'='*60}")
    print(f"分析文档: {docx_path}")
    print(f"{'='*60}\n")
    
    with ZipFile(docx_path, 'r') as z:
        # 读取主文档内容
        with z.open('word/document.xml') as f:
            tree = ET.parse(f)
            root = tree.getroot()
    
    # 统计各类元素
    stats = {
        '段落': 0,
        '表格': 0,
        '文本框': 0,
        '图片': 0,
        'VML 形状': 0,
        'DrawingML 对象': 0,
        '书签': 0,
        '嵌入对象': 0,
    }
    
    # 潜在问题元素列表
    issues = []
    
    # 遍历文档查找各类元素
    for elem in root.iter():
        tag = elem.tag.split('}')[-1] if '}' in elem.tag else elem.tag
        
        if tag == 'p':  # 段落
            stats['段落'] += 1
        elif tag == 'tbl':  # 表格
            stats['表格'] += 1
        elif tag == 'txbxContent':  # 文本框内容
            stats['文本框'] += 1
            # 提取文本框中的文本
            texts = []
            for t in elem.iter():
                t_tag = t.tag.split('}')[-1] if '}' in t.tag else t.tag
                if t_tag == 't' and t.text:
                    texts.append(t.text)
            text_content = ''.join(texts)[:100]
            issues.append(f"⚠️ 文本框内容: {text_content}...")
        elif tag == 'drawing':  # DrawingML 对象
            stats['DrawingML 对象'] += 1
        elif tag == 'pict':  # VML 对象
            stats['VML 形状'] += 1
            # VML 中可能包含文本
            for t in elem.iter():
                t_tag = t.tag.split('}')[-1] if '}' in t.tag else t.tag
                if t_tag == 'textbox':
                    texts = []
                    for inner in t.iter():
                        inner_tag = inner.tag.split('}')[-1] if '}' in inner.tag else inner.tag
                        if inner_tag == 't' and inner.text:
                            texts.append(inner.text)
                    if texts:
                        text_content = ''.join(texts)[:100]
                        issues.append(f"⚠️ VML 文本框: {text_content}...")
        elif tag == 'object' or tag == 'oleObject':  # 嵌入对象
            stats['嵌入对象'] += 1
            issues.append("⚠️ 发现嵌入的 OLE 对象")
        elif tag == 'bookmarkStart':  # 书签
            stats['书签'] += 1
    
    # 输出统计
    print("📊 文档元素统计:")
    print("-" * 40)
    for name, count in stats.items():
        if count > 0:
            print(f"  {name}: {count}")
    
    # 输出潜在问题
    if issues:
        print(f"\n⚠️ 发现 {len(issues)} 个潜在问题元素:")
        print("-" * 40)
        for issue in issues:
            print(f"  {issue}")
    
    # 如果提供了搜索文本，尝试查找
    if search_text:
        print(f"\n🔍 搜索文本: '{search_text}'")
        print("-" * 40)
        found = False
        
        # 搜索所有文本节点
        for elem in root.iter():
            tag = elem.tag.split('}')[-1] if '}' in elem.tag else elem.tag
            if tag == 't' and elem.text and search_text in elem.text:
                # 找到父元素路径
                parent = elem
                path = []
                for p in root.iter():
                    for child in p:
                        if child == parent or (hasattr(child, 'iter') and elem in child.iter()):
                            p_tag = p.tag.split('}')[-1] if '}' in p.tag else p.tag
                            path.append(p_tag)
                            parent = p
                            break
                
                print(f"  ✅ 找到文本!")
                print(f"     上下文: ...{elem.text[:80]}...")
                
                # 检查是否在文本框或形状中
                for p in root.iter():
                    for child in p:
                        if hasattr(child, 'iter'):
                            for desc in child.iter():
                                if desc == elem:
                                    p_tag = p.tag.split('}')[-1] if '}' in p.tag else p.tag
                                    if p_tag in ['txbxContent', 'textbox', 'pict', 'shape']:
                                        print(f"     ⚠️ 该文本位于: {p_tag} (可能导致 Pandoc 丢失)")
                found = True
                break
        
        if not found:
            print("  ❌ 未在常规位置找到该文本")
            print("     该文本可能位于:")
            print("     - 文本框 (Text Box)")
            print("     - 浮动图形形状")
            print("     - 嵌入的 OLE 对象")
            print("     - 或文档已损坏")

    print(f"\n{'='*60}\n")

if __name__ == "__main__":
    if len(sys.argv) < 2:
        print("用法: python diagnose_docx.py <docx文件路径> [搜索文本]")
        print("示例: python diagnose_docx.py test.docx '高寒草甸'")
        sys.exit(1)
    
    docx_path = sys.argv[1]
    search_text = sys.argv[2] if len(sys.argv) > 2 else None
    
    if not Path(docx_path).exists():
        print(f"错误: 文件不存在 - {docx_path}")
        sys.exit(1)
    
    analyze_docx(docx_path, search_text)
