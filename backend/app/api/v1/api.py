from fastapi import APIRouter
from app.api.v1.endpoints import events, hazards, segments, dashboard, devices, simulator, junctions

api_router = APIRouter()

api_router.include_router(events.router, prefix="/events", tags=["events"])
api_router.include_router(hazards.router, prefix="/hazards", tags=["hazards"])
api_router.include_router(segments.router, prefix="/segments", tags=["segments"])
api_router.include_router(dashboard.router, prefix="/dashboard", tags=["dashboard"])
api_router.include_router(devices.router, prefix="/devices", tags=["devices"])
api_router.include_router(simulator.router, prefix="/simulator", tags=["simulator"])
api_router.include_router(junctions.router, prefix="/junctions", tags=["junctions"])
