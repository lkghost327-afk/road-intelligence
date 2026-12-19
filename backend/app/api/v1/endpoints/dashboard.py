import logging
from typing import Dict, Any, List
from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func, desc, cast
from geoalchemy2 import Geometry

from app.db.session import get_db
from app.models.schema import Hazard, RoadEvent, RiskScore, EventOutbox
from app.services.scoring_engine import classify_hazard_score

logger = logging.getLogger(__name__)
router = APIRouter()


@router.get("/summary")
async def get_dashboard_summary(
    db: AsyncSession = Depends(get_db)
):
    """
    Consolidated dashboard KPI summary and recent hazard list.
    """
    # Hazard counts
    h_total = (await db.execute(select(func.count(Hazard.hazard_id)))).scalar() or 0
    h_verified = (await db.execute(select(func.count(Hazard.hazard_id)).where(Hazard.status == "VERIFIED"))).scalar() or 0
    h_unverified = (await db.execute(select(func.count(Hazard.hazard_id)).where(Hazard.status == "UNVERIFIED"))).scalar() or 0
    h_new = (await db.execute(select(func.count(Hazard.hazard_id)).where(Hazard.status == "NEW"))).scalar() or 0

    # Total events
    ev_total = (await db.execute(select(func.count(RoadEvent.event_id)))).scalar() or 0

    # Undispatched outbox count (processing health)
    outbox_pending = (await db.execute(select(func.count(EventOutbox.outbox_id)).where(EventOutbox.dispatched == False))).scalar() or 0

    # Latest risk scores breakdown
    score_subq = (
        select(
            RiskScore.hazard_id,
            RiskScore.final_score,
            func.row_number().over(
                partition_by=RiskScore.hazard_id,
                order_by=[RiskScore.run_sequence.desc(), RiskScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    scores_q = await db.execute(select(score_subq.c.final_score).where(score_subq.c.rn == 1))
    scores = [s for s, in scores_q.all() if s is not None]

    critical = sum(1 for s in scores if s >= 85)
    high = sum(1 for s in scores if 70 <= s < 85)
    moderate = sum(1 for s in scores if 50 <= s < 70)
    low = sum(1 for s in scores if s < 50)

    # Type breakdown
    type_q = await db.execute(select(Hazard.type, func.count(Hazard.hazard_id)).group_by(Hazard.type))
    types_breakdown = {t: c for t, c in type_q.all()}

    # Recent 10 events
    recent_ev_q = (
        select(
            RoadEvent.event_id,
            RoadEvent.event_type,
            RoadEvent.confidence,
            RoadEvent.gps_accuracy_m,
            RoadEvent.status,
            RoadEvent.created_at,
            func.ST_Y(cast(RoadEvent.geom, Geometry)).label("lat"),
            func.ST_X(cast(RoadEvent.geom, Geometry)).label("lon")
        )
        .order_by(desc(RoadEvent.created_at))
        .limit(10)
    )
    recent_ev_rows = (await db.execute(recent_ev_q)).all()
    recent_events = []
    for ev_id, ev_type, conf, acc, st, ts, lat, lon in recent_ev_rows:
        recent_events.append({
            "event_id": str(ev_id),
            "event_type": ev_type,
            "confidence": conf,
            "gps_accuracy_m": acc,
            "status": st,
            "created_at": ts.isoformat() if ts else None,
            "lat": float(lat) if lat is not None else 0.0,
            "lon": float(lon) if lon is not None else 0.0
        })

    return {
        "kpis": {
            "total_hazards": h_total,
            "verified_hazards": h_verified,
            "unverified_hazards": h_unverified,
            "new_hazards": h_new,
            "total_events": ev_total,
            "critical_hazards": critical,
            "high_risk_hazards": high,
            "moderate_hazards": moderate,
            "low_hazards": low,
            "pending_outbox_events": outbox_pending
        },
        "type_breakdown": types_breakdown,
        "recent_events": recent_events
    }
