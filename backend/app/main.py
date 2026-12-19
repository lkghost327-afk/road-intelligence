import asyncio
import logging
from contextlib import asynccontextmanager
from fastapi import FastAPI, status
from fastapi.middleware.cors import CORSMiddleware
from sqlalchemy import text
from app.config import settings
from app.api.v1.api import api_router
from app.db.session import engine

# Configure structured logging
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s"
)
logger = logging.getLogger("road_safety_backend")


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("Initializing Road Safety Intelligence Platform Backend...")
    try:
        async with asyncio.timeout(2.0):
            async with engine.begin() as conn:
                await conn.execute(text("SELECT 1;"))
        logger.info("Database connection successfully established.")
    except Exception as e:
        logger.warning(f"Database connection warning on startup: {e}")

    yield

    logger.info("Shutting down backend services...")
    await engine.dispose()


app = FastAPI(
    title=settings.PROJECT_NAME,
    openapi_url=f"{settings.API_V1_STR}/openapi.json",
    docs_url=f"{settings.API_V1_STR}/docs",
    redoc_url=f"{settings.API_V1_STR}/redoc",
    lifespan=lifespan
)

# CORS middleware configuration
app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.CORS_ORIGINS,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/health", tags=["health"], status_code=status.HTTP_200_OK)
async def health_check():
    """
    Health check endpoint verifying database connectivity (Deliverable 6 §14).
    """
    db_status = "healthy"
    try:
        async with asyncio.timeout(1.5):
            async with engine.begin() as conn:
                await conn.execute(text("SELECT 1;"))
    except Exception as e:
        logger.warning(f"Health check DB probe: {e}")
        db_status = "unreachable"

    return {
        "status": "ok" if db_status == "healthy" else "degraded",
        "database": db_status,
        "environment": settings.ENVIRONMENT,
        "algorithm_version": settings.ALGORITHM_VERSION
    }


# Include v1 API router
app.include_router(api_router, prefix=settings.API_V1_STR)


if __name__ == "__main__":
    import uvicorn
    uvicorn.run("app.main:app", host="0.0.0.0", port=8000, reload=True)
