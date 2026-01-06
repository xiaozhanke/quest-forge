from pydantic import BaseModel, Field, BeforeValidator, ConfigDict
from typing import List, Optional, Annotated
from decimal import Decimal

# 允许将 int/float 转为 string 的验证器
def coerce_to_str(v):
    if v is None:
        return None
    return str(v)

StringifiedInt = Annotated[Optional[str], BeforeValidator(coerce_to_str)]

class ContentItem(BaseModel):
    """
    内容项，可以是章节(SECTION)或试题(QUESTION)
    """
    type: str = Field(..., description="类型: SECTION 或 QUESTION")
    
    # --- SECTION 字段 ---
    name: Optional[str] = Field(None, description="[SECTION] 章节名称，如 '一、高寒草甸'")
    material: Optional[str] = Field(None, description="[SECTION] 背景材料内容 (Markdown)")
    
    # --- QUESTION 字段 ---
    questionNo: StringifiedInt = Field(None, description="[QUESTION] 题号")
    questionType: Optional[str] = Field(None, description="[QUESTION] 题型")
    stem: Optional[str] = Field(None, description="[QUESTION] 题干")
    options: Optional[str] = Field(None, description="[QUESTION] 选项 JSON")
    answer: Optional[str] = Field(None, description="[QUESTION] 答案")
    analysis: Optional[str] = Field(None, description="[QUESTION] 解析")
    score: Optional[Decimal] = Field(None, description="[QUESTION] 分值")
    difficultyValue: Optional[Decimal] = Field(None, description="[QUESTION] 难度系数")

class PaperMetadata(BaseModel):
    """
    试卷元数据
    """
    title: str = Field(..., description="试卷标题")
    year: StringifiedInt = Field(None, description="年份")
    region: Optional[str] = Field(None, description="地区")
    subject: Optional[str] = Field(None, description="学科")
    grade: Optional[str] = Field(None, description="年级")
    fullScore: Optional[Decimal] = Field(None, description="满分")
    duration: Optional[int] = Field(None, description="考试时长")
    semester: Optional[str] = Field(None, description="学期 (FIRST/SECOND)")

class PaperAnalysisResult(BaseModel):
    """
    完整的试卷分析结果
    """
    metadata: PaperMetadata
    # 使用 alias 匹配 Java 端的 contentStream
    content_stream: List[ContentItem] = Field(default_factory=list, description="按顺序排列的内容流", serialization_alias="contentStream")
    
    model_config = ConfigDict(populate_by_name=True)