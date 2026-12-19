import asyncio
import json
import logging
import math
import time
import uuid
from datetime import datetime, timezone
from typing import Dict, Any, List, Optional
from fastapi import APIRouter, HTTPException, WebSocket, WebSocketDisconnect, status, Body
from pydantic import BaseModel, Field

logger = logging.getLogger(__name__)
router = APIRouter()

# In-memory store for active simulation sessions (keyed by session_id)
# Persisted in memory on server for live synchronization
_sessions: Dict[str, Dict[str, Any]] = {}
_connections: Dict[str, List[WebSocket]] = {}

# Roadway waypoints (B.S. Abdur Rahman Crescent Institute / Vandalur roadway baseline)
CAMPUS_WAYPOINTS = [
    {"lat": 12.875150, "lon": 80.084850},
    {"lat": 12.875320, "lon": 80.084940},
    {"lat": 12.875500, "lon": 80.085050},
    {"lat": 12.875700, "lon": 80.085180},
    {"lat": 12.875910, "lon": 80.085320},
    {"lat": 12.876120, "lon": 80.085460},
    {"lat": 12.876350, "lon": 80.085600},
    {"lat": 12.876580, "lon": 80.085750},
    {"lat": 12.876800, "lon": 80.085900},
    {"lat": 12.877020, "lon": 80.086050},
]

class CreateSessionRequest(BaseModel):
    scenario: str = Field(default="pothole-emergency", description="Scenario: pothole-emergency, sudden-braking, normal-driving")
    session_id: Optional[str] = None
    road_name: Optional[str] = "Crescent Highway Corridor"

class JoinSessionRequest(BaseModel):
    vehicle_id: str = Field(..., description="Role: CAR_A or CAR_B")
    device_serial: Optional[str] = None
    device_model: Optional[str] = None

class VehicleTelemetryUpdate(BaseModel):
    vehicle_id: str
    latitude: float
    longitude: float
    speed_kmh: float
    heading_deg: float
    accel_mps2: float = 0.0
    brake_state: str = "CRUISING"  # ACCELERATING, CRUISING, BRAKING, EMERGENCY
    timestamp_utc: Optional[str] = None

class SimulatedEventPayload(BaseModel):
    event_type: str = "POTHOLE"
    severity: float = 0.85
    confidence: float = 0.95
    latitude: float
    longitude: float
    vehicle_id: str = "CAR_A"
    description: Optional[str] = None

def haversine_distance_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    R = 6371000.0
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlam = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2.0)**2 + math.cos(phi1) * math.cos(phi2) * math.sin(dlam / 2.0)**2
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))
    return R * c

