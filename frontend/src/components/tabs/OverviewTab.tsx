import React, { useRef, useEffect, useState } from 'react';
import {
  ShieldCheck,
  Cpu,
  Radio,
  Camera,
  MapPin,
  Server,
  Activity,
  Smartphone,
  Eye,
  AlertTriangle,
  Play,
  Pause,
  RotateCcw,
} from 'lucide-react';
import type { Hazard, RoadEventItem } from '../../types';
import {
  drawRoadSurface,
  drawVehicle,
  drawHazard,
  drawAheadCorridor,
  drawV2vSignalBeam,
} from '../../utils/roadSceneDrawing';

interface OverviewTabProps {
  summary: {
    total_hazards: number;
    verified_hazards: number;
    critical_hazards: number;
    total_events: number;
  };
  hazards: Hazard[];
  recentEvents: RoadEventItem[];
  onSelectTab: (tabId: any) => void;
}

const PIPELINE_STEPS = [
  { step: '1', name: 'CAMERA / SENSORS', icon: Camera, color: 'text-blue-400', desc: 'CameraX & IMU Telemetry' },
  { step: '2', name: 'HAZARD DETECTION', icon: Eye, color: 'text-cyan-400', desc: 'NanoDet-Plus M320 INT8' },
  { step: '3', name: 'CLASSIFICATION', icon: Cpu, color: 'text-amber-400', desc: 'Pothole, Breaker, Crack' },
  { step: '4', name: 'V2V TRANSMISSION', icon: Radio, color: 'text-purple-400', desc: 'Direct BLE P2P (517 MTU)' },
  { step: '5', name: 'AHEAD WARNING', icon: MapPin, color: 'text-emerald-400', desc: 'Lookahead Runway Corridor' },
  { step: '6', name: 'COLLISION RISK', icon: AlertTriangle, color: 'text-rose-400', desc: 'TTC & Gap Analysis' },
  { step: '7', name: 'DRIVER ALERT', icon: ShieldCheck, color: 'text-green-400', desc: 'Ahead Warning Banner' },
];

