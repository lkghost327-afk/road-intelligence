from typing import Optional, List, Dict, Any, Literal
from pydantic import BaseModel, Field


class HazardBase(BaseModel):
    hazard_id: str
    type: str
    lat: float
    lon: float
    status: str
    first_seen: str
    last_seen: str
    report_count: int
    device_count: int
    trip_count: int
    average_confidence: float
    gps_uncertainty_m: Optional[float] = None
    bearing: Optional[float] = None
    risk_score: Optional[int] = None
    risk_category: Optional[str] = None
    source: Optional[str] = "CAMERA_AI"
    is_diagnostic: bool = False
    is_simulated: bool = False
    severity: Optional[float] = 0.5


class HazardDetail(HazardBase):
    reports: List[Dict[str, Any]] = []
    latest_score_components: Optional[Dict[str, float]] = None


class HazardSummary(BaseModel):
    total_hazards: int
    verified_hazards: int
    unverified_hazards: int
    critical_hazards: int
    high_risk_hazards: int
    moderate_hazards: int
    low_hazards: int
    hazard_types_count: Dict[str, int] = {}
    recent_events_count: int = 0


# ============================================================================
# GeoJSON Specifications for Stage 1.8 Map Delivery
# ============================================================================

class GeoJsonGeometry(BaseModel):
    type: Literal["Point", "LineString", "Polygon", "MultiPoint", "MultiLineString"]
    coordinates: Any


class GeoJsonFeature(BaseModel):
    type: Literal["Feature"] = "Feature"
    id: Optional[str] = None
    geometry: GeoJsonGeometry
    properties: Dict[str, Any] = Field(default_factory=dict)


class GeoJsonFeatureCollection(BaseModel):
    type: Literal["FeatureCollection"] = "FeatureCollection"
    features: List[GeoJsonFeature] = Field(default_factory=list)
    metadata: Optional[Dict[str, Any]] = None


# ============================================================================
# Ahead-of-Vehicle Warning Engine Models
# ============================================================================

class AheadHazardItem(BaseModel):
    event_id: str
    hazard_id: Optional[str] = None
    type: str
    latitude: float
    longitude: float
    severity: float = Field(..., ge=0.0, le=1.0)
    confidence: float = Field(..., ge=0.0, le=1.0)
    distance_ahead_m: float = Field(..., ge=0.0)
    lateral_offset_m: float = 0.0
    estimated_time_to_reach_s: Optional[float] = None
    last_reported_at: str
    verification_status: str
    source: str
    uncertainty_radius_m: float = 5.0
    is_diagnostic: bool = False
    is_simulated: bool = False
    alert_title: str
    alert_message: str


class AheadHazardsResponse(BaseModel):
    timestamp: str
    vehicle_location: Dict[str, float]
    heading_deg: float
    speed_mps: float
    lookahead_meters: float
    corridor_half_width_m: float
    disclaimer: str = (
        "Diagnostic advisory only. Not a certified automotive collision-avoidance system. "
        "Driver retains sole operational responsibility."
    )
    hazards_ahead: List[AheadHazardItem] = Field(default_factory=list)
    count: int = 0


# ============================================================================
# Accident and Road-Risk Hotspot Models
# ============================================================================

class AccidentHotspotItem(BaseModel):
    hotspot_id: str
    latitude: float
    longitude: float
    observation_window_days: int
    verified_accident_count: int
    total_reports: int
    independent_devices: int
    severity_index: float
    last_accident_at: str
    confidence: float
    label: str = "VERIFIED ACCIDENT HOTSPOT"


class RoadRiskHotspotItem(BaseModel):
    hotspot_id: str
    latitude: float
    longitude: float
    risk_level: str  # LOW, MODERATE, HIGH, CRITICAL
    experimental_risk_score: int  # 0 to 100
    hazard_count: int
    near_miss_count: int
    observation_window_days: int
    independent_contributing_devices: int
    last_observed_at: str
    data_quality_index: float
    label: str = "EXPERIMENTAL ROAD-RISK HOTSPOT"
    disclaimer: str = (
        "Experimental statistical risk index derived from hazard density and near-miss telemetry. "
        "Does not constitute an empirical accident forecast."
    )


class HotspotsResponse(BaseModel):
    timestamp: str
    accident_hotspots: List[AccidentHotspotItem] = Field(default_factory=list)
    road_risk_hotspots: List[RoadRiskHotspotItem] = Field(default_factory=list)
    summary: Dict[str, Any] = Field(default_factory=dict)
