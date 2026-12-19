from typing import Optional, List, Dict, Any
from pydantic import BaseModel


class RoadSegmentResponse(BaseModel):
    segment_id: str
    road_name: str
    length_km: float
    hazard_count: int = 0
    near_miss_count: int = 0
    hazard_density: float = 0.0
    near_miss_density: float = 0.0
    segment_score: Optional[float] = None
    risk_category: Optional[str] = None
    geojson_geometry: Optional[Dict[str, Any]] = None

    model_config = {"from_attributes": True}
