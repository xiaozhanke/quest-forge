"""上海 A4 规范 Word 导出请求的数据模型定义（纯格式排版契约，无业务/LLM 逻辑）。"""

from typing import Any, Literal, Optional
from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator


class ExportOption(BaseModel):
    """选择题或编号选填备选池选项。"""

    model_config = ConfigDict(extra="ignore")

    key: str
    content: str = ""


class ExportScoringPoint(BaseModel):
    """主观题或探究题单步采分点。"""

    model_config = ConfigDict(extra="ignore")

    point: str
    score: Optional[float] = None
    note: Optional[str] = None


class ExportQuestion(BaseModel):
    """导出题目载体（兼容独立题与情境题组子题）。"""

    model_config = ConfigDict(extra="ignore")

    questionNo: Optional[str] = None
    questionType: str = "ESSAY"
    localMaterial: Optional[str] = None
    stem: str = ""
    options: list[ExportOption] = Field(default_factory=list)
    score: Optional[float] = None
    answer: Optional[str] = None
    scoringRubric: list[ExportScoringPoint] = Field(default_factory=list)
    analysis: Optional[str] = None


class ExportItem(BaseModel):
    """试卷大题下的编排条目（独立题 STANDALONE 或情境题组 GROUP）。"""

    model_config = ConfigDict(extra="ignore")

    itemType: Literal["STANDALONE", "GROUP"] = "STANDALONE"
    displayNo: Optional[str] = None
    score: Optional[float] = None
    question: Optional[ExportQuestion] = None
    title: Optional[str] = None
    sharedMaterial: Optional[str] = None
    subQuestions: list[ExportQuestion] = Field(default_factory=list)

    @field_validator("itemType", mode="before")
    @classmethod
    def normalize_item_type(cls, value: Any) -> str:
        """兼容 STANDALONE_QUESTION / QUESTION_GROUP 等别名写法。"""
        if not isinstance(value, str):
            return value
        upper = value.strip().upper()
        if upper in ("STANDALONE", "STANDALONE_QUESTION"):
            return "STANDALONE"
        if upper in ("GROUP", "QUESTION_GROUP", "COMPOSITE"):
            return "GROUP"
        return upper

    @model_validator(mode="before")
    @classmethod
    def wrap_flattened_question(cls, data: Any) -> Any:
        """若调用方将独立题字段直接平铺在条目层且未显式传入 question，自动封装为 ExportQuestion。"""
        if not isinstance(data, dict):
            return data

        raw_type = str(data.get("itemType", "STANDALONE")).strip().upper()
        if raw_type in ("STANDALONE", "STANDALONE_QUESTION") and data.get("question") is None:
            question_keys = (
                "questionNo",
                "questionType",
                "localMaterial",
                "stem",
                "options",
                "score",
                "answer",
                "scoringRubric",
                "analysis",
            )
            if any(k in data for k in question_keys):
                copied = dict(data)
                copied["question"] = {k: copied[k] for k in question_keys if k in copied}
                return copied
        return data


class ExportSection(BaseModel):
    """试卷一级大题栏目（如“一、选择题”“二、综合题”）。"""

    model_config = ConfigDict(extra="ignore")

    name: str
    description: Optional[str] = None
    items: list[ExportItem] = Field(default_factory=list)


class PaperExportRequest(BaseModel):
    """试卷或参考答案与评分标准导出请求体。"""

    model_config = ConfigDict(extra="ignore")

    mode: Literal["paper", "answer"] = "paper"
    outputFormat: Literal["docx", "pdf"] = "docx"
    title: str
    subtitle: Optional[str] = None
    examInfo: Optional[str] = None
    examNotice: Optional[str] = None
    sections: list[ExportSection] = Field(default_factory=list)
    images: dict[str, str] = Field(default_factory=dict)

    @field_validator("outputFormat", mode="before")
    @classmethod
    def normalize_output_format(cls, value: Any) -> str:
        """统一输出格式为小写，未传或为空时默认 docx。"""
        if value is None or (isinstance(value, str) and not value.strip()):
            return "docx"
        if isinstance(value, str):
            return value.strip().lower()
        return value
