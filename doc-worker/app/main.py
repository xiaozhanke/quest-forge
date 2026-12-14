"""Quest Forge 无状态文档处理 Worker 入口。"""

import logging
from pathlib import Path

from dotenv import load_dotenv
from fastapi import FastAPI, Request

from app.api import router

env_path = Path(__file__).resolve().parent.parent / ".env"
load_dotenv(dotenv_path=env_path)

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s - %(name)s - %(levelname)s - %(message)s",
)
logger = logging.getLogger(__name__)

logger.info("正在启动 Quest Forge Doc Worker...")

app = FastAPI(
    title="Quest Forge Doc Worker",
    description="Stateless Python microservice for document conversion and packaging",
    version="2.0.0",
)

# 挂载路由，完整业务路径包含 /api/v1/convert/**、/api/v1/export/** 与 /api/v1/tasks/**
app.include_router(router, prefix="/api")


@app.middleware("http")
async def log_requests(request: Request, call_next):
    """记录请求入站与响应状态码。"""
    logger.info("收到请求: %s %s", request.method, request.url)
    response = await call_next(request)
    logger.info("响应状态: %s", response.status_code)
    return response


@app.get("/health")
async def health_check():
    """服务健康检查接口。"""
    return {"status": "ok", "service": "doc-worker"}


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="0.0.0.0", port=6061)
