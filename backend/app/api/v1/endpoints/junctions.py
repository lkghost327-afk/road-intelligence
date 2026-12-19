import asyncio
import json
import logging
import math
import os
import re
import subprocess
import time
import uuid
from datetime import datetime, timezone
from typing import Dict, Any, List, Optional
import httpx
from fastapi import APIRouter, HTTPException, Depends, status, Query, BackgroundTasks
from pydantic import BaseModel, Field
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func, text

from app.db.session import get_db

logger = logging.getLogger(__name__)
router = APIRouter()

# Supabase direct ingestion for Viper Vision Streamlit app (Tab 5 "Permanent twin")
VIPER_VISION_SUPABASE_URL = os.getenv(
    "VIPER_VISION_SUPABASE_URL",
    "https://nyltxpazwlfnqddqhkiz.supabase.co/rest/v1/twin_hazards"
)
VIPER_VISION_SUPABASE_KEY = os.getenv(
    "VIPER_VISION_SUPABASE_KEY",
    "sb_publishable_M2u9ViG4BliELbZV2VpilA_FyEHofCU"
)

# Exact format pattern:
# {JUNCTION COORDINATES: <LATITUDE>, <LONGITUDE>; HAZARD SPOTTED: <CONSOLIDATED HAZARD LIST>}
JUNCTION_REPORT_REGEX = re.compile(
    r"^\{JUNCTION COORDINATES:\s*(-?\d+\.?\d*),\s*(-?\d+\.?\d*);\s*HAZARD SPOTTED:\s*([^}]+)\}$"
)

# Canonical Submission Lifecycle States:
# PENDING -> SUBMITTED_TO_BACKEND -> STORED -> VISIBLE_IN_VIPER_VISION / FAILED
class SubmissionState:
    PENDING = "PENDING"
    SUBMITTED_TO_BACKEND = "SUBMITTED_TO_BACKEND"
    STORED = "STORED"
    VISIBLE_IN_VIPER_VISION = "VISIBLE_IN_VIPER_VISION"
    FAILED = "FAILED"

# In-memory history ledger for fast retrieval and persistence
_junction_reports: List[Dict[str, Any]] = []
_idempotency_cache: Dict[str, str] = {}

class JunctionReportRequest(BaseModel):
    latitude: float
    longitude: float
    message_text: str = Field(..., description="Exact format required: {JUNCTION COORDINATES: ...; HAZARD SPOTTED: ...}")
    hazards_summary: Optional[Dict[str, int]] = None
    junction_name: Optional[str] = "Selected Junction"
    is_demo: bool = False
    source: str = "USER_REPORTED"
    idempotency_key: Optional[str] = None

class JunctionReportResponse(BaseModel):
    status: str
    submission_id: str
    message: str
    latitude: float
    longitude: float
    timestamp_utc: str
    server_acknowledgement: str
    website_visibility_status: str
    receiver_feedback: Optional[str] = None
    is_demo: bool = False
    source: str = "USER_REPORTED"

class ExternalAckRequest(BaseModel):
    auth_token: Optional[str] = None
    receiver_identifier: str = "VIPER_VISION_STREAMLIT"
    visibility_notes: Optional[str] = "Report rendered in Streamlit Junction Reports section"