def compute_collision_risk(car_a: Dict[str, Any], car_b: Dict[str, Any]) -> Dict[str, Any]:
    """
    Computes deterministic collision risk and Time-to-Collision (TTC) between Car A and Car B.
    """
    lat_a, lon_a = car_a.get("latitude", 12.875700), car_a.get("longitude", 80.085180)
    lat_b, lon_b = car_b.get("latitude", 12.875320), car_b.get("longitude", 80.084940)
    
    speed_a_kmh = car_a.get("speed_kmh", 0.0)
    speed_b_kmh = car_b.get("speed_kmh", 0.0)
    speed_a_mps = speed_a_kmh / 3.6
    speed_b_mps = speed_b_kmh / 3.6
    
    dist_gap_m = haversine_distance_m(lat_a, lon_a, lat_b, lon_b)
    
    # Closing speed is the rate at which Car B closes the gap towards Car A
    rel_speed_mps = speed_b_mps - speed_a_mps
    closing_speed_mps = max(0.0, rel_speed_mps)
    closing_speed_kmh = closing_speed_mps * 3.6
    
    # Basic Time to Collision: TTC = Distance Gap / Closing Speed
    if closing_speed_mps > 0.3:
        ttc_s = dist_gap_m / closing_speed_mps
    else:
        ttc_s = 999.0
        
    # Stopping distances
    # Reaction distance for Car B (1.2s driver reaction)
    reaction_dist_m = speed_b_mps * 1.2
    # Braking distance at typical deceleration -5.5 m/s^2
    braking_dist_m = (speed_b_mps ** 2) / (2 * 5.5) if speed_b_mps > 0 else 0.0
    safe_following_dist_m = reaction_dist_m + braking_dist_m + 5.0
    
    # Conflict classification
    if dist_gap_m < 10.0 and speed_b_kmh > 15.0:
        risk_level = "CRITICAL"
        conflict = True
    elif ttc_s < 2.5 or (dist_gap_m < safe_following_dist_m * 0.5 and closing_speed_kmh > 10.0):
        risk_level = "CRITICAL"
        conflict = True
    elif ttc_s < 4.5 or dist_gap_m < safe_following_dist_m * 0.75:
        risk_level = "HIGH RISK"
        conflict = True
    elif ttc_s < 6.5 or closing_speed_kmh > 15.0:
        risk_level = "CAUTION"
        conflict = False
    else:
        risk_level = "NORMAL"
        conflict = False
        
    recommendation = "MAINTAIN CURRENT SPEED"
    if risk_level == "CRITICAL":
        recommendation = "EMERGENCY BRAKE IMMEDIATELY"
    elif risk_level == "HIGH RISK":
        recommendation = "BRAKE AND INCREASE FOLLOWING DISTANCE"
    elif risk_level == "CAUTION":
        recommendation = "PREPARE TO SLOW DOWN — FOLLOWING DISTANCE REDUCING"
        
    return {
        "distance_gap_m": round(dist_gap_m, 2),
        "relative_speed_kmh": round(rel_speed_mps * 3.6, 2),
        "closing_speed_kmh": round(closing_speed_kmh, 2),
        "ttc_s": round(ttc_s, 2) if ttc_s < 999.0 else None,
        "safe_following_dist_m": round(safe_following_dist_m, 2),
        "risk_level": risk_level,
        "conflict_detected": conflict,
        "conflict_zone": {
            "lat": (lat_a + lat_b) / 2.0,
            "lon": (lon_a + lon_b) / 2.0,
            "radius_m": max(5.0, dist_gap_m / 2.0)
        },
        "recommendation": recommendation,
        "algorithm_label": "AI/ALGORITHM-ASSISTED COLLISION RISK ESTIMATION"
    }

@router.post("/sessions", status_code=status.HTTP_201_CREATED)
async def create_simulation_session(req: CreateSessionRequest):
    """
    Creates a new shared live two-phone simulation session.
    """
    sess_id = req.session_id or f"SIM-{uuid.uuid4().hex[:8].upper()}"
    
    # Initial state with Car A ahead of Car B
    session_data = {
        "session_id": sess_id,
        "scenario": req.scenario,
        "road_name": req.road_name,
        "status": "CREATED",
        "created_at": datetime.now(timezone.utc).isoformat(),
        "joined_devices": {},
        "car_a": {
            "vehicle_id": "CAR_A",
            "role": "LEAD_VEHICLE",
            "latitude": 12.875600,
            "longitude": 80.085120,
            "speed_kmh": 45.0,
            "heading_deg": 28.5,
            "accel_mps2": 0.0,
            "brake_state": "CRUISING",
            "v2v_sent_count": 0,
            "last_seen": time.time()
        },
        "car_b": {
            "vehicle_id": "CAR_B",
            "role": "APPROACHING_VEHICLE",
            "latitude": 12.875250,
            "longitude": 80.084900,
            "speed_kmh": 50.0,
            "heading_deg": 28.5,
            "accel_mps2": 0.0,
            "brake_state": "CRUISING",
            "v2v_received_count": 0,
            "last_seen": time.time()
        },
        "hazards": [
            {
                "hazard_id": f"HAZ-SIM-{uuid.uuid4().hex[:6].upper()}",
                "event_type": "POTHOLE",
                "severity": 0.90,
                "confidence": 0.96,
                "latitude": 12.875910,
                "longitude": 80.085320,
                "source": "SIMULATOR",
                "is_simulated": True,
                "detected_by": "CAR_A"
            }
        ],
        "events_log": [],
        "risk_averted": False,
        "waypoints": CAMPUS_WAYPOINTS
    }
    
    session_data["collision_risk"] = compute_collision_risk(session_data["car_a"], session_data["car_b"])
    _sessions[sess_id] = session_data
    _connections[sess_id] = []
    
    logger.info(f"Created simulation session {sess_id} (scenario={req.scenario})")
    return session_data

