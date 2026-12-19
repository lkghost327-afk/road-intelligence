/**
 * BuildX Road Scene Visualization Engine
 * Shared Canvas 2D/2.5D rendering primitives for all Judge Console tabs.
 * Enforces unified visual design:
 *  - Car A: Blue (#1D4ED8, stroke #60A5FA)
 *  - Car B: Purple/Violet (#7C3AED, stroke #C084FC)
 *  - Roadway: Asphalt (#111827), curbs (#374151), double yellow divider (#FACC15), dashed lines (#94A3B8)
 *  - Hazards: Pothole, Speed Breaker, Road Crack, Debris, Slippery Patch, Accident
 *  - Overlays: Lookahead corridor, V2V signal beam, ADAS bounding box, Junction radius
 */

export interface VehicleRenderOptions {
  id: 'a' | 'b';
  name?: string;
  speedKmh?: number;
  heading?: number; // Compass heading (90 = East / Right)
  brakeState?: 'NORMAL' | 'BRAKING' | 'EMERGENCY_STOP';
  showHeadlights?: boolean;
  showFovCone?: boolean;
  showLabel?: boolean;
  labelExtra?: string;
  scale?: number;
}

export interface HazardRenderOptions {
  type: string;
  detected?: boolean;
  severity?: number;
  label?: string;
  distanceM?: number;
}

/**
 * Draw asphalt roadway surface, grass verges, curbs, shoulder lines, and lane dividers.
 */
