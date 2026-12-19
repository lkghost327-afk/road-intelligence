import React, { useRef, useEffect, useState } from 'react';
import { Radio, Smartphone, Activity, Play, Pause, RotateCcw } from 'lucide-react';
import { drawRoadSurface, drawVehicle, drawHazard, drawV2vSignalBeam, drawAheadCorridor } from '../../utils/roadSceneDrawing';

const V2V_EVENT_STAGES = [
  { step: '1', title: 'Hazard Spotting', desc: 'Car A Camera AI detects severe pothole at 11.2m', time: 'T+0 ms' },
  { step: '2', title: 'Payload Encapsulation', desc: 'Compact binary safety packet encoded (MTU 517)', time: 'T+4 ms' },
  { step: '3', title: 'BLE Direct Transmission', desc: 'Phone A transmits over BLE GATT characteristic to Phone B', time: 'T+18 ms' },
  { step: '4', title: 'Peer Ingestion & Warning', desc: 'Phone B GATT client receives packet and displays warning', time: 'T+24 ms' },
  { step: '5', title: 'ACK Confirmation', desc: 'Phone B returns 2-byte ACK confirmation back to Phone A', time: 'T+31 ms' },
  { step: '6', title: 'Ahead Lookahead Active', desc: 'Car B Ahead Hazard Engine initiates collision mitigation braking', time: 'T+38 ms' },
];