@router.get("/sessions/{session_id}/state")
async def get_session_state(session_id: str):
    """
    Returns the current full state of the simulation session.
    """
    if session_id not in _sessions:
        raise HTTPException(status_code=404, detail=f"Simulation session {session_id} not found")
    return _sessions[session_id]

@router.post("/sessions/{session_id}/join")
async def join_session(session_id: str, req: JoinSessionRequest):
    """
    Registers a physical device (Phone A / Phone B) to Car A or Car B role.
    """
    if session_id not in _sessions:
        raise HTTPException(status_code=404, detail=f"Simulation session {session_id} not found")
        
    sess = _sessions[session_id]
    v_id = req.vehicle_id.upper()
    if v_id not in ("CAR_A", "CAR_B"):
        raise HTTPException(status_code=400, detail="vehicle_id must be CAR_A or CAR_B")
        
    sess["joined_devices"][v_id] = {
        "device_serial": req.device_serial or "UNKNOWN",
        "device_model": req.device_model or "Android Device",
        "joined_at": datetime.now(timezone.utc).isoformat()
    }
    
    logger.info(f"Device {req.device_serial} joined {session_id} as {v_id}")
    
    # Broadcast join update to all connected WebSockets
    await broadcast_session_update(session_id)
    return {
        "status": "JOINED",
        "session_id": session_id,
        "vehicle_id": v_id,
        "all_joined": len(sess["joined_devices"]) >= 2,
        "joined_devices": sess["joined_devices"]
    }

@router.post("/sessions/{session_id}/start")
async def start_session(session_id: str):
    """
    Transitions the simulation session to ACTIVE state.
    """
    if session_id not in _sessions:
        raise HTTPException(status_code=404, detail=f"Simulation session {session_id} not found")
        
    sess = _sessions[session_id]
    sess["status"] = "ACTIVE"
    sess["started_at"] = datetime.now(timezone.utc).isoformat()
    
    logger.info(f"Started simulation session {session_id}")
    await broadcast_session_update(session_id)
    return sess

@router.post("/sessions/{session_id}/stop")
async def stop_session(session_id: str):
    """
    Stops the simulation session.
    """
    if session_id not in _sessions:
        raise HTTPException(status_code=404, detail=f"Simulation session {session_id} not found")
        
    sess = _sessions[session_id]
    sess["status"] = "STOPPED"
    sess["stopped_at"] = datetime.now(timezone.utc).isoformat()
    
    logger.info(f"Stopped simulation session {session_id}")
    await broadcast_session_update(session_id)
    return {"status": "STOPPED", "session_id": session_id}

@router.post("/sessions/{session_id}/state")
async def update_vehicle_state(session_id: str, update: VehicleTelemetryUpdate):
    """
    Updates live telemetry for Car A or Car B and recalculates collision risk.
    """
    if session_id not in _sessions:
        raise HTTPException(status_code=404, detail=f"Simulation session {session_id} not found")
        
    sess = _sessions[session_id]
    v_id = update.vehicle_id.upper()
    target_key = "car_a" if v_id == "CAR_A" else "car_b"
    
    sess[target_key].update({
        "latitude": update.latitude,
        "longitude": update.longitude,
        "speed_kmh": update.speed_kmh,
        "heading_deg": update.heading_deg,
        "accel_mps2": update.accel_mps2,
        "brake_state": update.brake_state,
        "last_seen": time.time()
    })
    
    # Recalculate collision risk
    sess["collision_risk"] = compute_collision_risk(sess["car_a"], sess["car_b"])
    
    # Check if risk was averted
    if sess["collision_risk"]["risk_level"] == "NORMAL" and sess.get("had_critical_risk", False):
        sess["risk_averted"] = True
    elif sess["collision_risk"]["risk_level"] in ("HIGH RISK", "CRITICAL"):
        sess["had_critical_risk"] = True
        
    await broadcast_session_update(session_id)
    return {
        "status": "UPDATED",
        "session_id": session_id,
        "collision_risk": sess["collision_risk"]
    }

