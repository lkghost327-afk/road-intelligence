import logging
import uuid
from typing import Optional, List
from fastapi import APIRouter, Depends, HTTPException, status, Query
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func, desc, text

from app.db.session import get_db
from app.models.schema import RoadSegment, RoadSegmentScore
from app.schemas.segment import RoadSegmentResponse

logger = logging.getLogger(__name__)
router = APIRouter()


@router.get("", response_model=List[RoadSegmentResponse])
async def list_road_segments(
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db)
):
    """
    List road segments with their latest calculated segment risk scores.
    """
    score_subq = (
        select(
            RoadSegmentScore.segment_id,
            RoadSegmentScore.hazard_density,
            RoadSegmentScore.near_miss_density,
            RoadSegmentScore.segment_score,
            func.row_number().over(
                partition_by=RoadSegmentScore.segment_id,
                order_by=[RoadSegmentScore.run_sequence.desc(), RoadSegmentScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    query = (
        select(
            RoadSegment,
            score_subq.c.hazard_density,
            score_subq.c.near_miss_density,
            score_subq.c.segment_score
        )
        .outerjoin(score_subq, (RoadSegment.segment_id == score_subq.c.segment_id) & (score_subq.c.rn == 1))
        .offset(offset)
        .limit(limit)
    )

    result = await db.execute(query)
    rows = result.all()

    items = []
    for seg, h_density, nm_density, seg_score in rows:
        cat = None
        if seg_score is not None:
            if seg_score >= 0.85:
                cat = "CRITICAL"
            elif seg_score >= 0.70:
                cat = "HIGH"
            elif seg_score >= 0.50:
                cat = "MODERATE"
            else:
                cat = "LOW"

        items.append(RoadSegmentResponse(
            segment_id=str(seg.segment_id),
            road_name=seg.road_name,
            length_km=seg.length_km,
            hazard_density=round(h_density, 4) if h_density is not None else 0.0,
            near_miss_density=round(nm_density, 4) if nm_density is not None else 0.0,
            segment_score=round(seg_score, 4) if seg_score is not None else None,
            risk_category=cat
        ))

    return items


@router.get("/{segment_id}", response_model=RoadSegmentResponse)
async def get_road_segment(
    segment_id: uuid.UUID,
    db: AsyncSession = Depends(get_db)
):
    """
    Get single road segment detail.
    """
    query = select(RoadSegment).where(RoadSegment.segment_id == segment_id)
    result = await db.execute(query)
    seg = result.scalar_one_or_none()

    if not seg:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Road segment {segment_id} not found."
        )

    score_q = (
        select(RoadSegmentScore)
        .where(RoadSegmentScore.segment_id == segment_id)
        .order_by(desc(RoadSegmentScore.run_sequence), desc(RoadSegmentScore.calculated_at))
        .limit(1)
    )
    score_res = await db.execute(score_q)
    latest_score = score_res.scalar_one_or_none()

    cat = None
    if latest_score and latest_score.segment_score is not None:
        s = latest_score.segment_score
        cat = "CRITICAL" if s >= 0.85 else ("HIGH" if s >= 0.70 else ("MODERATE" if s >= 0.50 else "LOW"))

    return RoadSegmentResponse(
        segment_id=str(seg.segment_id),
        road_name=seg.road_name,
        length_km=seg.length_km,
        hazard_density=round(latest_score.hazard_density, 4) if latest_score else 0.0,
        near_miss_density=round(latest_score.near_miss_density, 4) if latest_score else 0.0,
        segment_score=round(latest_score.segment_score, 4) if latest_score else None,
        risk_category=cat
    )
