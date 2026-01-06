from fastapi import APIRouter
from app.api.paper import router as paper_router

router = APIRouter()

@router.get("/")
async def root():
    return {"message": "Welcome to Quest Forge AI Service"}

router.include_router(paper_router, tags=["paper"])