export function drawRoadSurface(
  ctx: CanvasRenderingContext2D,
  w: number,
  h: number,
  roadCenterY: number = h / 2,
  roadHeight: number = 130,
  dashOffset: number = 0
): void {
  const halfRoad = roadHeight / 2;
  const roadTop = roadCenterY - halfRoad;
  const roadBot = roadCenterY + halfRoad;

  // 1. Grass Verge (Dark Forest Green)
  ctx.fillStyle = '#064E3B';
  ctx.fillRect(0, 0, w, h);

  // Decorative trees/bushes along road edges
  const treeSpacing = 75;
  for (let x = (dashOffset % treeSpacing) - treeSpacing; x < w + treeSpacing; x += treeSpacing) {
    // Top verge trees
    ctx.fillStyle = '#065F46';
    ctx.beginPath();
    ctx.arc(x, roadTop - 28, 14, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = '#047857';
    ctx.beginPath();
    ctx.arc(x + 4, roadTop - 30, 10, 0, Math.PI * 2);
    ctx.fill();

    // Bottom verge trees
    ctx.fillStyle = '#065F46';
    ctx.beginPath();
    ctx.arc(x + 35, roadBot + 28, 14, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = '#047857';
    ctx.beginPath();
    ctx.arc(x + 39, roadBot + 30, 10, 0, Math.PI * 2);
    ctx.fill();
  }

  // 2. Concrete Curbs (Top & Bottom)
  const curbHeight = 6;
  ctx.fillStyle = '#374151';
  ctx.fillRect(0, roadTop - curbHeight, w, curbHeight);
  ctx.fillRect(0, roadBot, w, curbHeight);

  // 3. Asphalt Roadway
  ctx.fillStyle = '#111827';
  ctx.fillRect(0, roadTop, w, roadHeight);

  // Subtle asphalt texture overlay
  ctx.fillStyle = 'rgba(255, 255, 255, 0.015)';
  for (let i = 0; i < w; i += 20) {
    ctx.fillRect(i, roadTop, 10, roadHeight);
  }

  // 4. Solid White Shoulder Lines
  ctx.strokeStyle = '#F9FAFB';
  ctx.lineWidth = 2.5;
  ctx.beginPath();
  ctx.moveTo(0, roadTop + 3);
  ctx.lineTo(w, roadTop + 3);
  ctx.moveTo(0, roadBot - 3);
  ctx.lineTo(w, roadBot - 3);
  ctx.stroke();

  // 5. Double Solid Yellow Center Divider (at roadCenterY)
  ctx.strokeStyle = '#FACC15';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(0, roadCenterY - 2.5);
  ctx.lineTo(w, roadCenterY - 2.5);
  ctx.moveTo(0, roadCenterY + 2.5);
  ctx.lineTo(w, roadCenterY + 2.5);
  ctx.stroke();

  // 6. Dashed White Lane Dividers (Top Lane & Bottom Lane)
  ctx.strokeStyle = '#94A3B8';
  ctx.lineWidth = 1.8;
  ctx.setLineDash([16, 14]);
  ctx.lineDashOffset = -dashOffset;

  const topLaneY = roadTop + halfRoad / 2;
  const botLaneY = roadCenterY + halfRoad / 2;

  ctx.beginPath();
  ctx.moveTo(0, topLaneY);
  ctx.lineTo(w, topLaneY);
  ctx.moveTo(0, botLaneY);
  ctx.lineTo(w, botLaneY);
  ctx.stroke();
  ctx.setLineDash([]);
}

/**
 * Draw unified BuildX Vehicle (Car A blue, Car B purple)
 * Properly oriented: Heading 90° = Facing East / Right.
 */
export function drawVehicle(
  ctx: CanvasRenderingContext2D,
  screenX: number,
  screenY: number,
  opts: VehicleRenderOptions
): void {
  const isCarA = opts.id === 'a';
  const heading = opts.heading ?? 90;
  const isBraking = opts.brakeState === 'BRAKING' || opts.brakeState === 'EMERGENCY_STOP';
  const isEmergency = opts.brakeState === 'EMERGENCY_STOP';
  const bodyColor = isCarA ? '#1D4ED8' : '#7C3AED';
  const strokeColor = isCarA ? '#60A5FA' : '#C084FC';

  ctx.save();
  ctx.translate(screenX, screenY);
  // Heading 90° = Facing Right along the road
  ctx.rotate(((heading - 180) * Math.PI) / 180);

  // 1. Headlight / Forward Vision Beams
  if (opts.showHeadlights !== false) {
    ctx.fillStyle = isCarA ? 'rgba(147, 197, 253, 0.22)' : 'rgba(253, 224, 71, 0.22)';
    ctx.beginPath();
    ctx.moveTo(0, 12);
    ctx.lineTo(-28, 80);
    ctx.lineTo(28, 80);
    ctx.closePath();
    ctx.fill();

    // Headlight Lamp Bulbs
    ctx.fillStyle = isCarA ? '#93C5FD' : '#FEF08A';
    ctx.beginPath();
    ctx.arc(-7, 17, 2, 0, Math.PI * 2);
    ctx.arc(7, 17, 2, 0, Math.PI * 2);
    ctx.fill();
  }

  // 2. Camera FOV Cone (Car A Windshield Vision Cone)
  if (opts.showFovCone) {
    ctx.fillStyle = 'rgba(56, 189, 248, 0.15)';
    ctx.strokeStyle = 'rgba(56, 189, 248, 0.6)';
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.moveTo(0, 8);
    ctx.lineTo(-38, 110);
    ctx.lineTo(38, 110);
    ctx.closePath();
    ctx.fill();
    ctx.stroke();

    // Scanning radar line in cone
    ctx.strokeStyle = 'rgba(125, 211, 252, 0.8)';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(-22, 65);
    ctx.lineTo(22, 65);
    ctx.stroke();
  }

  // 3. Four Tires (Symmetrical at wx = +/-11, wy = +/-13)
  ctx.fillStyle = '#0F172A';
  ctx.strokeStyle = '#64748B';
  ctx.lineWidth = 1;
  [[-11, 13], [11, 13], [-11, -13], [11, -13]].forEach(([wx, wy]) => {
    ctx.fillRect(wx - 3, wy - 5, 6, 10);
    ctx.strokeRect(wx - 3, wy - 5, 6, 10);
  });

  // 4. Aerodynamic Vehicle Body
  ctx.fillStyle = bodyColor;
  ctx.strokeStyle = isEmergency ? '#EF4444' : strokeColor;
  ctx.lineWidth = isEmergency ? 2.5 : 2;
  ctx.beginPath();
  ctx.roundRect(-11, -19, 22, 38, 6);
  ctx.fill();
  ctx.stroke();

  // 5. Windshields (Front at y=3..12, Rear at y=-15..-8)
  ctx.fillStyle = '#93C5FD';
  ctx.fillRect(-8, 3, 16, 9);
  ctx.fillRect(-8, -15, 16, 7);

  // 6. Cabin Roof
  ctx.fillStyle = isCarA ? '#1E40AF' : '#6D28D9';
  ctx.fillRect(-8, -7, 16, 10);

  // 7. Taillights (Rear at y=-19)
  ctx.fillStyle = isBraking ? '#EF4444' : '#7F1D1D';
  if (isBraking) {
    ctx.shadowColor = '#EF4444';
    ctx.shadowBlur = 10;
  }
  ctx.beginPath();
  ctx.arc(-8, -19, isBraking ? 4.5 : 2.5, 0, Math.PI * 2);
  ctx.arc(8, -19, isBraking ? 4.5 : 2.5, 0, Math.PI * 2);
  ctx.fill();
  ctx.shadowBlur = 0;

  // 8. On-Device Camera Indicator Lens on Car A Windshield
  if (isCarA) {
    ctx.fillStyle = '#10B981';
    ctx.beginPath();
    ctx.arc(0, 7, 2, 0, Math.PI * 2);
    ctx.fill();
  }

  ctx.restore();

  // 9. Vehicle Identification & Telemetry Label Pill (Unrotated below car)
  if (opts.showLabel !== false) {
    ctx.save();
    const defaultName = isCarA ? 'Car A (Lead)' : 'Car B (Approaching)';
    const nameStr = opts.name ?? defaultName;
    const speedStr = opts.speedKmh !== undefined ? ` • ${opts.speedKmh.toFixed(0)} km/h` : '';
    const extraStr = opts.labelExtra ? ` • ${opts.labelExtra}` : '';
    const fullLabel = `${nameStr}${speedStr}${extraStr}`;

    ctx.font = 'bold 10px monospace';
    ctx.textAlign = 'center';
    const metrics = ctx.measureText(fullLabel);
    const boxW = metrics.width + 14;
    const boxH = 17;

    ctx.fillStyle = '#0F172A';
    ctx.strokeStyle = isEmergency ? '#EF4444' : strokeColor;
    ctx.lineWidth = 1.2;
    ctx.beginPath();
    ctx.roundRect(screenX - boxW / 2, screenY + 24, boxW, boxH, 4);
    ctx.fill();
    ctx.stroke();

    ctx.fillStyle = isCarA ? '#93C5FD' : '#E9D5FF';
    ctx.fillText(fullLabel, screenX, screenY + 36);
    ctx.restore();
  }
}

/**
 * Draw rich road hazards according to BuildX visual language.
 */
export function drawHazard(
  ctx: CanvasRenderingContext2D,
  screenX: number,
  screenY: number,
  opts: HazardRenderOptions
): void {
  ctx.save();
  ctx.translate(screenX, screenY);

  const isDet = opts.detected ?? false;
  const hType = opts.type.toUpperCase();

  switch (hType) {
    case 'POTHOLE': {
      // Dark asphalt crater depression with ragged rim
      ctx.fillStyle = '#030712';
      ctx.strokeStyle = isDet ? '#EF4444' : '#F97316';
      ctx.lineWidth = isDet ? 2.5 : 2;
      ctx.beginPath();
      ctx.ellipse(0, 0, 16, 10, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();

      // Inner depth shadow
      ctx.fillStyle = '#000000';
      ctx.beginPath();
      ctx.ellipse(-2, -1, 10, 6, 0, 0, Math.PI * 2);
      ctx.fill();

      // Warning Label
      ctx.fillStyle = '#F97316';
      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('🕳️ POTHOLE', 0, -15);
      break;
    }

    case 'SPEED_BREAKER':
    case 'SPEED_HUMP': {
      // Raised yellow-and-black diagonal chevron hazard bars
      ctx.fillStyle = '#000000';
      ctx.strokeStyle = isDet ? '#EF4444' : '#FACC15';
      ctx.lineWidth = 2;
      ctx.fillRect(-22, -8, 44, 16);
      ctx.strokeRect(-22, -8, 44, 16);

      // Yellow Chevrons
      ctx.fillStyle = '#FACC15';
      for (let s = -18; s < 22; s += 9) {
        ctx.beginPath();
        ctx.moveTo(s, -8);
        ctx.lineTo(s + 6, 8);
        ctx.lineTo(s + 9, 8);
        ctx.lineTo(s + 3, -8);
        ctx.fill();
      }

      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('⚠️ SPEED HUMP', 0, -13);
      break;
    }

    case 'ROAD_CRACK':
    case 'CRACK':
    case 'ALLIGATOR_CRACK': {
      // Branching fracture cracks across asphalt
      ctx.strokeStyle = isDet ? '#EF4444' : '#FB923C';
      ctx.lineWidth = 2.5;
      ctx.beginPath();
      ctx.moveTo(-18, -6);
      ctx.lineTo(-8, -2);
      ctx.lineTo(0, 5);
      ctx.lineTo(12, -1);
      ctx.lineTo(18, 4);
      ctx.moveTo(-8, -2);
      ctx.lineTo(-4, -8);
      ctx.moveTo(0, 5);
      ctx.lineTo(4, 9);
      ctx.stroke();

      ctx.fillStyle = '#FB923C';
      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('⚡ CRACK', 0, -14);
      break;
    }

    case 'DEBRIS': {
      // Jagged road debris chunks
      ctx.fillStyle = '#94A3B8';
      ctx.strokeStyle = isDet ? '#EF4444' : '#F59E0B';
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(-10, -5);
      ctx.lineTo(-2, -9);
      ctx.lineTo(6, -4);
      ctx.lineTo(10, 3);
      ctx.lineTo(2, 8);
      ctx.lineTo(-8, 5);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();

      ctx.fillStyle = '#F59E0B';
      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('📦 DEBRIS', 0, -14);
      break;
    }

    case 'SLIPPERY_PATCH':
    case 'WET_PATCH': {
      // Wet reflective road slick
      ctx.fillStyle = 'rgba(6, 182, 212, 0.4)';
      ctx.strokeStyle = isDet ? '#EF4444' : '#06B6D4';
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.ellipse(0, 0, 24, 12, 0.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();

      ctx.fillStyle = '#22D3EE';
      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('💧 SLIPPERY ROAD', 0, -15);
      break;
    }

    case 'ACCIDENT': {
      // Flashing accident hazard
      ctx.fillStyle = '#7F1D1D';
      ctx.strokeStyle = '#EF4444';
      ctx.lineWidth = 2;
      ctx.fillRect(-18, -9, 36, 18);
      ctx.strokeRect(-18, -9, 36, 18);

      ctx.fillStyle = '#EF4444';
      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('🚨 ACCIDENT', 0, -15);
      break;
    }

    default: {
      ctx.fillStyle = '#D97706';
      ctx.beginPath();
      ctx.arc(0, 0, 11, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#FDE047';
      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(`⚠️ ${hType}`, 0, -14);
      break;
    }
  }

  // Optional distance badge
  if (opts.distanceM !== undefined) {
    ctx.fillStyle = '#0F172A';
    ctx.strokeStyle = '#64748B';
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.roundRect(-24, 13, 48, 15, 3);
    ctx.fill();
    ctx.stroke();
    ctx.fillStyle = '#38BDF8';
    ctx.font = 'bold 9px monospace';
    ctx.textAlign = 'center';
    ctx.fillText(`${opts.distanceM.toFixed(0)}m ahead`, 0, 24);
  }

  ctx.restore();
}

/**
 * Draw forward Ahead Warning Corridor trapezoid with distance grids.
 */
export function drawAheadCorridor(
  ctx: CanvasRenderingContext2D,
  startX: number,
  startY: number,
  lengthPx: number,
  halfWidthPx: number,
  risk: 'NORMAL' | 'CAUTION' | 'HIGH_RISK' | 'CRITICAL' | 'AVERTED' = 'NORMAL'
): void {
  const color =
    risk === 'CRITICAL'
      ? 'rgba(239, 68, 68, 0.22)'
      : risk === 'HIGH_RISK'
      ? 'rgba(249, 115, 22, 0.2)'
      : risk === 'CAUTION'
      ? 'rgba(250, 204, 21, 0.18)'
      : 'rgba(59, 130, 246, 0.16)';

  const stroke =
    risk === 'CRITICAL' ? '#EF4444' : risk === 'HIGH_RISK' ? '#F97316' : risk === 'CAUTION' ? '#FACC15' : '#60A5FA';

  ctx.save();
  ctx.fillStyle = color;
  ctx.strokeStyle = stroke;
  ctx.lineWidth = 1.8;

  // Trapezoid expanding with distance
  ctx.beginPath();
  ctx.moveTo(startX, startY - halfWidthPx);
  ctx.lineTo(startX, startY + halfWidthPx);
  ctx.lineTo(startX + lengthPx, startY + halfWidthPx * 1.5);
  ctx.lineTo(startX + lengthPx, startY - halfWidthPx * 1.5);
  ctx.closePath();
  ctx.fill();
  ctx.stroke();

  // Distance Grid Lines inside corridor
  ctx.strokeStyle = stroke;
  ctx.lineWidth = 1;
  ctx.setLineDash([4, 4]);

  [0.25, 0.5, 0.75].forEach((pct) => {
    const gx = startX + lengthPx * pct;
    const gh = halfWidthPx * (1 + 0.5 * pct);
    ctx.beginPath();
    ctx.moveTo(gx, startY - gh);
    ctx.lineTo(gx, startY + gh);
    ctx.stroke();
  });

  ctx.setLineDash([]);
  ctx.restore();
}

/**
 * Draw animated direct V2V signal beam between Car A and Car B.
 */
export function drawV2vSignalBeam(
  ctx: CanvasRenderingContext2D,
  fromX: number,
  fromY: number,
  toX: number,
  toY: number,
  packetProgress: number, // 0.0 to 1.0
  isAckReturn: boolean = false,
  packetLabel: string = 'V2V HAZARD PKT (517B)'
): void {
  ctx.save();

  const beamColor = isAckReturn ? '#10B981' : '#38BDF8';
  const pulseColor = isAckReturn ? 'rgba(16, 185, 129, 0.3)' : 'rgba(56, 189, 248, 0.3)';

  // 1. Radio Wave Connecting Line
  ctx.strokeStyle = beamColor;
  ctx.lineWidth = 2.5;
  ctx.setLineDash([8, 6]);
  ctx.beginPath();
  ctx.moveTo(fromX, fromY);
  ctx.lineTo(toX, toY);
  ctx.stroke();
  ctx.setLineDash([]);

  // 2. Concentric Radio Arcs at Sender
  for (let r = 10; r <= 30; r += 10) {
    ctx.strokeStyle = pulseColor;
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.arc(fromX, fromY, r, 0, Math.PI * 2);
    ctx.stroke();
  }

  // 3. In-Flight Moving Packet
  const pktX = fromX + (toX - fromX) * packetProgress;
  const pktY = fromY + (toY - fromY) * packetProgress;

  // Glowing packet pill
  ctx.fillStyle = '#0F172A';
  ctx.strokeStyle = beamColor;
  ctx.lineWidth = 2;
  ctx.shadowColor = beamColor;
  ctx.shadowBlur = 12;

  ctx.beginPath();
  ctx.roundRect(pktX - 55, pktY - 11, 110, 22, 6);
  ctx.fill();
  ctx.stroke();
  ctx.shadowBlur = 0;

  // Packet Text
  ctx.fillStyle = beamColor;
  ctx.font = 'bold 9px monospace';
  ctx.textAlign = 'center';
  ctx.fillText(packetLabel, pktX, pktY + 3.5);

  ctx.restore();
}

/**
 * Draw ADAS Camera AI Bounding Box with tracking and confidence tags.
 */
export function drawCameraBoundingBox(
  ctx: CanvasRenderingContext2D,
  centerX: number,
  centerY: number,
  width: number,
  height: number,
  label: string,
  confidence: number,
  trackingId: string,
  isConfirmed: boolean = true
): void {
  const halfW = width / 2;
  const halfH = height / 2;
  const left = centerX - halfW;
  const top = centerY - halfH;

  const boxColor = isConfirmed ? '#10B981' : '#F59E0B';

  ctx.save();
  ctx.strokeStyle = boxColor;
  ctx.lineWidth = 2;

  // Corner Bracket Style ADAS Box
  const cornerLen = 8;
  // Top-Left
  ctx.beginPath();
  ctx.moveTo(left, top + cornerLen);
  ctx.lineTo(left, top);
  ctx.lineTo(left + cornerLen, top);
  // Top-Right
  ctx.moveTo(left + width - cornerLen, top);
  ctx.lineTo(left + width, top);
  ctx.lineTo(left + width, top + cornerLen);
  // Bottom-Left
  ctx.moveTo(left, top + height - cornerLen);
  ctx.lineTo(left, top + height);
  ctx.lineTo(left + cornerLen, top + height);
  // Bottom-Right
  ctx.moveTo(left + width - cornerLen, top + height);
  ctx.lineTo(left + width, top + height);
  ctx.lineTo(left + width, top + height - cornerLen);
  ctx.stroke();

  // Center Reticle
  ctx.strokeStyle = 'rgba(255, 255, 255, 0.4)';
  ctx.lineWidth = 1;
  ctx.beginPath();
  ctx.moveTo(centerX - 4, centerY);
  ctx.lineTo(centerX + 4, centerY);
  ctx.moveTo(centerX, centerY - 4);
  ctx.lineTo(centerX, centerY + 4);
  ctx.stroke();

  // Header Tag
  const tagText = `${label} ${(confidence * 100).toFixed(0)}% [${trackingId}]`;
  ctx.font = 'bold 9px monospace';
  const tagWidth = ctx.measureText(tagText).width + 8;

  ctx.fillStyle = boxColor;
  ctx.fillRect(left, top - 15, tagWidth, 15);
  ctx.fillStyle = '#0F172A';
  ctx.fillText(tagText, left + 4, top - 4);

  ctx.restore();
}
