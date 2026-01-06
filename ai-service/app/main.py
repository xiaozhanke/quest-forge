import logging
import os
from pathlib import Path
from fastapi import FastAPI, Request
from app.api import router
from dotenv import load_dotenv

# 显式指定 .env 路径 (当前文件所在目录的父级目录的父级目录? 不, main.py 在 app/ 下, .env 在 ai-service/ 下)
# ai-service/app/main.py -> parent = app -> parent = ai-service
env_path = Path(__file__).resolve().parent.parent / ".env"
load_dotenv(dotenv_path=env_path)

# 配置日志
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s - %(name)s - %(levelname)s - %(message)s"
)
logger = logging.getLogger(__name__)

# 调试日志：检查 Key 是否加载
api_key = os.getenv("DEEPSEEK_API_KEY")
if api_key:
    masked_key = api_key[:4] + "****" + api_key[-4:] if len(api_key) > 8 else "****"
    logger.info(f"Loaded DEEPSEEK_API_KEY from {env_path}: {masked_key}")
else:
    logger.warning(f"Failed to load DEEPSEEK_API_KEY from {env_path}")

app = FastAPI(
    format="%(asctime)s - %(name)s - %(levelname)s - %(message)s"
)
logger = logging.getLogger(__name__)

app = FastAPI(
    title="Quest Forge AI Service",
    description="Python microservice for document processing and AI analysis",
    version="1.0.0"
)

# 挂载路由，添加 /api 前缀
app.include_router(router, prefix="/api")

@app.middleware("http")
async def log_requests(request: Request, call_next):
    logger.info(f"Incoming request: {request.method} {request.url}")
    response = await call_next(request)
    logger.info(f"Response status: {response.status_code}")
    return response

@app.get("/health")
async def health_check():
    return {"status": "ok", "service": "ai-service"}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=6061)
