import React, { useRef, useEffect, useState, useCallback } from 'react';
import { Play, Pause, RotateCcw, ShieldAlert, Activity, Clock } from 'lucide-react';


export interface HazardItem {
  id: string;
  type: string;
  x: number; // meters along road
  y: number; // meters lateral
  severity: number;
  creator: string;
  detectedByA?: boolean;
}

export interface SimCarState {
  id: string;
  name: string;
  role: 'LEAD' | 'APPROACHING';
  type: 'coupe' | 'sedan';
  x: number;
  y: number;
  heading: number; // degrees
  speed: number;   // m/s
  accel: number;   // m/s^2
  brakeState: 'NORMAL' | 'BRAKING' | 'EMERGENCY_STOP';
}

export type CollisionRisk = 'NORMAL' | 'CAUTION' | 'HIGH_RISK' | 'CRITICAL' | 'AVERTED';

interface TwoCarRoadSimulatorProps {
  isTabActive?: boolean;
  onTelemetryUpdate?: (telemetry: {
    clockSec: number;
    carASpeedKmh: number;
    carBSpeedKmh: number;
    gapMeters: number;
    closingSpeedKmh: number;
    ttcSeconds: number | null;
    riskLevel: CollisionRisk;
    isPlaying: boolean;
  }) => void;
}