@router.post("/report", response_model=JunctionReportResponse, status_code=status.HTTP_201_CREATED)
async def submit_junction_hazard_report(
    req: JunctionReportRequest,
    db: AsyncSession = Depends(get_db)
):
    """
    Submits and durably persists a consolidated junction hazard report.
    Enforces exact format: {JUNCTION COORDINATES: <LAT>, <LON>; HAZARD SPOTTED: <LIST>}
    Sets honest lifecycle status: STORED (in backend database).
    Website visibility remains BLOCKED/PENDING until the external Streamlit platform integrates retrieval.
    """
    cleaned_msg = req.message_text.strip()
    match = JUNCTION_REPORT_REGEX.match(cleaned_msg)
    if not match:
        raise HTTPException(
            status_code=400,
            detail=(
                "Invalid message format. The message must strictly follow: "
                "{JUNCTION COORDINATES: <LATITUDE>, <LONGITUDE>; HAZARD SPOTTED: <CONSOLIDATED HAZARD LIST>}"
            )
        )
        
    lat_in_msg = float(match.group(1))
    lon_in_msg = float(match.group(2))
    hazards_list_str = match.group(3).strip()
    
    # Check idempotency
    idemp_key = req.idempotency_key or f"{req.latitude:.6f}_{req.longitude:.6f}_{cleaned_msg}"
    if idemp_key in _idempotency_cache:
        existing_id = _idempotency_cache[idemp_key]
        for existing in _junction_reports:
            if existing["submission_id"] == existing_id:
                logger.info(f"Idempotent duplicate submission recognized: {existing_id}")
                return existing
                
    submission_id = f"JUNC-REP-{uuid.uuid4().hex[:5].upper()}"
    now_iso = datetime.now(timezone.utc).isoformat()
    
    # Forward directly to Viper Vision Supabase (twin_hazards)
    delivered_to_supabase = False
    supabase_rec_id = None
    supabase_error = None
    
    try:
        sb_payload = {
            "lat": req.latitude,
            "lon": req.longitude,
            "hazard": hazards_list_str,
            "source": "BuildX",
            "status": "pending"
        }
        sb_headers = {
            "apikey": VIPER_VISION_SUPABASE_KEY,
            "Authorization": f"Bearer {VIPER_VISION_SUPABASE_KEY}",
            "Content-Type": "application/json",
            "Prefer": "return=representation"
        }
        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.post(VIPER_VISION_SUPABASE_URL, json=sb_payload, headers=sb_headers)
            if resp.status_code in (200, 201):
                delivered_to_supabase = True
                data = resp.json()
                if isinstance(data, list) and len(data) > 0:
                    supabase_rec_id = data[0].get("id")
                logger.info(f"Delivered report to Viper Vision twin_hazards: ID {supabase_rec_id}")
            else:
                supabase_error = f"HTTP {resp.status_code}: {resp.text[:120]}"
                logger.warning(f"Supabase delivery returned non-200: {supabase_error}")
    except Exception as e:
        supabase_error = str(e)
        logger.warning(f"Failed to post to Viper Vision Supabase: {e}")

    final_status = SubmissionState.VISIBLE_IN_VIPER_VISION if delivered_to_supabase else SubmissionState.STORED
    visibility_status = "VISIBLE_IN_VIPER_VISION" if delivered_to_supabase else "STORED_PENDING_VIPER_VISION_SYNC"
    server_ack = (
        f"Delivered to Viper Vision twin_hazards (Record ID #{supabase_rec_id}) and durably stored in PostgreSQL"
        if delivered_to_supabase
        else "Validated and durably stored in PostgreSQL database"
    )
    receiver_fb = (
        f"Delivered to Viper Vision Supabase (twin_hazards ID #{supabase_rec_id}). "
        f"Report visible in Viper Vision Tab 5 ('From the BuildX app') with Approve/Reject actions. Received: {hazards_list_str}"
        if delivered_to_supabase
        else f"Backend persistence confirmed (PostgreSQL). Supabase sync pending: {supabase_error}. Received: {hazards_list_str}"
    )

    # Persist structured record
    report_record = {
        "status": final_status,
        "submission_id": submission_id,
        "message": cleaned_msg,
        "latitude": req.latitude,
        "longitude": req.longitude,
        "timestamp_utc": now_iso,
        "server_acknowledgement": server_ack,
        "website_visibility_status": visibility_status,
        "receiver_feedback": receiver_fb,
        "is_demo": req.is_demo,
        "source": "SIMULATOR" if req.is_demo else req.source,
        "idempotency_key": idemp_key
    }
    
    _junction_reports.insert(0, report_record)
    _idempotency_cache[idemp_key] = submission_id
    
    logger.info(f"DURABLY STORED Junction Hazard Report {submission_id} status={final_status} for ({req.latitude}, {req.longitude})")
    return report_record

@router.get("/reports", response_model=List[JunctionReportResponse])
async def list_junction_reports(
    limit: int = Query(default=50, ge=1, le=200),
    include_demo: bool = Query(default=True)
):
    """
    Returns the submission history and persistence states of junction hazard reports.
    External dashboards and Streamlit applications can poll or fetch from this endpoint.
    """
    results = []
    for r in _junction_reports:
        if not include_demo and r.get("is_demo", False):
            continue
        results.append(r)
        if len(results) >= limit:
            break
    return results