@router.post("/sessions/{session_id}/events")
async def inject_simulated_event(session_id: str, payload: SimulatedEventPayload):
    """
    Injects a simulated road hazard event into the shared session.
    """
    if session_id not in _sessions:
        raise HTTPException(status_code=404, detail=f"Simulation session {session_id} not found")
        
    sess = _sessions[session_id]
    event_record = {
        "event_id": f"SIM-EVT-{uuid.uuid4().hex[:8].upper()}",
        "session_id": session_id,
        "event_type": payload.event_type.upper(),
        "severity": payload.severity,
        "confidence": payload.confidence,
        "latitude": payload.latitude,
        "longitude": payload.longitude,
        "vehicle_id": payload.vehicle_id,
        "source": "SIMULATOR",
        "is_simulated": True,
        "timestamp_utc": datetime.now(timezone.utc).isoformat(),
        "description": payload.description or f"Simulated {payload.event_type} ahead"
    }
    
    sess["hazards"].append(event_record)
    sess["events_log"].append(event_record)
    
    if payload.vehicle_id == "CAR_A":
        sess["car_a"]["v2v_sent_count"] += 1
        sess["car_b"]["v2v_received_count"] += 1
        
    logger.info(f"Injected event {event_record['event_type']} into {session_id}")
    await broadcast_session_update(session_id)
    return event_record

async def broadcast_session_update(session_id: str):
    """Helper to broadcast latest state to all connected WebSockets."""
    conns = _connections.get(session_id, [])
    if not conns or session_id not in _sessions:
        return
        
    data = json.dumps(_sessions[session_id])
    for ws in list(conns):
        try:
            await ws.send_text(data)
        except Exception:
            conns.remove(ws)

@router.websocket("/sessions/{session_id}/stream")
async def session_websocket_stream(websocket: WebSocket, session_id: str):
    """
    WebSocket endpoint streaming shared live simulation updates at ~10 Hz.
    """
    await websocket.accept()
    if session_id not in _sessions:
        await websocket.send_json({"error": f"Session {session_id} not found"})
        await websocket.close()
        return
        
    if session_id not in _connections:
        _connections[session_id] = []
    _connections[session_id].append(websocket)
    
    # Send initial full state immediately
    await websocket.send_text(json.dumps(_sessions[session_id]))
    
    try:
        while True:
            # Receive client telemetry updates or ping
            raw = await websocket.receive_text()
            try:
                msg = json.loads(raw)
                if msg.get("type") == "TELEMETRY":
                    v_id = msg.get("vehicle_id", "CAR_A").upper()
                    target = "car_a" if v_id == "CAR_A" else "car_b"
                    sess = _sessions[session_id]
                    sess[target].update({
                        "latitude": float(msg.get("latitude", sess[target]["latitude"])),
                        "longitude": float(msg.get("longitude", sess[target]["longitude"])),
                        "speed_kmh": float(msg.get("speed_kmh", sess[target]["speed_kmh"])),
                        "heading_deg": float(msg.get("heading_deg", sess[target]["heading_deg"])),
                        "accel_mps2": float(msg.get("accel_mps2", 0.0)),
                        "brake_state": msg.get("brake_state", "CRUISING"),
                        "last_seen": time.time()
                    })
                    sess["collision_risk"] = compute_collision_risk(sess["car_a"], sess["car_b"])
                    await broadcast_session_update(session_id)
            except Exception as e:
                logger.warning(f"Error handling WebSocket message: {e}")
    except WebSocketDisconnect:
        if websocket in _connections.get(session_id, []):
            _connections[session_id].remove(websocket)