export const TwoCarRoadSimulator: React.FC<TwoCarRoadSimulatorProps> = ({
  isTabActive = true,
  onTelemetryUpdate,
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  // Play / Pause State (Auto-starts playing on initial load)
  const [isPlaying, setIsPlaying] = useState<boolean>(true);
  const isPlayingRef = useRef<boolean>(true);
  useEffect(() => {
    isPlayingRef.current = isPlaying;
  }, [isPlaying]);

  const [simClock, setSimClock] = useState<number>(0);
  const [speedMultiplier, setSpeedMultiplier] = useState<number>(1.0);
  const speedMultiplierRef = useRef<number>(1.0);
  useEffect(() => {
    speedMultiplierRef.current = speedMultiplier;
  }, [speedMultiplier]);

  // Telemetry Display State
  const [gapMeters, setGapMeters] = useState<number>(50.0);
  const [closingSpeedKmh, setClosingSpeedKmh] = useState<number>(10.0);
  const [ttcSeconds, setTtcSeconds] = useState<number | null>(18.0);
  const [currentRisk, setCurrentRisk] = useState<CollisionRisk>('NORMAL');
  const [v2vAlertBanner, setV2vAlertBanner] = useState<{
    hazardType: string;
    distance: number;
    ttc: number;
    message: string;
  } | null>(null);

  // Event Log Feed
  const [simTimeline, setSimTimeline] = useState<string[]>([
    '[T=0.0s] Autonomous safety simulation initialized: Car A (Lead) & Car B (Approaching)',
    '[T=0.0s] Forward lookahead corridor active (100m range, 14m lane width)',
    '[T=0.0s] BLE GATT direct peer link ready (MTU: 517 bytes)',
  ]);

  const addTimelineEvent = useCallback((event: string) => {
    setSimTimeline((prev) => [event, ...prev.slice(0, 24)]);
  }, []);

  // Persistent vehicles ref (avoids state resets during tab switches)
  const carsRef = useRef<{ a: SimCarState; b: SimCarState }>({
    a: {
      id: 'CAR_A',
      name: 'Car A (Lead Vehicle)',
      role: 'LEAD',
      type: 'coupe',
      x: 75,
      y: 4,
      heading: 90,
      speed: 12.5, // ~45 km/h
      accel: 0,
      brakeState: 'NORMAL',
    },
    b: {
      id: 'CAR_B',
      name: 'Car B (Approaching)',
      role: 'APPROACHING',
      type: 'sedan',
      x: 22,
      y: 4,
      heading: 90,
      speed: 15.3, // ~55 km/h (closing)
      accel: 0,
      brakeState: 'NORMAL',
    },
  });

  // Simulation Clock Ref
  const clockRef = useRef<number>(0);
  const lastBrakeActionRef = useRef<boolean>(false);
  const scenarioCycleRef = useRef<number>(0);

  // Pre-configured Dynamic Hazards along autonomous route
  const hazardsRef = useRef<HazardItem[]>([
    { id: 'h_pothole_1', type: 'POTHOLE', x: 145, y: 4, severity: 0.92, creator: 'PRECONFIG' },
    { id: 'h_breaker_1', type: 'SPEED_BREAKER', x: 235, y: 4, severity: 0.85, creator: 'PRECONFIG' },
    { id: 'h_crack_1', type: 'ROAD_CRACK', x: 330, y: 3.8, severity: 0.70, creator: 'PRECONFIG' },
    { id: 'h_debris_1', type: 'DEBRIS', x: 425, y: 4.5, severity: 0.78, creator: 'PRECONFIG' },
    { id: 'h_accident_1', type: 'ACCIDENT', x: 530, y: 4, severity: 0.98, creator: 'PRECONFIG' },
  ]);

  // Toggle Play / Pause Function
  const togglePlayPause = useCallback(() => {
    setIsPlaying((prev) => {
      const next = !prev;
      isPlayingRef.current = next;
      addTimelineEvent(`[T=${clockRef.current.toFixed(1)}s] Simulation ${next ? 'RESUMED' : 'PAUSED'}`);
      return next;
    });
  }, [addTimelineEvent]);

  // Reset Scenario to Start
  const handleReset = useCallback(() => {
    clockRef.current = 0;
    setSimClock(0);
    lastBrakeActionRef.current = false;
    scenarioCycleRef.current = 0;
    carsRef.current.a.x = 75;
    carsRef.current.a.y = 4;
    carsRef.current.a.speed = 12.5;
    carsRef.current.a.accel = 0;
    carsRef.current.a.brakeState = 'NORMAL';

    carsRef.current.b.x = 22;
    carsRef.current.b.y = 4;
    carsRef.current.b.speed = 15.3;
    carsRef.current.b.accel = 0;
    carsRef.current.b.brakeState = 'NORMAL';

    hazardsRef.current.forEach((h) => {
      h.detectedByA = false;
    });

    setV2vAlertBanner(null);
    setCurrentRisk('NORMAL');
    setGapMeters(53.0);
    setClosingSpeedKmh(10.1);
    setTtcSeconds(18.9);
    addTimelineEvent('[T=0.0s] Scenario reset to initial starting coordinates');
  }, [addTimelineEvent]);

  // Spacebar Keyboard Listener
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      // 1. Ignore holding spacebar key repeats
      if (e.repeat) return;

      // 2. Check if spacebar was pressed
      if (e.code === 'Space' || e.key === ' ') {
        // 3. Do not intercept when user is typing in form inputs or textareas
        const target = e.target as HTMLElement | null;
        if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) {
          return;
        }

        // 4. Only control simulation when Simulation tab is active
        if (!isTabActive) return;

        // 5. Prevent page from scrolling down
        e.preventDefault();

        // 6. Toggle play / pause
        togglePlayPause();
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isTabActive, togglePlayPause]);

  // Autonomous Physics & Animation Loop (Fixed Timestep 50Hz)
  useEffect(() => {
    let animId: number;
    let lastPerfTime = performance.now();
    let accumulatedTime = 0;
    const FIXED_DT = 0.02; // 50 updates per second

    const render = (currentPerfTime: number) => {
      const frameDelta = (currentPerfTime - lastPerfTime) / 1000;
      lastPerfTime = currentPerfTime;

      // If paused, keep lastPerfTime updated so resuming does NOT cause a physics time jump
      if (!isPlayingRef.current) {
        animId = requestAnimationFrame(render);
        return;
      }

      accumulatedTime += Math.min(frameDelta, 0.1) * speedMultiplierRef.current;

      while (accumulatedTime >= FIXED_DT) {
        accumulatedTime -= FIXED_DT;
        clockRef.current += FIXED_DT;

        const carA = carsRef.current.a;
        const carB = carsRef.current.b;

        // --- 1. Autonomous Navigation Physics for Car A (Lead) ---
        // Normal cruising at 12.5 m/s (~45 km/h)
        const targetSpeedA = 12.5;

        // Check ahead hazards in Car A's forward sensor cone (38m)
        let primaryHazardForA: HazardItem | null = null;
        for (const h of hazardsRef.current) {
          const distA = h.x - carA.x;
          if (distA > 0 && distA <= 38.0 && Math.abs(h.y - carA.y) < 3.0) {
            primaryHazardForA = h;
            break;
          }
        }

        if (primaryHazardForA) {
          if (!primaryHazardForA.detectedByA) {
            primaryHazardForA.detectedByA = true;
            addTimelineEvent(
              `[T=${clockRef.current.toFixed(1)}s] 📷 Car A Camera AI detected ${primaryHazardForA.type} (Sev: ${(primaryHazardForA.severity * 100).toFixed(0)}%, Dist: ${(primaryHazardForA.x - carA.x).toFixed(1)}m)`
            );
            addTimelineEvent(
              `[T=${clockRef.current.toFixed(1)}s] 📡 Car A broadcasting V2V Alert Packet (BLE GATT, MTU 517)`
            );
          }

          // Slow down for severe hazard
          if (primaryHazardForA.type === 'POTHOLE' || primaryHazardForA.type === 'ACCIDENT') {
            carA.accel = -5.5;
            carA.brakeState = 'BRAKING';
          } else {
            carA.accel = -2.5;
            carA.brakeState = 'BRAKING';
          }
        } else {
          // Cruise back to nominal
          carA.brakeState = 'NORMAL';
          if (carA.speed < targetSpeedA) carA.accel = 2.0;
          else carA.accel = 0.0;
        }

        carA.speed = Math.max(3.0, Math.min(16.0, carA.speed + carA.accel * FIXED_DT));
        carA.x += carA.speed * FIXED_DT;

        // --- 2. Autonomous Navigation Physics for Car B (Approaching) ---
        const distGap = carA.x - carB.x;
        const closeSpeed = carB.speed - carA.speed;
        const ttc = closeSpeed > 0.3 ? distGap / closeSpeed : null;

        // Evaluate Risk Level
        let risk: CollisionRisk = 'NORMAL';
        if (ttc !== null) {
          if (ttc < 2.5 && distGap < 25.0) risk = 'CRITICAL';
          else if (ttc < 4.2 && distGap < 40.0) risk = 'HIGH_RISK';
          else if (ttc < 6.5) risk = 'CAUTION';
        }

        // Automated Collision Mitigation Braking on Car B
        if (risk === 'CRITICAL' || risk === 'HIGH_RISK') {
          carB.brakeState = 'EMERGENCY_STOP';
          carB.accel = -6.5; // Decelerate hard to avert rear-end crash

          if (!lastBrakeActionRef.current) {
            lastBrakeActionRef.current = true;
            addTimelineEvent(
              `[T=${clockRef.current.toFixed(1)}s] 🚨 Car B BuildX Ahead Warning Triggered! Applied automated collision braking (-6.5 m/s²)`
            );
          }
        } else if (distGap < 28.0 && carB.speed > carA.speed) {
          carB.brakeState = 'BRAKING';
          carB.accel = -3.5;
        } else {
          carB.brakeState = 'NORMAL';
          // Nominal cruising target ~15.2 m/s
          const targetSpeedB = 15.2;
          if (carB.speed < targetSpeedB && distGap > 35.0) carB.accel = 1.8;
          else carB.accel = 0.0;
        }

        carB.speed = Math.max(2.0, Math.min(18.0, carB.speed + carB.accel * FIXED_DT));
        carB.x += carB.speed * FIXED_DT;

        // Risk Averted Check
        if (lastBrakeActionRef.current && closeSpeed <= 0.5 && distGap > 22.0) {
          risk = 'AVERTED';
        }

        // Loop scenario seamlessly at route end (650m)
        if (carB.x > 620) {
          carA.x = 75;
          carB.x = 22;
          carA.speed = 12.5;
          carB.speed = 15.3;
          lastBrakeActionRef.current = false;
          scenarioCycleRef.current += 1;
          hazardsRef.current.forEach((h) => (h.detectedByA = false));
          addTimelineEvent(`[T=${clockRef.current.toFixed(1)}s] Completed route cycle #${scenarioCycleRef.current} — looping autonomous path`);
        }

        // Active Warning Banner Evaluation for Car B
        if (primaryHazardForA && distGap < 90.0) {
          setV2vAlertBanner({
            hazardType: primaryHazardForA.type,
            distance: Math.round(primaryHazardForA.x - carB.x),
            ttc: parseFloat((ttc || 9.9).toFixed(1)),
            message: `V2V Broadcast from Lead Car A: ${primaryHazardForA.type} ahead!`,
          });
        } else if (risk === 'CRITICAL' || risk === 'HIGH_RISK') {
          setV2vAlertBanner({
            hazardType: 'COLLISION_RISK',
            distance: Math.round(distGap),
            ttc: parseFloat((ttc || 1.8).toFixed(1)),
            message: `CRITICAL GAP CLOSING: ${distGap.toFixed(1)}m | TTC: ${(ttc || 1.8).toFixed(1)}s!`,
          });
        } else {
          setV2vAlertBanner(null);
        }

        // Update Component State
        setSimClock(clockRef.current);
        setGapMeters(parseFloat(distGap.toFixed(1)));
        setClosingSpeedKmh(parseFloat((closeSpeed * 3.6).toFixed(1)));
        setTtcSeconds(ttc ? parseFloat(ttc.toFixed(1)) : null);
        setCurrentRisk(risk);

        if (onTelemetryUpdate) {
          onTelemetryUpdate({
            clockSec: clockRef.current,
            carASpeedKmh: parseFloat((carA.speed * 3.6).toFixed(1)),
            carBSpeedKmh: parseFloat((carB.speed * 3.6).toFixed(1)),
            gapMeters: parseFloat(distGap.toFixed(1)),
            closingSpeedKmh: parseFloat((closeSpeed * 3.6).toFixed(1)),
            ttcSeconds: ttc ? parseFloat(ttc.toFixed(1)) : null,
            riskLevel: risk,
            isPlaying: isPlayingRef.current,
          });
        }
      }

      // --- 3. Render Canvas Graphics ---
      const canvas = canvasRef.current;
      if (canvas) {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const w = canvas.width;
          const h = canvas.height;
          const carA = carsRef.current.a;
          const carB = carsRef.current.b;

          // Camera focused on midpoint between vehicles
          const camX = (carA.x + carB.x) / 2;
          const camY = (carA.y + carB.y) / 2;
          const scale = 5.2;

          const toScreen = (x: number, y: number) => ({
            sx: w / 2 + (x - camX) * scale,
            sy: h / 2 - (y - camY) * scale,
          });

          // Grass Verge
          ctx.fillStyle = '#064E3B';
          ctx.fillRect(0, 0, w, h);

          // Asphalt Roadway (-12m to +12m)
          const roadTop = toScreen(camX, 12).sy;
          const roadBot = toScreen(camX, -12).sy;
          ctx.fillStyle = '#111827';
          ctx.fillRect(0, roadTop, w, roadBot - roadTop);

          // Curbs
          const curbTop = toScreen(camX, 13.5).sy;
          const curbBot = toScreen(camX, -13.5).sy;
          ctx.fillStyle = '#374151';
          ctx.fillRect(0, curbTop, w, roadTop - curbTop);
          ctx.fillRect(0, roadBot, w, curbBot - roadBot);

          // Solid White Shoulder Lines
          ctx.strokeStyle = '#F9FAFB';
          ctx.lineWidth = 3;
          ctx.beginPath();
          ctx.moveTo(0, roadTop);
          ctx.lineTo(w, roadTop);
          ctx.moveTo(0, roadBot);
          ctx.lineTo(w, roadBot);
          ctx.stroke();

          // Double Yellow Center Divider (at y=0)
          const cy1 = toScreen(camX, 0.35).sy;
          const cy2 = toScreen(camX, -0.35).sy;
          ctx.strokeStyle = '#FACC15';
          ctx.lineWidth = 2.5;
          ctx.beginPath();
          ctx.moveTo(0, cy1);
          ctx.lineTo(w, cy1);
          ctx.moveTo(0, cy2);
          ctx.lineTo(w, cy2);
          ctx.stroke();

          // Dashed White Lane Markings (at y=6 and y=-6)
          ctx.strokeStyle = '#9CA3AF';
          ctx.lineWidth = 2;
          ctx.setLineDash([16, 14]);
          const l1 = toScreen(camX, 6).sy;
          const l2 = toScreen(camX, -6).sy;
          ctx.beginPath();
          ctx.moveTo(0, l1);
          ctx.lineTo(w, l1);
          ctx.moveTo(0, l2);
          ctx.lineTo(w, l2);
          ctx.stroke();
          ctx.setLineDash([]);

          // Roadside Trees / Mile Markers
          const minBlock = Math.floor((camX - w / scale / 2) / 45) - 1;
          const maxBlock = Math.floor((camX + w / scale / 2) / 45) + 1;
          for (let b = minBlock; b <= maxBlock; b++) {
            const bx = b * 45;
            const t1 = toScreen(bx, 18);
            ctx.fillStyle = '#14532D';
            ctx.beginPath();
            ctx.arc(t1.sx, t1.sy, 16, 0, Math.PI * 2);
            ctx.fill();

            const t2 = toScreen(bx + 20, -18);
            ctx.fillStyle = '#166534';
            ctx.beginPath();
            ctx.arc(t2.sx, t2.sy, 15, 0, Math.PI * 2);
            ctx.fill();
          }

          // Forward Lookahead Corridor (Car A & Car B)
          // Car B Forward Safety Envelope
          const bScr = toScreen(carB.x, carB.y);
          const lookaheadPx = 90 * scale;
          const hwPx = 6.5 * scale;
          ctx.save();
          const corridorColor =
            currentRisk === 'CRITICAL'
              ? 'rgba(239, 68, 68, 0.25)'
              : currentRisk === 'HIGH_RISK'
              ? 'rgba(249, 115, 22, 0.22)'
              : 'rgba(59, 130, 246, 0.18)';
          ctx.fillStyle = corridorColor;
          ctx.strokeStyle = currentRisk === 'CRITICAL' ? '#EF4444' : '#60A5FA';
          ctx.lineWidth = 2;
          ctx.beginPath();
          ctx.moveTo(bScr.sx, bScr.sy - hwPx);
          ctx.lineTo(bScr.sx, bScr.sy + hwPx);
          ctx.lineTo(bScr.sx + lookaheadPx, bScr.sy + hwPx * 1.4);
          ctx.lineTo(bScr.sx + lookaheadPx, bScr.sy - hwPx * 1.4);
          ctx.closePath();
          ctx.fill();
          ctx.stroke();
          ctx.restore();

          // Inter-Vehicle Distance Link Line
          const aScr = toScreen(carA.x, carA.y);
          ctx.save();
          const linkColor =
            currentRisk === 'CRITICAL'
              ? '#EF4444'
              : currentRisk === 'HIGH_RISK'
              ? '#F97316'
              : currentRisk === 'CAUTION'
              ? '#FACC15'
              : '#10B981';
          ctx.strokeStyle = linkColor;
          ctx.lineWidth = currentRisk === 'CRITICAL' ? 4 : 2.5;
          ctx.setLineDash([8, 6]);
          ctx.beginPath();
          ctx.moveTo(bScr.sx, bScr.sy);
          ctx.lineTo(aScr.sx, aScr.sy);
          ctx.stroke();
          ctx.setLineDash([]);

          // Inter-vehicle Gap Badge
          const midX = (bScr.sx + aScr.sx) / 2;
          const midY = (bScr.sy + aScr.sy) / 2;
          ctx.fillStyle = '#0F172A';
          ctx.strokeStyle = linkColor;
          ctx.lineWidth = 1.5;
          ctx.beginPath();
          ctx.roundRect(midX - 44, midY - 26, 88, 20, 6);
          ctx.fill();
          ctx.stroke();
          ctx.fillStyle = linkColor;
          ctx.font = 'bold 10px monospace';
          ctx.textAlign = 'center';
          ctx.fillText(`GAP: ${gapMeters.toFixed(1)}m`, midX, midY - 12);
          ctx.restore();

          // Render Road Hazards
          hazardsRef.current.forEach((hz) => {
            const p = toScreen(hz.x, hz.y);
            ctx.save();
            ctx.translate(p.sx, p.sy);

            if (hz.type === 'POTHOLE') {
              ctx.fillStyle = '#030712';
              ctx.strokeStyle = hz.detectedByA ? '#EF4444' : '#64748B';
              ctx.lineWidth = 2.5;
              ctx.beginPath();
              ctx.ellipse(0, 0, 16, 10, 0, 0, Math.PI * 2);
              ctx.fill();
              ctx.stroke();
              ctx.fillStyle = '#F97316';
              ctx.font = 'bold 10px sans-serif';
              ctx.textAlign = 'center';
              ctx.fillText('🕳️ POTHOLE', 0, -14);
            } else if (hz.type === 'SPEED_BREAKER') {
              ctx.fillStyle = '#000000';
              ctx.strokeStyle = '#FACC15';
              ctx.lineWidth = 2;
              ctx.fillRect(-22, -8, 44, 16);
              ctx.strokeRect(-22, -8, 44, 16);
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
              ctx.fillText('⚠️ SPEED HUMP', 0, -12);
            } else if (hz.type === 'ROAD_CRACK') {
              ctx.strokeStyle = '#020617';
              ctx.lineWidth = 3;
              ctx.beginPath();
              ctx.moveTo(-16, -6);
              ctx.lineTo(-6, -2);
              ctx.lineTo(2, 6);
              ctx.lineTo(14, -2);
              ctx.stroke();
              ctx.fillStyle = '#FB923C';
              ctx.font = 'bold 10px sans-serif';
              ctx.textAlign = 'center';
              ctx.fillText('⚡ CRACK', 0, -14);
            } else if (hz.type === 'ACCIDENT') {
              ctx.fillStyle = '#7F1D1D';
              ctx.fillRect(-15, -7, 30, 14);
              ctx.fillStyle = '#EF4444';
              ctx.font = 'bold 10px sans-serif';
              ctx.textAlign = 'center';
              ctx.fillText('🚨 ACCIDENT', 0, -16);
            } else {
              ctx.fillStyle = '#D97706';
              ctx.beginPath();
              ctx.arc(0, 0, 11, 0, Math.PI * 2);
              ctx.fill();
              ctx.fillStyle = '#FDE047';
              ctx.font = 'bold 10px sans-serif';
              ctx.textAlign = 'center';
              ctx.fillText(`⚠️ ${hz.type}`, 0, -14);
            }
            ctx.restore();
          });

          // Render Vehicles (Car A & Car B)
          (['b', 'a'] as const).forEach((key) => {
            const car = carsRef.current[key];
            const p = toScreen(car.x, car.y);
            const isCarA = key === 'a';

            ctx.save();
            ctx.translate(p.sx, p.sy);
            ctx.rotate(((car.heading - 180) * Math.PI) / 180);

            // Headlight Beams (Forward in direction of travel)
            ctx.fillStyle = isCarA ? 'rgba(147, 197, 253, 0.25)' : 'rgba(253, 224, 71, 0.25)';
            ctx.beginPath();
            ctx.moveTo(0, 12);
            ctx.lineTo(-28, 80);
            ctx.lineTo(28, 80);
            ctx.closePath();
            ctx.fill();

            // Headlight Lamps (Front)
            ctx.fillStyle = isCarA ? '#93C5FD' : '#FEF08A';
            ctx.beginPath();
            ctx.arc(-7, 17, 2, 0, Math.PI * 2);
            ctx.arc(7, 17, 2, 0, Math.PI * 2);
            ctx.fill();

            // Tires
            ctx.fillStyle = '#0F172A';
            ctx.strokeStyle = '#94A3B8';
            ctx.lineWidth = 1;
            [[-11, 13], [11, 13], [-11, -13], [11, -13]].forEach(([wx, wy]) => {
              ctx.fillRect(wx - 3, wy - 5, 6, 10);
              ctx.strokeRect(wx - 3, wy - 5, 6, 10);
            });

            // Car Body
            const bodyColor = isCarA ? '#1D4ED8' : '#7C3AED'; // Blue for A, Purple for B
            const strokeColor = isCarA ? '#60A5FA' : '#C084FC';
            ctx.fillStyle = bodyColor;
            ctx.strokeStyle = strokeColor;
            ctx.lineWidth = 2;
            ctx.beginPath();
            ctx.roundRect(-11, -19, 22, 38, 6);
            ctx.fill();
            ctx.stroke();

            // Windshields
            ctx.fillStyle = '#93C5FD';
            ctx.fillRect(-8, 3, 16, 9);
            ctx.fillRect(-8, -15, 16, 7);

            // Roof
            ctx.fillStyle = isCarA ? '#1E40AF' : '#6D28D9';
            ctx.fillRect(-8, -7, 16, 10);

            // Taillights
            const isBraking = car.brakeState !== 'NORMAL';
            ctx.fillStyle = isBraking ? '#EF4444' : '#7F1D1D';
            ctx.beginPath();
            ctx.arc(-8, -19, isBraking ? 4.5 : 2.5, 0, Math.PI * 2);
            ctx.arc(8, -19, isBraking ? 4.5 : 2.5, 0, Math.PI * 2);
            ctx.fill();

            ctx.restore();

            // Vehicle Label Pill
            ctx.save();
            ctx.fillStyle = '#0F172A';
            ctx.strokeStyle = strokeColor;
            ctx.lineWidth = 1.5;
            const lbl = `${car.name}: ${(car.speed * 3.6).toFixed(0)} km/h`;
            ctx.font = 'bold 11px sans-serif';
            ctx.textAlign = 'center';
            const textMetrics = ctx.measureText(lbl);
            ctx.roundRect(p.sx - textMetrics.width / 2 - 8, p.sy + 26, textMetrics.width + 16, 18, 5);
            ctx.fill();
            ctx.stroke();

            ctx.fillStyle = isCarA ? '#93C5FD' : '#E9D5FF';
            ctx.fillText(lbl, p.sx, p.sy + 39);
            ctx.restore();
          });
        }
      }

      animId = requestAnimationFrame(render);
    };

    animId = requestAnimationFrame(render);
    return () => cancelAnimationFrame(animId);
  }, [addTimelineEvent, onTelemetryUpdate]);

  const formatClock = (sec: number) => {
    const mins = Math.floor(sec / 60);
    const secs = sec % 60;
    return `${mins.toString().padStart(2, '0')}:${secs.toFixed(1).padStart(4, '0')}`;
  };

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-2xl p-4 sm:p-5 shadow-2xl space-y-4">
      {/* 1. Header with Controls & High-Visibility Status Pill */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800/80 pb-4">
        <div>
          <div className="flex items-center space-x-2">
            <span className="text-xl">🚗</span>
            <h3 className="text-lg font-bold text-white tracking-tight">
              Autonomous Two-Car Safety Simulation
            </h3>
            <span className="px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-500/20 text-indigo-300 border border-indigo-500/30">
              VIRTUAL DEMONSTRATION
            </span>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">
            Automatic vehicle cruising, forward corridor hazard detection, BLE V2V alert sharing, and collision mitigation.
          </p>
        </div>

        {/* Live Status + Clock + Speed Controls */}
        <div className="flex flex-wrap items-center gap-2.5">
          {/* Spacebar Hint Badge */}
          <div className="hidden sm:flex items-center space-x-1.5 px-2.5 py-1 bg-slate-800/90 border border-slate-700/80 rounded-lg text-xs text-slate-300">
            <span className="px-1.5 py-0.5 bg-slate-700 rounded text-[10px] font-mono font-bold text-amber-300 border border-slate-600">
              SPACEBAR
            </span>
            <span>Play/Pause</span>
          </div>

          {/* Clock Display */}
          <div className="flex items-center space-x-1 px-3 py-1 bg-slate-950 border border-slate-800 rounded-lg text-xs font-mono text-cyan-300">
            <Clock className="w-3.5 h-3.5 text-cyan-400" />
            <span>{formatClock(simClock)}</span>
          </div>

          {/* Speed Multipliers */}
          <div className="flex items-center bg-slate-950 border border-slate-800 rounded-lg p-0.5 text-xs font-mono">
            {[0.5, 1.0, 2.0].map((rate) => (
              <button
                key={rate}
                onClick={() => setSpeedMultiplier(rate)}
                className={`px-2 py-0.5 rounded text-[11px] font-semibold transition-all ${
                  speedMultiplier === rate
                    ? 'bg-indigo-600 text-white shadow'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                {rate}x
              </button>
            ))}
          </div>

          {/* High-Visibility Status Pill (PLAYING vs PAUSED) */}
          <div
            className={`flex items-center space-x-1.5 px-3 py-1 rounded-full text-xs font-bold border transition-all ${
              isPlaying
                ? 'bg-emerald-500/20 text-emerald-400 border-emerald-500/40 shadow-sm shadow-emerald-500/20'
                : 'bg-amber-500/20 text-amber-300 border-amber-500/40 shadow-sm shadow-amber-500/20'
            }`}
          >
            <span
              className={`w-2 h-2 rounded-full ${
                isPlaying ? 'bg-emerald-400 animate-pulse' : 'bg-amber-400'
              }`}
            />
            <span>{isPlaying ? 'PLAYING' : 'PAUSED'}</span>
          </div>

          {/* On-Screen Play / Pause Button */}
          <button
            onClick={togglePlayPause}
            className={`flex items-center space-x-1.5 px-3.5 py-1.5 rounded-xl text-xs font-bold transition-all shadow-md ${
              isPlaying
                ? 'bg-amber-600 hover:bg-amber-500 text-white shadow-amber-600/25'
                : 'bg-emerald-600 hover:bg-emerald-500 text-white shadow-emerald-600/25'
            }`}
          >
            {isPlaying ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
            <span>{isPlaying ? 'Pause' : 'Resume'}</span>
          </button>

          {/* Reset Button */}
          <button
            onClick={handleReset}
            className="p-1.5 bg-slate-800 hover:bg-slate-700 text-slate-300 rounded-xl border border-slate-700 transition-all"
            title="Reset simulation to initial state"
          >
            <RotateCcw className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* 2. Live V2V Ahead Warning Banner */}
      {v2vAlertBanner && (
        <div
          className={`flex items-center justify-between p-3 rounded-xl border transition-all animate-in fade-in duration-150 ${
            currentRisk === 'CRITICAL'
              ? 'bg-rose-950/80 border-rose-600/80 text-rose-200'
              : 'bg-amber-950/80 border-amber-600/80 text-amber-200'
          }`}
        >
          <div className="flex items-center space-x-2.5">
            <ShieldAlert className="w-5 h-5 text-rose-400 animate-bounce" />
            <div>
              <div className="text-xs font-extrabold tracking-wider uppercase text-white">
                V2V AHEAD HAZARD WARNING ACTIVE
              </div>
              <div className="text-[11px] opacity-90">{v2vAlertBanner.message}</div>
            </div>
          </div>
          <div className="text-right font-mono text-xs">
            <span className="font-bold text-white">{v2vAlertBanner.distance}m</span> ahead •{' '}
            <span className="font-bold text-amber-300">TTC: {v2vAlertBanner.ttc}s</span>
          </div>
        </div>
      )}

      {/* 3. HTML5 Canvas Virtual Simulation Viewport */}
      <div className="relative w-full rounded-xl overflow-hidden border border-slate-800 bg-slate-950 shadow-inner">
        <canvas
          ref={canvasRef}
          width={1000}
          height={380}
          className="w-full h-[380px] block cursor-crosshair"
        />

        {/* Floating Canvas Overlays */}
        <div className="absolute top-3 left-3 flex items-center space-x-2 pointer-events-none">
          <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-blue-900/80 text-blue-300 border border-blue-700/80">
            CAR A (LEAD)
          </span>
          <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-purple-900/80 text-purple-300 border border-purple-700/80">
            CAR B (APPROACHING)
          </span>
          <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-slate-900/80 text-slate-300 border border-slate-700">
            LOOKAHEAD CORRIDOR: 100m
          </span>
        </div>

        {/* Risk Badge (Top Right) */}
        <div className="absolute top-3 right-3 pointer-events-none">
          <div
            className={`px-3 py-1 rounded-lg text-xs font-mono font-extrabold tracking-wider border shadow-lg ${
              currentRisk === 'CRITICAL'
                ? 'bg-rose-600 text-white border-rose-400 animate-pulse'
                : currentRisk === 'HIGH_RISK'
                ? 'bg-orange-600 text-white border-orange-400'
                : currentRisk === 'CAUTION'
                ? 'bg-amber-600 text-white border-amber-400'
                : currentRisk === 'AVERTED'
                ? 'bg-emerald-600 text-white border-emerald-400'
                : 'bg-emerald-900/80 text-emerald-300 border-emerald-700/80'
            }`}
          >
            RISK: {currentRisk}
          </div>
        </div>
      </div>

      {/* 4. Live Telemetry Metric Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-center">
        <div className="bg-slate-950/80 border border-slate-800 rounded-xl p-2.5">
          <div className="text-[10px] text-slate-400 font-semibold uppercase">Inter-Vehicle Gap</div>
          <div className="text-base font-bold text-cyan-300 font-mono mt-0.5">
            {gapMeters.toFixed(1)} m
          </div>
        </div>
        <div className="bg-slate-950/80 border border-slate-800 rounded-xl p-2.5">
          <div className="text-[10px] text-slate-400 font-semibold uppercase">Closing Speed</div>
          <div
            className={`text-base font-bold font-mono mt-0.5 ${
              closingSpeedKmh > 5 ? 'text-amber-400' : 'text-emerald-400'
            }`}
          >
            {closingSpeedKmh > 0 ? `+${closingSpeedKmh.toFixed(1)}` : closingSpeedKmh.toFixed(1)} km/h
          </div>
        </div>
        <div className="bg-slate-950/80 border border-slate-800 rounded-xl p-2.5">
          <div className="text-[10px] text-slate-400 font-semibold uppercase">Time to Collision (TTC)</div>
          <div
            className={`text-base font-bold font-mono mt-0.5 ${
              ttcSeconds && ttcSeconds < 3.0
                ? 'text-rose-400 animate-pulse'
                : ttcSeconds && ttcSeconds < 5.0
                ? 'text-amber-400'
                : 'text-cyan-300'
            }`}
          >
            {ttcSeconds ? `${ttcSeconds.toFixed(1)} s` : 'SAFE / N/A'}
          </div>
        </div>
        <div className="bg-slate-950/80 border border-slate-800 rounded-xl p-2.5">
          <div className="text-[10px] text-slate-400 font-semibold uppercase">Mitigation Status</div>
          <div
            className={`text-base font-bold font-mono mt-0.5 ${
              currentRisk === 'AVERTED'
                ? 'text-emerald-400'
                : currentRisk === 'CRITICAL'
                ? 'text-rose-400'
                : 'text-slate-300'
            }`}
          >
            {currentRisk === 'AVERTED'
              ? 'SAFE AVERTED'
              : currentRisk === 'CRITICAL'
              ? 'EMERGENCY BRAKE'
              : 'CRUISING'}
          </div>
        </div>
      </div>

      {/* 5. Live Scenario Progression Feed */}
      <div className="bg-slate-950/80 border border-slate-800/80 rounded-xl p-3">
        <div className="flex items-center justify-between text-xs font-semibold text-slate-400 mb-2">
          <div className="flex items-center space-x-1.5">
            <Activity className="w-3.5 h-3.5 text-indigo-400" />
            <span>Autonomous Safety Event Timeline</span>
          </div>
          <span className="font-mono text-[11px] text-slate-500">Live Telemetry Sequence</span>
        </div>
        <div className="max-h-24 overflow-y-auto space-y-1 font-mono text-[11px] text-slate-300 scrollbar-thin">
          {simTimeline.map((item, idx) => (
            <div
              key={idx}
              className={`py-0.5 px-1.5 rounded ${
                idx === 0 ? 'bg-indigo-950/40 text-cyan-300 font-bold' : 'text-slate-400'
              }`}
            >
              {item}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
