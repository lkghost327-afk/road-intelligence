import React, { useRef, useEffect, useState } from 'react';
import { Navigation, Play, Pause, RotateCcw, AlertCircle, ShieldCheck, Gauge, Sliders } from 'lucide-react';
import { drawRoadSurface, drawVehicle, drawHazard, drawAheadCorridor } from '../../utils/roadSceneDrawing';
import { AheadCorridorSimulator } from '../AheadCorridorSimulator';

export const AheadWarningTab: React.FC = () => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  // Vehicle & Hazard Kinematics
  const [speedKmh, setSpeedKmh] = useState<number>(55.0);
  const [lookaheadM, setLookaheadM] = useState<number>(150.0);
  const [corridorWidthM, setCorridorWidthM] = useState<number>(14.0);
  const [isPlaying, setIsPlaying] = useState<boolean>(true);

  // Animated Car B relative position
  const [carXPos, setCarXPos] = useState<number>(120); // Screen X
  const animTimeRef = useRef<number>(0);

  // In-path hazard at x=680, Suppressed side hazard at x=360, y=-60
  const speedMps = speedKmh / 3.6;

  useEffect(() => {
    let animId: number;
    let lastTime = performance.now();

    const render = (now: number) => {
      const dt = (now - lastTime) / 1000;
      lastTime = now;

      if (isPlaying) {
        animTimeRef.current += dt;
      }

      const canvas = canvasRef.current;
      if (canvas) {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const w = canvas.width;
          const h = canvas.height;
          const roadY = h / 2 + 10;

          // Compute cyclic vehicle position along road
          const cyclePeriod = 8.0; // 8 seconds per loop
          const cycleProgress = (animTimeRef.current % cyclePeriod) / cyclePeriod;
          const currentCarX = 80 + cycleProgress * (w * 0.72);
          setCarXPos(currentCarX);

          // 1. Draw Road Surface
          drawRoadSurface(ctx, w, h, roadY, 130, animTimeRef.current * 40);

          // Draw side street intersection (to visually demonstrate side hazard suppression)
          ctx.fillStyle = '#111827';
          ctx.fillRect(w * 0.42, 0, 80, roadY - 65); // Intersecting road going north
          ctx.strokeStyle = '#94A3B8';
          ctx.lineWidth = 1.5;
          ctx.setLineDash([8, 8]);
          ctx.beginPath();
          ctx.moveTo(w * 0.42 + 40, 0);
          ctx.lineTo(w * 0.42 + 40, roadY - 65);
          ctx.stroke();
          ctx.setLineDash([]);

          // 2. Positions of Hazards
          const inPathHazardX = w * 0.78;
          const inPathHazardY = roadY - 26; // Directly in Car B's lane

          const sideHazardX = w * 0.46;
          const sideHazardY = 40; // On side street (off path)

          // Distances & Relative Bearings from Car B
          const scalePxPerM = 4.0;
          const distInPathM = Math.max(0, (inPathHazardX - currentCarX) / scalePxPerM);
          const corridorLenPx = lookaheadM * scalePxPerM * 0.6;
          const halfWidthPx = (corridorWidthM / 2) * scalePxPerM;

          // Check if in-path hazard is inside lookahead envelope
          const isThreatAhead = inPathHazardX > currentCarX && inPathHazardX <= currentCarX + corridorLenPx;
          const riskLevel = isThreatAhead ? (distInPathM < 30 ? 'CRITICAL' : 'HIGH_RISK') : 'NORMAL';

          // 3. Draw Ahead Lookahead Corridor from Car B front bumper
          drawAheadCorridor(ctx, currentCarX + 22, inPathHazardY, corridorLenPx, halfWidthPx, riskLevel);

          // 4. Draw In-Path Hazard (Pothole)
          drawHazard(ctx, inPathHazardX, inPathHazardY, {
            type: 'POTHOLE',
            detected: isThreatAhead,
            distanceM: distInPathM,
          });

          // 5. Draw Suppressed Side Street Hazard (Angle > 85° relative bearing)
          drawHazard(ctx, sideHazardX, sideHazardY, {
            type: 'SPEED_BREAKER',
            detected: false,
          });

          // Suppressed tag over side hazard
          ctx.save();
          ctx.fillStyle = 'rgba(239, 68, 68, 0.2)';
          ctx.strokeStyle = '#EF4444';
          ctx.lineWidth = 1.2;
          ctx.beginPath();
          ctx.roundRect(sideHazardX - 60, sideHazardY + 18, 120, 16, 4);
          ctx.fill();
          ctx.stroke();
          ctx.fillStyle = '#F87171';
          ctx.font = 'bold 9px monospace';
          ctx.textAlign = 'center';
          ctx.fillText('SUPPRESSED (>85° OFF-PATH)', sideHazardX, sideHazardY + 29);
          ctx.restore();

          // 6. Draw Car B (Approaching Vehicle - Purple)
          drawVehicle(ctx, currentCarX, inPathHazardY, {
            id: 'b',
            name: 'Car B (Host Vehicle)',
            speedKmh: speedKmh,
            heading: 90,
            brakeState: isThreatAhead && distInPathM < 30 ? 'EMERGENCY_STOP' : 'NORMAL',
            showHeadlights: true,
            labelExtra: `Nord CE4 • ${distInPathM.toFixed(0)}m to defect`,
          });

          // 7. Distance Connector Vector to In-Path Hazard
          if (isThreatAhead) {
            ctx.save();
            ctx.strokeStyle = '#EF4444';
            ctx.lineWidth = 2;
            ctx.setLineDash([6, 4]);
            ctx.beginPath();
            ctx.moveTo(currentCarX + 24, inPathHazardY);
            ctx.lineTo(inPathHazardX - 16, inPathHazardY);
            ctx.stroke();
            ctx.setLineDash([]);
            ctx.restore();
          }

          // 8. Distance Ruler Ticks at 50m, 100m, 150m
          ctx.save();
          ctx.strokeStyle = 'rgba(148, 163, 184, 0.4)';
          ctx.lineWidth = 1;
          [50, 100, 150].forEach((d) => {
            const tx = currentCarX + 22 + d * scalePxPerM * 0.6;
            if (tx < w - 20) {
              ctx.beginPath();
              ctx.moveTo(tx, roadY + 38);
              ctx.lineTo(tx, roadY + 48);
              ctx.stroke();
              ctx.fillStyle = '#94A3B8';
              ctx.font = '9px monospace';
              ctx.textAlign = 'center';
              ctx.fillText(`+${d}m`, tx, roadY + 58);
            }
          });
          ctx.restore();
        }
      }

      animId = requestAnimationFrame(render);
    };

    animId = requestAnimationFrame(render);
    return () => cancelAnimationFrame(animId);
  }, [isPlaying, speedKmh, lookaheadM, corridorWidthM]);

  // Derived current distance & ETA
  const scalePxPerM = 4.0;
  const inPathHazardX = 1000 * 0.78;
  const currentDistM = Math.max(0, (inPathHazardX - carXPos) / scalePxPerM);
  const currentEtaSec = speedMps > 0.5 ? currentDistM / speedMps : 99.9;
  const isWarningActive = currentDistM <= lookaheadM && currentDistM > 0;

  return (
    <div className="space-y-6">
      {/* 1. Header & Concept Brief */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl relative overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center space-x-2.5">
            <span className="p-2 bg-indigo-600/20 text-indigo-400 rounded-xl border border-indigo-500/30">
              <Navigation className="w-5 h-5" />
            </span>
            <div>
              <h2 className="text-xl font-bold text-white tracking-tight">
                Ahead-of-Vehicle Warning & Forward Lookahead Corridor
              </h2>
              <p className="text-xs text-slate-400">
                Feature 6 of 9 • Geometric Roadway Filtering & NIRA Dynamics Perspective Projection
              </p>
            </div>
          </div>

          <div className="flex items-center space-x-2">
            <span
              className={`px-3 py-1 rounded-full text-xs font-mono font-bold border flex items-center space-x-1.5 ${
                isWarningActive
                  ? 'bg-amber-500/20 text-amber-400 border-amber-500/40 animate-pulse'
                  : 'bg-emerald-500/20 text-emerald-400 border-emerald-500/40'
              }`}
            >
              <span>{isWarningActive ? '⚠️ THREAT IN CORRIDOR' : '● CORRIDOR CLEAR'}</span>
            </span>
            <span className="px-3 py-1 rounded-full text-xs font-mono font-semibold bg-slate-800 text-slate-300 border border-slate-700">
              RANGE: {lookaheadM.toFixed(0)}m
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
              Uses forward trajectory vector math to compute along-track distance (how far ahead along the road) and cross-track distance (lateral offset across lanes). It suppresses hazards behind the car (&gt;85° relative bearing) and on adjacent parallel roads to eliminate false alarms.
            </p>
          </div>

          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-emerald-400 tracking-wider mb-1">
              Why It Matters for Road Safety
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Conventional radar or circular radius alerts bombard drivers with alerts for hazards behind them or on opposing service lanes. BuildX’s forward lookahead corridor guarantees that only genuine obstacles in the driver’s immediate travel path generate alerts.
            </p>
          </div>
        </div>
      </div>

      {/* 2. Visual Top-Down Ahead Warning Corridor Scene (Large Interactive Road Scene) */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-xl space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 pb-3">
          <div className="flex items-center space-x-2">
            <Navigation className="w-5 h-5 text-indigo-400" />
            <h3 className="text-base font-bold text-white tracking-tight">
              Top-Down Corridor Geometric Projection & Non-Threat Suppression
            </h3>
          </div>

          <div className="flex items-center space-x-2">
            <button
              onClick={() => setIsPlaying(!isPlaying)}
              className="px-3 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-bold flex items-center space-x-1.5 transition-all shadow-md"
            >
              {isPlaying ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
              <span>{isPlaying ? 'Pause' : 'Resume'}</span>
            </button>
            <button
              onClick={() => {
                animTimeRef.current = 0;
                setIsPlaying(true);
              }}
              className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 border border-slate-700 transition-all"
              title="Replay Approach"
            >
              <RotateCcw className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* 2D Canvas Corridor Roadway */}
        <div className="relative rounded-xl overflow-hidden border border-slate-800/80 shadow-2xl bg-slate-950">
          <canvas
            ref={canvasRef}
            width={1000}
            height={260}
            className="w-full h-auto block"
          />
        </div>

        {/* Dynamic In-Cabin Ahead Warning Banner (Mandatory Display Panel) */}
        {isWarningActive ? (
          <div className="p-4 bg-gradient-to-r from-amber-950/80 to-slate-900 border border-amber-500/60 rounded-xl flex items-center justify-between shadow-lg animate-pulse">
            <div className="flex items-center space-x-3.5">
              <div className="w-10 h-10 rounded-xl bg-amber-500/20 border border-amber-500/40 flex items-center justify-center text-amber-400 shrink-0">
                <AlertCircle className="w-6 h-6" />
              </div>
              <div>
                <div className="text-xs font-black text-white uppercase tracking-wider">
                  ⚠️ HAZARD AHEAD: POTHOLE IN PATH
                </div>
                <div className="text-xs text-amber-300 font-mono mt-0.5">
                  DISTANCE: <strong className="text-white">{currentDistM.toFixed(0)}m</strong> • ETA: ~<strong className="text-white">{currentEtaSec.toFixed(1)}s</strong> at {speedKmh.toFixed(0)} km/h
                </div>
              </div>
            </div>

            <span className="px-3 py-1 rounded-lg text-xs font-mono font-bold bg-amber-500 text-slate-950">
              WARNING ACTIVE
            </span>
          </div>
        ) : (
          <div className="p-3 bg-slate-950 border border-emerald-900/40 rounded-xl flex items-center space-x-2.5 text-xs text-emerald-400">
            <ShieldCheck className="w-4 h-4 text-emerald-400 shrink-0" />
            <span>CORRIDOR CLEAR • No detected road hazards within {lookaheadM.toFixed(0)}m forward lookahead.</span>
          </div>
        )}

        {/* Interactive Geometric Corridor Parameters */}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 pt-2">
          {/* Speed Slider */}
          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800 space-y-1.5">
            <div className="flex justify-between text-xs">
              <span className="text-slate-400 flex items-center space-x-1">
                <Gauge className="w-3.5 h-3.5 text-indigo-400" />
                <span>Host Vehicle Speed:</span>
              </span>
              <span className="font-mono text-white font-bold">{speedKmh.toFixed(0)} km/h</span>
            </div>
            <input
              type="range"
              min="20"
              max="110"
              step="5"
              value={speedKmh}
              onChange={(e) => setSpeedKmh(parseFloat(e.target.value))}
              className="w-full accent-indigo-500 cursor-pointer"
            />
          </div>

          {/* Lookahead Range Slider */}
          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800 space-y-1.5">
            <div className="flex justify-between text-xs">
              <span className="text-slate-400 flex items-center space-x-1">
                <Sliders className="w-3.5 h-3.5 text-indigo-400" />
                <span>Lookahead Range:</span>
              </span>
              <span className="font-mono text-cyan-400 font-bold">{lookaheadM.toFixed(0)} m</span>
            </div>
            <input
              type="range"
              min="50"
              max="300"
              step="10"
              value={lookaheadM}
              onChange={(e) => setLookaheadM(parseFloat(e.target.value))}
              className="w-full accent-cyan-500 cursor-pointer"
            />
          </div>

          {/* Corridor Width Slider */}
          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800 space-y-1.5">
            <div className="flex justify-between text-xs">
              <span className="text-slate-400 flex items-center space-x-1">
                <Navigation className="w-3.5 h-3.5 text-indigo-400" />
                <span>Corridor Lane Width:</span>
              </span>
              <span className="font-mono text-emerald-400 font-bold">{corridorWidthM.toFixed(0)} m</span>
            </div>
            <input
              type="range"
              min="8"
              max="24"
              step="2"
              value={corridorWidthM}
              onChange={(e) => setCorridorWidthM(parseFloat(e.target.value))}
              className="w-full accent-emerald-500 cursor-pointer"
            />
          </div>
        </div>
      </div>

      {/* 3. Complementary 3D Runway Perspective Visualizer */}
      <AheadCorridorSimulator />
    </div>
  );
};