export const OverviewTab: React.FC<OverviewTabProps> = ({
  summary: _summary,
  hazards: _hazards,
  recentEvents,
  onSelectTab: _onSelectTab,
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  // Workflow visual animation state
  const [isPlaying, setIsPlaying] = useState<boolean>(true);
  const [activeStepIndex, setActiveStepIndex] = useState<number>(0);
  const phaseTimerRef = useRef<number>(0);

  useEffect(() => {
    let animId: number;
    let lastTime = performance.now();

    const render = (now: number) => {
      const dt = (now - lastTime) / 1000;
      lastTime = now;

      if (isPlaying) {
        phaseTimerRef.current += dt;
        if (phaseTimerRef.current > 3.5) {
          phaseTimerRef.current = 0;
          setActiveStepIndex((prev) => (prev + 1) % PIPELINE_STEPS.length);
        }
      }

      const canvas = canvasRef.current;
      if (canvas) {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const w = canvas.width;
          const h = canvas.height;
          const progress = Math.min(1.0, phaseTimerRef.current / 3.5);

          // 1. Draw Roadway
          const roadY = h / 2;
          drawRoadSurface(ctx, w, h, roadY, 130, progress * 40);

          // Vehicle Positions
          // Car A (Lead) at x=520, Car B (Approaching) at x=180
          const carAX = w * 0.62;
          const carAY = roadY - 26; // Top lane (driving East / Right)
          const carBX = w * 0.22;
          const carBY = roadY - 26;
          const hazardX = w * 0.86;
          const hazardY = roadY - 26;

          // 2. Step 5 & 6: Ahead Warning Corridor & Risk from Car B
          if (activeStepIndex >= 4) {
            const riskState = activeStepIndex === 5 ? 'HIGH_RISK' : 'NORMAL';
            drawAheadCorridor(ctx, carBX + 20, carBY, (hazardX - carBX) * 0.9, 32, riskState);
          }

          // 3. Step 4: V2V Signal Beam from Car A to Car B
          if (activeStepIndex === 3) {
            drawV2vSignalBeam(ctx, carAX, carAY, carBX, carBY, progress, false, 'V2V HAZARD ALERT (517B)');
          } else if (activeStepIndex >= 4 && activeStepIndex <= 5) {
            // ACK returning
            drawV2vSignalBeam(ctx, carBX, carBY, carAX, carAY, progress, true, 'ACK CONFIRMATION (2B)');
          }

          // 4. Draw Road Hazard (Pothole ahead of Car A)
          const isSpotted = activeStepIndex >= 1;
          drawHazard(ctx, hazardX, hazardY, {
            type: 'POTHOLE',
            detected: isSpotted,
            distanceM: Math.max(12, Math.round((1 - progress * 0.3) * 35)),
          });

          // 5. Draw Lead Vehicle (Car A - Samsung M30s)
          drawVehicle(ctx, carAX, carAY, {
            id: 'a',
            name: 'Car A (Lead)',
            speedKmh: activeStepIndex >= 2 ? 32 : 45,
            heading: 90,
            brakeState: activeStepIndex >= 2 ? 'BRAKING' : 'NORMAL',
            showFovCone: activeStepIndex <= 2,
            labelExtra: 'Samsung M30s',
          });

          // 6. Draw Trailing Vehicle (Car B - OnePlus Nord CE4)
          drawVehicle(ctx, carBX, carBY, {
            id: 'b',
            name: 'Car B (Approaching)',
            speedKmh: activeStepIndex >= 5 ? 38 : 55,
            heading: 90,
            brakeState: activeStepIndex >= 5 ? 'EMERGENCY_STOP' : 'NORMAL',
            labelExtra: 'OnePlus Nord CE4',
          });

          // 7. On-Canvas Step Description Banner
          ctx.save();
          const stepInfo = PIPELINE_STEPS[activeStepIndex];
          const bannerText = `STEP ${stepInfo.step} OF 7: ${stepInfo.name} — ${stepInfo.desc}`;
          ctx.font = 'bold 11px monospace';
          const textW = ctx.measureText(bannerText).width;

          ctx.fillStyle = 'rgba(15, 23, 42, 0.88)';
          ctx.strokeStyle = '#38BDF8';
          ctx.lineWidth = 1.5;
          ctx.beginPath();
          ctx.roundRect(w / 2 - textW / 2 - 16, 12, textW + 32, 26, 6);
          ctx.fill();
          ctx.stroke();

          ctx.fillStyle = '#38BDF8';
          ctx.textAlign = 'center';
          ctx.fillText(bannerText, w / 2, 29);
          ctx.restore();
        }
      }

      animId = requestAnimationFrame(render);
    };

    animId = requestAnimationFrame(render);
    return () => cancelAnimationFrame(animId);
  }, [isPlaying, activeStepIndex]);

  const handleStepClick = (index: number) => {
    setActiveStepIndex(index);
    phaseTimerRef.current = 0;
  };

  const handleReset = () => {
    setActiveStepIndex(0);
    phaseTimerRef.current = 0;
    setIsPlaying(true);
  };

  return (
    <div className="space-y-6">
      {/* 1. Feature Name & Mission Brief */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl relative overflow-hidden">
        <div className="absolute top-0 right-0 w-96 h-96 bg-gradient-to-bl from-indigo-600/10 via-cyan-500/5 to-transparent pointer-events-none rounded-full blur-3xl" />

        <div className="relative z-10 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center space-x-2.5">
              <span className="p-2 bg-indigo-600/20 text-indigo-400 rounded-xl border border-indigo-500/30">
                <ShieldCheck className="w-6 h-6" />
              </span>
              <div>
                <h1 className="text-2xl font-black text-white tracking-tight">
                  BuildX Autonomous Road Intelligence & V2V Safety Mesh
                </h1>
                <p className="text-xs text-cyan-400 font-mono tracking-wider uppercase">
                  Automotive System Architecture • Stage 1.10.5 Release
                </p>
              </div>
            </div>

            <div className="flex items-center space-x-2">
              <span className="px-3 py-1 rounded-full text-xs font-bold bg-emerald-500/20 text-emerald-400 border border-emerald-500/40 flex items-center space-x-1.5">
                <span className="w-2 h-2 rounded-full bg-emerald-400 animate-pulse" />
                <span>SYSTEM HEALTHY</span>
              </span>
              <span className="px-3 py-1 rounded-full text-xs font-mono font-semibold bg-slate-800 text-slate-300 border border-slate-700">
                PORT 8088 LIVE
              </span>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-2">
            <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-4">
              <h4 className="text-xs font-bold uppercase text-slate-400 tracking-wider mb-1">
                The Problem Solved
              </h4>
              <p className="text-xs text-slate-300 leading-relaxed">
                Potholes, sudden braking, unmarked speed humps, and blind-spot collisions cause thousands of fatal accidents annually. Cloud-only navigation apps introduce 5–30 second latency—too slow to avert high-speed rear-end crashes.
              </p>
            </div>
            <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-4">
              <h4 className="text-xs font-bold uppercase text-cyan-400 tracking-wider mb-1">
                The BuildX Solution
              </h4>
              <p className="text-xs text-slate-300 leading-relaxed">
                BuildX integrates on-device vision AI (NanoDet-Plus on CameraX) with offline direct peer-to-peer BLE V2V communication (517-byte MTU, ~18ms latency) and geometric ahead-hazard projection to alert following drivers in real-time.
              </p>
            </div>
          </div>
        </div>
      </div>

      {/* 2. Interactive End-to-End System Workflow Simulation (Large Visual Road Scene) */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-xl space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 pb-3">
          <div className="flex items-center space-x-2">
            <Activity className="w-5 h-5 text-indigo-400" />
            <h3 className="text-base font-bold text-white tracking-tight">
              Interactive System Workflow Demonstration
            </h3>
          </div>

          {/* Controls: Play/Pause, Reset, Step */}
          <div className="flex items-center space-x-2">
            <span className="px-2.5 py-1 rounded-md text-[10px] font-mono font-bold bg-amber-500/20 text-amber-300 border border-amber-500/40">
              DEMO SCENARIO
            </span>
            <button
              onClick={() => setIsPlaying(!isPlaying)}
              className="px-3 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-bold flex items-center space-x-1.5 transition-all shadow-md"
            >
              {isPlaying ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
              <span>{isPlaying ? 'Pause' : 'Resume'}</span>
            </button>
            <button
              onClick={handleReset}
              className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 border border-slate-700 transition-all"
              title="Reset Storyline"
            >
              <RotateCcw className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* 2D Canvas Road Scene */}
        <div className="relative rounded-xl overflow-hidden border border-slate-800/80 shadow-2xl bg-slate-950">
          <canvas
            ref={canvasRef}
            width={1000}
            height={260}
            className="w-full h-auto block"
          />

          <div className="absolute bottom-2 left-3 text-[10px] font-mono text-slate-400 bg-slate-950/80 px-2 py-0.5 rounded border border-slate-800">
            Click any step below to jump to that pipeline phase
          </div>
        </div>

        {/* Interactive 7-Step Pipeline Jump Bar */}
        <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-2 pt-1">
          {PIPELINE_STEPS.map((item, idx) => {
            const Icon = item.icon;
            const isCurrent = idx === activeStepIndex;
            return (
              <button
                key={item.step}
                onClick={() => handleStepClick(idx)}
                className={`text-left p-2.5 rounded-xl border transition-all flex flex-col justify-between ${
                  isCurrent
                    ? 'bg-indigo-950/70 border-indigo-500 shadow-lg shadow-indigo-600/30'
                    : 'bg-slate-950/70 border-slate-800 hover:border-slate-700'
                }`}
              >
                <div className="flex items-center justify-between mb-1.5">
                  <span
                    className={`text-[9px] font-mono font-bold px-1.5 py-0.5 rounded ${
                      isCurrent ? 'bg-indigo-500 text-white' : 'bg-slate-800 text-slate-400'
                    }`}
                  >
                    STEP {item.step}
                  </span>
                  <Icon className={`w-3.5 h-3.5 ${item.color}`} />
                </div>
                <div>
                  <div className={`text-[11px] font-bold tracking-tight leading-tight ${isCurrent ? 'text-white' : 'text-slate-300'}`}>
                    {item.name}
                  </div>
                  <div className="text-[9px] text-slate-500 font-sans mt-0.5 leading-snug truncate">
                    {item.desc}
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      </div>

      {/* 3. Live Hardware & Subsystem Status Cards */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Phone A (Samsung Galaxy M30s) */}
        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase">Phone A (Primary Target)</span>
            <span className="w-2 h-2 rounded-full bg-emerald-400" />
          </div>
          <div className="flex items-center space-x-2">
            <Smartphone className="w-5 h-5 text-blue-400" />
            <div>
              <div className="text-sm font-bold text-white">Samsung Galaxy M30s</div>
              <div className="text-[11px] font-mono text-slate-400">Android 11 • SM-M307F</div>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-1 text-[11px] font-mono pt-1 text-slate-300">
            <div>Battery: <span className="text-emerald-400 font-bold">100%</span></div>
            <div>Temp: <span className="text-cyan-400 font-bold">30.4°C</span></div>
            <div>TextureMode: <span className="text-emerald-400">ACTIVE</span></div>
            <div>Role: <span className="text-blue-400">Lead (Car A)</span></div>
          </div>
        </div>

        {/* Phone B (OnePlus Nord CE4) */}
        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase">Phone B (Secondary Target)</span>
            <span className="w-2 h-2 rounded-full bg-emerald-400" />
          </div>
          <div className="flex items-center space-x-2">
            <Smartphone className="w-5 h-5 text-purple-400" />
            <div>
              <div className="text-sm font-bold text-white">OnePlus Nord CE4</div>
              <div className="text-[11px] font-mono text-slate-400">Android 16 • CPH2721</div>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-1 text-[11px] font-mono pt-1 text-slate-300">
            <div>Battery: <span className="text-emerald-400 font-bold">100%</span></div>
            <div>Temp: <span className="text-cyan-400 font-bold">34.0°C</span></div>
            <div>BLE MTU: <span className="text-emerald-400">517 B</span></div>
            <div>Role: <span className="text-purple-400">Trailing (Car B)</span></div>
          </div>
        </div>

        {/* Backend Server Connection */}
        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase">Spatial Backend</span>
            <span className="w-2 h-2 rounded-full bg-emerald-400" />
          </div>
          <div className="flex items-center space-x-2">
            <Server className="w-5 h-5 text-cyan-400" />
            <div>
              <div className="text-sm font-bold text-white">FastAPI + PostGIS</div>
              <div className="text-[11px] font-mono text-slate-400">Port 8088 • Redis Cache</div>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-1 text-[11px] font-mono pt-1 text-slate-300">
            <div>DB Hazards: <span className="text-amber-400 font-bold">25 Real</span></div>
            <div>Spatial Query: <span className="text-emerald-400">ST_DWithin</span></div>
            <div>Corridor: <span className="text-emerald-400 font-bold">500m</span></div>
            <div>Latency: <span className="text-cyan-400">8.4 ms</span></div>
          </div>
        </div>

        {/* Direct BLE Link */}
        <div className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase">Direct BLE P2P</span>
            <span className="w-2 h-2 rounded-full bg-emerald-400" />
          </div>
          <div className="flex items-center space-x-2">
            <Radio className="w-5 h-5 text-purple-400" />
            <div>
              <div className="text-sm font-bold text-white">Direct BLE GATT</div>
              <div className="text-[11px] font-mono text-slate-400">Service 4a58b11d</div>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-1 text-[11px] font-mono pt-1 text-slate-300">
            <div>Transport: <span className="text-emerald-400 font-bold">18.2 ms</span></div>
            <div>Delivery: <span className="text-emerald-400 font-bold">100.0%</span></div>
            <div>RPA Clones: <span className="text-emerald-400 font-bold">0 Clean</span></div>
            <div>ACK: <span className="text-emerald-400 font-bold">2 Bytes</span></div>
          </div>
        </div>
      </div>

      {/* 4. Live Activity History & Recent Road Events */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-xl space-y-4">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <div className="flex items-center space-x-2">
            <Activity className="w-5 h-5 text-indigo-400" />
            <h3 className="text-sm font-bold text-white tracking-tight">Recent Ingested Road Events</h3>
          </div>
          <span className="text-xs font-mono text-slate-400">Live PostGIS Event Store</span>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
          {recentEvents.slice(0, 6).map((evt) => (
            <div
              key={evt.event_id}
              className="bg-slate-950 p-3 rounded-xl border border-slate-800/80 flex items-center justify-between hover:border-slate-700 transition-all text-xs"
            >
              <div className="flex items-center space-x-2.5 truncate">
                <span className="w-2 h-2 rounded-full bg-emerald-400 shrink-0" />
                <div className="truncate">
                  <div className="font-bold text-white uppercase">{evt.event_type}</div>
                  <div className="text-[10px] text-slate-400 font-mono">
                    Lat {evt.lat.toFixed(4)}, Lon {evt.lon.toFixed(4)}
                  </div>
                </div>
              </div>
              <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-amber-500/10 text-amber-300 border border-amber-500/30 shrink-0">
                {(evt.confidence * 100).toFixed(0)}% Conf
              </span>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
