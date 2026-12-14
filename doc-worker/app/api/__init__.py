"""Doc Worker API 路由聚合模块。"""

from fastapi import APIRouter

from app.api.convert import router as convert_router
from app.api.export import router as export_router
from app.api.tasks import router as tasks_router

router = APIRouter()


@router.get("/")
async def root():
    """Doc Worker API 根健康提示。"""
    return {"message": "Welcome to Quest Forge Doc Worker"}


router.include_router(tasks_router, prefix="/v1/tasks", tags=["tasks"])
router.include_router(export_router, prefix="/v1/export", tags=["export"])
router.include_router(convert_router, prefix="/v1/convert", tags=["convert"])
