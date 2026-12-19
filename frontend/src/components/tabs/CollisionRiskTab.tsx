import React, { useRef, useEffect, useState } from 'react';
import { AlertTriangle, ShieldCheck, Activity } from 'lucide-react';
import { drawRoadSurface, drawVehicle, drawHazard } from '../../utils/roadSceneDrawing';

export const CollisionRiskTab: React.FC = () => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  // Interactive Collision Prediction Parameters
  const [speedAKmh, setSpeedAKmh] = useState<number>(35.0); // Lead car slowed for pothole
  const [speedBKmh, setSpeedBKmh] = useState<number>(65.0); // Approaching car
  const [initialGapM, setInitialGapM] = useState<number>(32.0);
  const [reactionTimeSec, setReactionTimeSec] = useState<number>(1.2);
  const [autoBrakeEngaged, setAutoBrakeEngaged] = useState<boolean>(true);

  // Derived Physics Calculations
  const vA = speedAKmh / 3.6; // m/s
  const vB = speedBKmh / 3.6; // m/s
  const closingSpeedMps = Math.max(0, vB - vA);
  const closingSpeedKmh = closingSpeedMps * 3.6;

  // Time to Collision (TTC)
  const ttcSec = closingSpeedMps > 0.2 ? initialGapM / closingSpeedMps : 99.9;
  const headwaySec = vB > 0.5 ? initialGapM / vB : 99.9;

  // Stopping & Reaction Distances
  const decelMps2 = autoBrakeEngaged ? 6.5 : 4.0; // Emergency vs gentle braking
  const effectiveReactionSec = autoBrakeEngaged ? 0.3 : reactionTimeSec;
  const reactionDistM = vB * effectiveReactionSec;
  const brakingDistM = closingSpeedMps > 0 ? (vB * vB - vA * vA) / (2 * decelMps2) : 0;
  const requiredStoppingDistM = Math.max(0, reactionDistM + brakingDistM);
  const predictedMinSeparationM = initialGapM - requiredStoppingDistM;

  // Risk Classification
  let riskLevel: 'NORMAL' | 'CAUTION' | 'HIGH_RISK' | 'CRITICAL' = 'NORMAL';
  if (ttcSec < 2.5 || predictedMinSeparationM < 4.0) {
    riskLevel = 'CRITICAL';
  } else if (ttcSec < 4.2 || predictedMinSeparationM < 14.0) {
    riskLevel = 'HIGH_RISK';
  } else if (ttcSec < 6.5 || predictedMinSeparationM < 24.0) {
    riskLevel = 'CAUTION';
  }

  // Visual Canvas Render
  useEffect(() => {
    const canvas = canvasRef.current;
    if (canvas) {
      const ctx = canvas.getContext('2d');
      if (ctx) {
        const w = canvas.width;
        const h = canvas.height;
        const roadY = h / 2 + 10;

        // 1. Draw Road Surface
        drawRoadSurface(ctx, w, h, roadY, 130, 0);

        // 2. Positions of Car A and Car B
        // Fixed scale: 1 meter = 6 pixels
        const scalePx = 5.5;
        const carAX = w * 0.68;
        const carAY = roadY - 26;
        const carBX = Math.max(60, carAX - initialGapM * scalePx);
        const carBY = roadY - 26;
        const potholeX = carAX + 55;

        // 3. Collision Risk Visual Envelope between vehicles
        const riskColor =
          riskLevel === 'CRITICAL'
            ? 'rgba(239, 68, 68, 0.28)'
            : riskLevel === 'HIGH_RISK'
            ? 'rgba(249, 115, 22, 0.24)'
            : riskLevel === 'CAUTION'
            ? 'rgba(250, 204, 21, 0.2)'
            : 'rgba(16, 185, 129, 0.18)';

        const riskStroke =
          riskLevel === 'CRITICAL'
            ? '#EF4444'
            : riskLevel === 'HIGH_RISK'
            ? '#F97316'
            : riskLevel === 'CAUTION'
            ? '#FACC15'
            : '#10B981';

        // Longitudinal Risk Zone Corridor
        ctx.save();
        ctx.fillStyle = riskColor;
        ctx.strokeStyle = riskStroke;
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.roundRect(carBX + 18, carBY - 18, Math.max(10, carAX - carBX - 36), 36, 6);
        ctx.fill();
        ctx.stroke();

        // Longitudinal Gap Connector Line
        ctx.strokeStyle = riskStroke;
        ctx.lineWidth = 2;
        ctx.setLineDash([6, 6]);
        ctx.beginPath();
        ctx.moveTo(carBX + 22, carBY);
        ctx.lineTo(carAX - 22, carBY);
        ctx.stroke();
        ctx.setLineDash([]);

        // Interactive Gap & TTC Badge
        const midX = (carBX + carAX) / 2;
        ctx.fillStyle = '#0F172A';
        ctx.strokeStyle = riskStroke;
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.roundRect(midX - 52, carBY - 28, 104, 20, 5);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = riskStroke;
        ctx.font = 'bold 10px monospace';
        ctx.textAlign = 'center';
        ctx.fillText(`GAP: ${initialGapM.toFixed(1)}m • TTC: ${ttcSec > 50 ? 'SAFE' : `${ttcSec.toFixed(1)}s`}`, midX, carBY - 14);

        // 4. Projected Stopping Envelope from Car B
        const stopPx = requiredStoppingDistM * scalePx;
        const stopX = carBX + 20 + stopPx;
        const isCollisionPredicted = stopX >= carAX - 10;

        ctx.fillStyle = isCollisionPredicted ? 'rgba(239, 68, 68, 0.35)' : 'rgba(16, 185, 129, 0.3)';
        ctx.strokeStyle = isCollisionPredicted ? '#EF4444' : '#10B981';
        ctx.lineWidth = 1.8;
        ctx.beginPath();
        ctx.roundRect(carBX + 20, carBY + 14, stopPx, 8, 3);
        ctx.fill();
        ctx.stroke();

        // Stopping distance label
        ctx.fillStyle = isCollisionPredicted ? '#F87171' : '#34D399';
        ctx.font = '9px monospace';
        ctx.fillText(
          `Stopping Dist: ${requiredStoppingDistM.toFixed(1)}m ${isCollisionPredicted ? '⚠️ (CRASH PREDICTED)' : '✓ (SAFE MARGIN)'}`,
          carBX + 20 + stopPx / 2,
          carBY + 32
        );

        ctx.restore();

        // 5. Draw Hazard (Pothole ahead of Car A)
        drawHazard(ctx, potholeX, carAY, {
          type: 'POTHOLE',
          detected: true,
          distanceM: 14,
        });

        // 6. Draw Lead Car A (Blue)
        drawVehicle(ctx, carAX, carAY, {
          id: 'a',
          name: 'Car A (Lead)',
          speedKmh: speedAKmh,
          heading: 90,
          brakeState: 'BRAKING',
          showHeadlights: true,
          labelExtra: 'Samsung M30s',
        });

        // 7. Draw Trailing Car B (Purple)
        drawVehicle(ctx, carBX, carBY, {
          id: 'b',
          name: 'Car B (Approaching)',
          speedKmh: speedBKmh,
          heading: 90,
          brakeState: autoBrakeEngaged && riskLevel === 'CRITICAL' ? 'EMERGENCY_STOP' : 'NORMAL',
          showHeadlights: true,
          labelExtra: autoBrakeEngaged ? '0.3s V2V Braking' : '1.2s Human Delay',
        });
      }
    }
  }, [speedAKmh, speedBKmh, initialGapM, autoBrakeEngaged, reactionTimeSec, riskLevel, requiredStoppingDistM, ttcSec]);

  return (
    <div className="space-y-6">
      {/* 1. Header & Concept Brief */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl relative overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center space-x-2.5">
            <span className="p-2 bg-rose-600/20 text-rose-400 rounded-xl border border-rose-500/30">
              <AlertTriangle className="w-5 h-5" />
            </span>
            <div>
              <h2 className="text-xl font-bold text-white tracking-tight">
                Collision Risk Analysis & Predictive Time-to-Collision (TTC)
              </h2>
              <p className="text-xs text-slate-400">
                Feature 7 of 9 • Longitudinal Kinematics, Headway Estimation & Automated Collision Mitigation
              </p>
            </div>
          </div>

          <div className="flex items-center space-x-2">
            <span
              className={`px-3 py-1 rounded-full text-xs font-mono font-bold border ${
                riskLevel === 'CRITICAL'
                  ? 'bg-rose-600/20 text-rose-300 border-rose-500/60 animate-pulse'
                  : riskLevel === 'HIGH_RISK'
                  ? 'bg-orange-600/20 text-orange-300 border-orange-500/60'
                  : riskLevel === 'CAUTION'
                  ? 'bg-amber-600/20 text-amber-300 border-amber-500/60'
                  : 'bg-emerald-600/20 text-emerald-300 border-emerald-500/60'
              }`}
            >
              PREDICTED RISK: {riskLevel}
            </span>
          </div>
        </div>

        {/* What it does & Why it matters cards */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-4">
          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-slate-400 tracking-wider mb-1">
              What It Does
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Continuously computes longitudinal gap (Δx), closing speed (vB - vA), Time to Collision (TTC = Δx / v_close), and stopping distance. Predicts rear-end collision probability before physical driver perception kicks in.
            </p>
          </div>

          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-emerald-400 tracking-wider mb-1">
              Why It Matters for Road Safety
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Human driver reaction time averages 1.2 to 1.8 seconds. At 65 km/h, a car travels over 22 meters before the driver touches the brake. V2V pre-warning reduces this perception latency to 0.3s, completely averting rear-end pileups.
            </p>
          </div>
        </div>
      </div>

      {/* 2. Visual Collision Risk Road Scene (Large Interactive Roadway Canvas) */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-xl space-y-4">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <div className="flex items-center space-x-2">
            <Activity className="w-5 h-5 text-rose-400" />
            <h3 className="text-base font-bold text-white tracking-tight">
              Interactive Longitudinal Kinematics & Stopping Distance Simulator
            </h3>
          </div>
          <span className="text-xs font-mono text-slate-400">
            Closing Speed: <strong className="text-white">{closingSpeedKmh.toFixed(0)} km/h</strong>
          </span>
        </div>

        {/* 2D Canvas Roadway */}
        <div className="relative rounded-xl overflow-hidden border border-slate-800/80 shadow-2xl bg-slate-950">
          <canvas
            ref={canvasRef}
            width={1000}
            height={260}
            className="w-full h-auto block"
          />
        </div>

        {/* Dynamic Risk Classification Alert */}
        <div
          className={`p-3.5 rounded-xl border flex items-center justify-between text-xs ${
            riskLevel === 'CRITICAL'
              ? 'bg-rose-950/70 border-rose-600/80 text-rose-300 shadow-lg shadow-rose-900/30'
              : riskLevel === 'HIGH_RISK'
              ? 'bg-orange-950/70 border-orange-600/80 text-orange-300'
              : riskLevel === 'CAUTION'
              ? 'bg-amber-950/70 border-amber-600/80 text-amber-300'
              : 'bg-emerald-950/70 border-emerald-600/80 text-emerald-300'
          }`}
        >
          <div className="flex items-center space-x-2.5">
            <AlertTriangle className="w-5 h-5 shrink-0" />
            <div className="font-mono">
              <strong>STATUS: {riskLevel}</strong> — TTC: <strong>{ttcSec > 50 ? 'Infinite (Cruising)' : `${ttcSec.toFixed(1)}s`}</strong> | Required Stopping Distance: <strong>{requiredStoppingDistM.toFixed(1)}m</strong> | Predicted Margin: <strong>{predictedMinSeparationM.toFixed(1)}m</strong>
            </div>
          </div>

          <span className="font-mono font-bold uppercase text-[11px] px-2 py-0.5 rounded bg-black/40">
            {autoBrakeEngaged ? 'V2V PRE-BRAKE ACTIVE' : 'MANUAL HUMAN LAG'}
          </span>
        </div>

        {/* Interactive Scenario Kinematics Sliders */}
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 pt-2">
          {/* Lead Car Speed */}
          <div className="space-y-1.5 bg-slate-950 p-3.5 rounded-xl border border-slate-800">
            <div className="flex justify-between text-xs">
              <span className="text-slate-400">Lead Car A Speed:</span>
              <span className="font-mono text-blue-400 font-bold">{speedAKmh} km/h</span>
            </div>
            <input
              type="range"
              min="0"
              max="90"
              step="5"
              value={speedAKmh}
              onChange={(e) => setSpeedAKmh(parseFloat(e.target.value))}
              className="w-full accent-blue-500 cursor-pointer"
            />
            <div className="text-[10px] text-slate-500">Cruising or braking for road defect</div>
          </div>

          {/* Approaching Car Speed */}
          <div className="space-y-1.5 bg-slate-950 p-3.5 rounded-xl border border-slate-800">
            <div className="flex justify-between text-xs">
              <span className="text-slate-400">Trailing Car B Speed:</span>
              <span className="font-mono text-purple-400 font-bold">{speedBKmh} km/h</span>
            </div>
            <input
              type="range"
              min="20"
              max="110"
              step="5"
              value={speedBKmh}
              onChange={(e) => setSpeedBKmh(parseFloat(e.target.value))}
              className="w-full accent-purple-500 cursor-pointer"
            />
            <div className="text-[10px] text-slate-500">Approaching vehicle velocity</div>
          </div>

          {/* Inter-Vehicle Gap */}
          <div className="space-y-1.5 bg-slate-950 p-3.5 rounded-xl border border-slate-800">
            <div className="flex justify-between text-xs">
              <span className="text-slate-400">Longitudinal Gap (Δx):</span>
              <span className="font-mono text-cyan-400 font-bold">{initialGapM} m</span>
            </div>
            <input
              type="range"
              min="10"
              max="90"
              step="2"
              value={initialGapM}
              onChange={(e) => setInitialGapM(parseFloat(e.target.value))}
              className="w-full accent-cyan-500 cursor-pointer"
            />
            <div className="text-[10px] text-slate-500">Spatial headway separation</div>
          </div>

          {/* Automated V2V Pre-Braking Toggle */}
          <div className="space-y-1.5 bg-slate-950 p-3.5 rounded-xl border border-slate-800 flex flex-col justify-between">
            <div className="flex justify-between items-center text-xs">
              <span className="text-slate-400 font-semibold">BuildX Mitigation:</span>
              {!autoBrakeEngaged && (
                <span className="text-[10px] font-mono text-amber-400">{reactionTimeSec}s lag</span>
              )}
            </div>
            <button
              onClick={() => {
                setAutoBrakeEngaged((prev) => {
                  const next = !prev;
                  if (!next) setReactionTimeSec(1.5);
                  else setReactionTimeSec(0.3);
                  return next;
                });
              }}
              className={`w-full py-2.5 rounded-xl text-xs font-bold transition-all shadow-md flex items-center justify-center space-x-2 ${
                autoBrakeEngaged
                  ? 'bg-emerald-600 hover:bg-emerald-500 text-white shadow-emerald-600/30'
                  : 'bg-rose-900/60 hover:bg-rose-900 text-rose-300 border border-rose-700/80'
              }`}
            >
              <ShieldCheck className="w-4 h-4" />
              <span>{autoBrakeEngaged ? 'V2V Pre-Brake ACTIVE' : 'NO V2V (Human Delay)'}</span>
            </button>
            <div className="text-[10px] text-slate-500 font-mono">
              Reaction: {autoBrakeEngaged ? '0.3s (V2V)' : `${reactionTimeSec}s (Human Delay)`}
            </div>
          </div>
        </div>
      </div>

      {/* 3. Real-Time Kinematic Prediction Outputs */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 text-center">
        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4">
          <div className="text-[10px] font-bold uppercase text-slate-400">Time To Collision (TTC)</div>
          <div className="text-2xl font-black font-mono mt-1 text-white">
            {ttcSec > 50 ? '∞ Safe' : `${ttcSec.toFixed(1)}s`}
          </div>
          <div className="text-[10px] text-slate-500">Threshold: &lt; 2.5s Critical</div>
        </div>

        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4">
          <div className="text-[10px] font-bold uppercase text-slate-400">Time Headway (t_h)</div>
          <div className="text-2xl font-black font-mono mt-1 text-cyan-400">
            {headwaySec > 50 ? '∞' : `${headwaySec.toFixed(1)}s`}
          </div>
          <div className="text-[10px] text-slate-500">Safe Rule: 2.0s Separation</div>
        </div>

        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4">
          <div className="text-[10px] font-bold uppercase text-slate-400">Required Stopping Distance</div>
          <div className="text-2xl font-black font-mono mt-1 text-amber-400">
            {requiredStoppingDistM.toFixed(1)}m
          </div>
          <div className="text-[10px] text-slate-500">Reaction + Brake Slip</div>
        </div>

        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4">
          <div className="text-[10px] font-bold uppercase text-slate-400">Predicted Margin</div>
          <div
            className={`text-2xl font-black font-mono mt-1 ${
              predictedMinSeparationM > 10
                ? 'text-emerald-400'
                : predictedMinSeparationM > 0
                ? 'text-amber-400'
                : 'text-rose-500 animate-pulse'
            }`}
          >
            {predictedMinSeparationM > 0 ? `+${predictedMinSeparationM.toFixed(1)}m` : `${predictedMinSeparationM.toFixed(1)}m`}
          </div>
          <div className="text-[10px] text-slate-500">
            {predictedMinSeparationM > 0 ? 'Safe Clearance' : 'CRASH IMPACT'}
          </div>
        </div>
      </div>
    </div>
  );
};