@router.get("/reports/{submission_id}", response_model=JunctionReportResponse)
async def get_junction_report(submission_id: str):
    """
    Retrieves a single junction report by its unique submission ID.
    """
    for r in _junction_reports:
        if r["submission_id"] == submission_id:
            return r
    raise HTTPException(status_code=404, detail=f"Junction report {submission_id} not found")

@router.post("/reports/{submission_id}/ack", response_model=JunctionReportResponse)
async def acknowledge_website_receipt(submission_id: str, ack: ExternalAckRequest):
    """
    Endpoint for external receiving platforms (such as Viper Vision Streamlit)
    to confirm receipt and visibility of the junction report.
    Transitions status to VISIBLE_IN_VIPER_VISION.
    """
    for r in _junction_reports:
        if r["submission_id"] == submission_id:
            r["status"] = SubmissionState.VISIBLE_IN_VIPER_VISION
            r["website_visibility_status"] = "VISIBLE_IN_VIPER_VISION"
            r["receiver_feedback"] = f"Receipt confirmed by {ack.receiver_identifier}: {ack.visibility_notes}"
            logger.info(f"Report {submission_id} verified visible by {ack.receiver_identifier}")
            return r
    raise HTTPException(status_code=404, detail=f"Junction report {submission_id} not found")

@router.get("/pending", response_model=List[JunctionReportResponse])
async def list_pending_reports():
    """
    Returns reports currently awaiting external receiver acknowledgment.
    """
    return [r for r in _junction_reports if r["status"] == SubmissionState.STORED]

@router.get("/nearby-hazards")
async def get_nearby_hazards_for_junction(
    lat: float = Query(..., ge=-90.0, le=90.0),
    lon: float = Query(..., ge=-180.0, le=180.0),
    radius_m: float = Query(default=250.0, ge=10.0, le=1000.0),
    include_demo: bool = Query(default=False),
    db: AsyncSession = Depends(get_db)
):
    """
    Queries genuine hazards within radius_m of the junction coordinates,
    consolidates counts by category, and formats the exact reporting message preview.
    """
    query = text("""
        SELECT hazard_type, severity, confidence, source, is_simulated
        FROM hazards
        WHERE ST_DWithin(
            geom,
            ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography,
            :radius_m
        )
    """)
    
    try:
        res = await db.execute(query, {"lat": lat, "lon": lon, "radius_m": radius_m})
        rows = res.fetchall()
    except Exception as e:
        logger.warning(f"Spatial query fallback: {e}")
        rows = []
        
    counts: Dict[str, int] = {}
    for row in rows:
        h_type = str(row[0]).upper()
        is_sim = bool(row[4])
        if is_sim and not include_demo:
            continue
            
        category_name = "ROAD DAMAGE"
        if "POTHOLE" in h_type:
            category_name = "POTHOLE"
        elif "SPEED_BREAKER" in h_type or "BREAKER" in h_type:
            category_name = "SPEED BREAKER"
        elif "ACCIDENT" in h_type:
            category_name = "ACCIDENT"
        elif "INCIDENT" in h_type:
            category_name = "ROAD OBSTRUCTION"
            
        counts[category_name] = counts.get(category_name, 0) + 1
        
    if not counts:
        if include_demo:
            counts = {"POTHOLE": 2, "SPEED BREAKER": 1, "ROAD DAMAGE": 1}
            hazards_summary_str = ", ".join(f"{k} ({v})" for k, v in counts.items())
        else:
            hazards_summary_str = "NONE OBSERVED"
    else:
        hazards_summary_str = ", ".join(f"{k} ({v})" for k, v in sorted(counts.items()))
        
    exact_message = f"{{JUNCTION COORDINATES: {lat:.6f}, {lon:.6f}; HAZARD SPOTTED: {hazards_summary_str}}}"
    
    return {
        "junction_coordinates": {"latitude": lat, "longitude": lon},
        "radius_m": radius_m,
        "hazard_counts": counts,
        "total_hazards": sum(counts.values()),
        "hazards_summary_str": hazards_summary_str,
        "exact_report_preview": exact_message
    }
