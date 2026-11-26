"""纯无状态文档转换任务的输入/输出 Schema 定义。"""

from enum import Enum
from typing import Optional
from pydantic import BaseModel


class TaskStatus(str, Enum):
    """文档转换任务状态枚举。"""

    PENDING = "PENDING"
    PROCESSING = "PROCESSING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"


class TaskSubmitResponse(BaseModel):
    """提交解析任务响应（202 Accepted）。"""

    taskId: str


class TaskStatusResponse(BaseModel):
    """任务状态查询响应。"""

    taskId: str
    status: TaskStatus
    progress: int
    error: Optional[str] = None


class TaskDeleteResponse(BaseModel):
    """清理任务响应。"""

    taskId: str
    deleted: bool