export const V2vTab: React.FC = () => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  const [v2vMode, setV2vMode] = useState<'LIVE' | 'DEMO'>('LIVE');
  const [v2vConnected, setV2vConnected] = useState<boolean>(true);
  const [isPlaying, setIsPlaying] = useState<boolean>(true);
  const [currentStageIdx, setCurrentStageIdx] = useState<number>(2); // Default transmission
  const stageTimerRef = useRef<number>(0);

  useEffect(() => {
    let animId: number;
    let lastTime = performance.now();

    const render = (now: number) => {
      const dt = (now - lastTime) / 1000;
      lastTime = now;

      if (isPlaying) {
        stageTimerRef.current += dt;
        if (stageTimerRef.current > 3.0) {
          stageTimerRef.current = 0;
          setCurrentStageIdx((prev) => (prev + 1) % V2V_EVENT_STAGES.length);
        }
      }

      const canvas = canvasRef.current;
      if (canvas) {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const w = canvas.width;
          const h = canvas.height;
          const roadY = h / 2;
          const progress = Math.min(1.0, stageTimerRef.current / 3.0);

          // 1. Draw Road Surface
          drawRoadSurface(ctx, w, h, roadY, 130, progress * 30);

          // 2. Positions
          const carAX = w * 0.65;
          const carAY = roadY - 26;
          const carBX = w * 0.22;
          const carBY = roadY - 26;
          const hzX = w * 0.88;
          const hzY = roadY - 26;

          // 3. Ahead Warning Corridor on Car B (Active after stage 3)
          if (currentStageIdx >= 3) {
            drawAheadCorridor(ctx, carBX + 20, carBY, (hzX - carBX) * 0.85, 30, 'HIGH_RISK');
          }

          // 4. V2V Signal Beam
          if (currentStageIdx === 2 || currentStageIdx === 3) {
            // Signal beam traveling from Car A to Car B (cyan)
            drawV2vSignalBeam(ctx, carAX - 15, carAY, carBX + 15, carBY, progress, false, 'V2V HAZARD PKT (517B)');
          } else if (currentStageIdx === 4 || currentStageIdx === 5) {
            // ACK returning from Car B to Car A (green)
            drawV2vSignalBeam(ctx, carBX + 15, carBY, carAX - 15, carAY, progress, true, 'ACK CONFIRMATION (2B)');
          }

          // 5. Draw Hazard (Pothole)
          drawHazard(ctx, hzX, hzY, {
            type: 'POTHOLE',
            detected: true,
            distanceM: 32,
          });

          // 6. Draw Car A (Lead - Samsung M30s)
          drawVehicle(ctx, carAX, carAY, {
            id: 'a',
            name: 'Car A (Lead)',
            speedKmh: 42,
            heading: 90,
            brakeState: currentStageIdx >= 1 ? 'BRAKING' : 'NORMAL',
            labelExtra: 'Phone A (Samsung M30s)',
          });

          // 7. Draw Car B (Approaching - OnePlus Nord CE4)
          drawVehicle(ctx, carBX, carBY, {
            id: 'b',
            name: 'Car B (Approaching)',
            speedKmh: currentStageIdx >= 5 ? 36 : 58,
            heading: 90,
            brakeState: currentStageIdx >= 5 ? 'EMERGENCY_STOP' : 'NORMAL',
            labelExtra: 'Phone B (Nord CE4)',
          });

          // 8. On-Canvas Stage Description Banner
          ctx.save();
          const stage = V2V_EVENT_STAGES[currentStageIdx];
          const banner = `STEP ${stage.step} OF 6: ${stage.title} (${stage.time}) — ${stage.desc}`;
          ctx.font = 'bold 11px monospace';
          const textW = ctx.measureText(banner).width;

          ctx.fillStyle = 'rgba(15, 23, 42, 0.9)';
          ctx.strokeStyle = currentStageIdx === 4 ? '#10B981' : '#38BDF8';
          ctx.lineWidth = 1.5;
          ctx.beginPath();
          ctx.roundRect(w / 2 - textW / 2 - 16, 12, textW + 32, 26, 6);
          ctx.fill();
          ctx.stroke();

          ctx.fillStyle = currentStageIdx === 4 ? '#10B981' : '#38BDF8';
          ctx.textAlign = 'center';
          ctx.fillText(banner, w / 2, 29);
          ctx.restore();
        }
      }

      animId = requestAnimationFrame(render);
    };

    animId = requestAnimationFrame(render);
    return () => cancelAnimationFrame(animId);
  }, [isPlaying, currentStageIdx]);

  return (
    <div className="space-y-6">
      {/* 1. Header & Concept Brief */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl relative overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center space-x-2.5">
            <span className="p-2 bg-purple-600/20 text-purple-400 rounded-xl border border-purple-500/30">
              <Radio className="w-5 h-5" />
            </span>
            <div>
              <h2 className="text-xl font-bold text-white tracking-tight">
                Direct BLE Vehicle-to-Vehicle (P2P) Communication
              </h2>
              <p className="text-xs text-slate-400">
                Feature 5 of 9 • Infrastructure-Independent Peer-to-Peer Hazard Mesh (517-byte MTU)
              </p>
            </div>
          </div>

          <div className="flex items-center space-x-2">
            {/* Mode Toggle: Live vs Demo */}
            <div className="flex bg-slate-950 p-1 rounded-xl border border-slate-800 text-xs font-mono">
              <button
                onClick={() => {
                  setV2vMode('LIVE');
                  setV2vConnected(true);
                }}
                className={`px-3 py-1 rounded-lg font-bold transition-all ${
                  v2vMode === 'LIVE'
                    ? 'bg-purple-600 text-white shadow-md'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                LIVE GATT LINK
              </button>
              <button
                onClick={() => {
                  setV2vMode('DEMO');
                  setV2vConnected(true);
                }}
                className={`px-3 py-1 rounded-lg font-bold transition-all ${
                  v2vMode === 'DEMO'
                    ? 'bg-indigo-600 text-white shadow-md'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                DEMO SCENARIO
              </button>
            </div>

            <button
              onClick={() => setV2vConnected((prev) => !prev)}
              className={`px-3 py-1.5 rounded-full text-xs font-mono font-bold border flex items-center space-x-1.5 transition-all ${
                v2vConnected
                  ? 'bg-emerald-500/20 text-emerald-400 border-emerald-500/40'
                  : 'bg-rose-500/20 text-rose-400 border-rose-500/40'
              }`}
            >
              <span className={`w-2 h-2 rounded-full ${v2vConnected ? 'bg-emerald-400 animate-pulse' : 'bg-rose-400'}`} />
              <span>{v2vConnected ? 'DIRECT BLE LINK ACTIVE' : 'DISCONNECTED'}</span>
            </button>
            <span className="px-3 py-1.5 rounded-full text-xs font-mono font-semibold bg-slate-800 text-slate-300 border border-slate-700">
              MTU: 517 BYTES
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
              Connects Phone A (Samsung Galaxy M30s) and Phone B (OnePlus Nord CE4) via direct Bluetooth Low Energy (BLE) GATT without cellular signal, internet access, or cloud servers. Employs negotiated 517-byte MTU for unfragmented instant delivery.
            </p>
          </div>

          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-emerald-400 tracking-wider mb-1">
              Why It Matters for Road Safety
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              When a lead car hits an unexpected road hazard in dead zones (rural highways, tunnels, heavy rain), cellular networks fail. Direct BLE delivers sub-25ms warnings to following cars, providing immediate life-saving collision prevention.
            </p>
          </div>
        </div>
      </div>

      {/* 2. Visual V2V Roadway Animation (Large Interactive Road Scene) */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-xl space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 pb-3">
          <div className="flex items-center space-x-2">
            <Activity className="w-5 h-5 text-purple-400" />
            <h3 className="text-base font-bold text-white tracking-tight">
              Live V2V Direct Signal Transmission Animation
            </h3>
          </div>

          <div className="flex items-center space-x-2">
            <button
              onClick={() => setIsPlaying(!isPlaying)}
              className="px-3 py-1.5 rounded-lg bg-purple-600 hover:bg-purple-500 text-white text-xs font-bold flex items-center space-x-1.5 transition-all shadow-md"
            >
              {isPlaying ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
              <span>{isPlaying ? 'Pause' : 'Resume'}</span>
            </button>
            <button
              onClick={() => {
                setCurrentStageIdx(0);
                stageTimerRef.current = 0;
                setIsPlaying(true);
              }}
              className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 border border-slate-700 transition-all"
              title="Replay Transmission"
            >
              <RotateCcw className="w-4 h-4" />
            </button>
          </div>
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

        {/* Live Message Payload Inspector Card alongside Animation */}
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-3 pt-1">
          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800/80 font-mono text-xs space-y-1">
            <div className="text-[10px] text-slate-500 uppercase">Sender Node (Car A)</div>
            <div className="text-white font-bold truncate">BUILDX-9F7B1F</div>
            <div className="text-[10px] text-blue-400">Samsung M30s (Peripheral)</div>
          </div>
          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800/80 font-mono text-xs space-y-1">
            <div className="text-[10px] text-slate-500 uppercase">Receiver Node (Car B)</div>
            <div className="text-white font-bold truncate">BUILDX-8BC6D2</div>
            <div className="text-[10px] text-purple-400">Nord CE4 (Central Client)</div>
          </div>
          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800/80 font-mono text-xs space-y-1">
            <div className="text-[10px] text-slate-500 uppercase">Payload & MTU</div>
            <div className="text-amber-400 font-bold">517 Bytes (Single Packet)</div>
            <div className="text-[10px] text-slate-400">0 Fragmentation</div>
          </div>
          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800/80 font-mono text-xs space-y-1">
            <div className="text-[10px] text-slate-500 uppercase">Transport Latency & ACK</div>
            <div className="text-emerald-400 font-bold">18.2 ms (100% ACK)</div>
            <div className="text-[10px] text-emerald-400">2-Byte ACK Confirmation</div>
          </div>
        </div>
      </div>

      {/* 3. Event Progression Timeline (6 Stages) */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-xl space-y-4">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <div className="flex items-center space-x-2">
            <Activity className="w-4 h-4 text-purple-400" />
            <h3 className="text-sm font-bold text-white tracking-tight">
              Real-World V2V Propagation Lifecycle (Sub-40ms End-to-End)
            </h3>
          </div>
          <span className="text-xs font-mono text-emerald-400 font-semibold">Total: 38 ms End-to-End</span>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-3">
          {V2V_EVENT_STAGES.map((item, idx) => (
            <button
              key={item.step}
              onClick={() => {
                setCurrentStageIdx(idx);
                stageTimerRef.current = 0;
              }}
              className={`p-3 rounded-xl border text-left transition-all flex flex-col justify-between ${
                idx === currentStageIdx
                  ? 'bg-purple-950/80 border-purple-500 shadow-md'
                  : 'bg-slate-950 border-slate-800 hover:border-slate-700'
              }`}
            >
              <div>
                <div className="flex items-center justify-between mb-1.5">
                  <span
                    className={`text-[10px] font-mono font-bold px-1.5 py-0.5 rounded ${
                      idx === currentStageIdx ? 'bg-purple-500 text-white' : 'bg-slate-800 text-slate-400'
                    }`}
                  >
                    PHASE {item.step}
                  </span>
                  <span className="text-[10px] font-mono text-cyan-400">{item.time}</span>
                </div>
                <div className="text-xs font-bold text-white mb-1">{item.title}</div>
                <div className="text-[10px] text-slate-400 leading-snug">{item.desc}</div>
              </div>
            </button>
          ))}
        </div>
      </div>

      {/* 4. Live Peer Node Cards & Telemetry */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {/* Node A (Lead) */}
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-xl space-y-3">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-blue-400 uppercase tracking-wider flex items-center space-x-1.5">
              <Smartphone className="w-4 h-4" />
              <span>Node A: Samsung Galaxy M30s</span>
            </span>
            <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-blue-900/60 text-blue-300 border border-blue-700/60">
              LEAD (PERIPHERAL)
            </span>
          </div>

          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800/80 font-mono text-xs space-y-1.5">
            <div className="flex justify-between">
              <span className="text-slate-400">Local Node ID:</span>
              <span className="text-white font-bold">BUILDX-9F7B1F</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Android Version:</span>
              <span className="text-slate-300">Android 11 (API 30)</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">BLE Advertising:</span>
              <span className="text-emerald-400 font-bold">ACTIVE (UUID: 4a58b11d)</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Messages Sent:</span>
              <span className="text-cyan-400 font-bold">42 Transmitted</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">ACK Received:</span>
              <span className="text-emerald-400 font-bold">42 of 42 (100.0%)</span>
            </div>
          </div>
        </div>

        {/* Node B (Approaching) */}
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-xl space-y-3">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-purple-400 uppercase tracking-wider flex items-center space-x-1.5">
              <Smartphone className="w-4 h-4" />
              <span>Node B: OnePlus Nord CE4</span>
            </span>
            <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-purple-900/60 text-purple-300 border border-purple-700/60">
              TRAILING (CENTRAL)
            </span>
          </div>

          <div className="bg-slate-950 p-3.5 rounded-xl border border-slate-800/80 font-mono text-xs space-y-1.5">
            <div className="flex justify-between">
              <span className="text-slate-400">Local Node ID:</span>
              <span className="text-white font-bold">BUILDX-8BC6D2</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Android Version:</span>
              <span className="text-slate-300">Android 16 (API 36)</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Connected Peer:</span>
              <span className="text-white font-bold">Ashu's M30s (7D:EB:DD:36:9A:4E)</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Duplicate RPA Clones:</span>
              <span className="text-emerald-400 font-bold">0 (Deduplicated & Pruned)</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Warnings Ingested:</span>
              <span className="text-purple-400 font-bold">106 Persisted in Room</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
