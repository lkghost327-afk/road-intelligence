import React, { useRef, useEffect, useState } from 'react';
import { Camera, Cpu, AlertCircle, Play, Pause, ShieldCheck, Eye } from 'lucide-react';
import { drawRoadSurface, drawVehicle, drawHazard, drawCameraBoundingBox } from '../../utils/roadSceneDrawing';

interface DetectionSample {
  id: string;
  trackingId: string;
  hazardType: string;
  confidence: number;
  distanceM: number;
  latencyMs: number;
  isConfirmed: boolean;
  frameHits: string;
  source: string;
  timestamp: string;
  box: { xMin: number; yMin: number; xMax: number; yMax: number };
}

const SAMPLE_DETECTIONS: DetectionSample[] = [
  {
    id: 'det_1',
    trackingId: 'TRK-042',
    hazardType: 'POTHOLE',
    confidence: 0.84,
    distanceM: 11.2,
    latencyMs: 58,
    isConfirmed: true,
    frameHits: '2 of 2 frames (CONFIRMED)',
    source: 'CAMERA_AI (Phone A Samsung M30s)',
    timestamp: '2026-11-05 06:48:12 UTC',
    box: { xMin: 0.38, yMin: 0.52, xMax: 0.62, yMax: 0.76 },
  },
  {
    id: 'det_2',
    trackingId: 'TRK-089',
    hazardType: 'SPEED_BREAKER',
    confidence: 0.79,
    distanceM: 18.5,
    latencyMs: 64,
    isConfirmed: true,
    frameHits: '3 of 3 frames (CONFIRMED)',
    source: 'CAMERA_AI (Phone A Samsung M30s)',
    timestamp: '2026-11-05 06:45:30 UTC',
    box: { xMin: 0.22, yMin: 0.44, xMax: 0.78, yMax: 0.62 },
  },
  {
    id: 'det_3',
    trackingId: 'TRK-104',
    hazardType: 'ALLIGATOR_CRACK',
    confidence: 0.72,
    distanceM: 6.8,
    latencyMs: 52,
    isConfirmed: true,
    frameHits: '2 of 2 frames (CONFIRMED)',
    source: 'CAMERA_AI (Phone B OnePlus Nord CE4)',
    timestamp: '2026-11-05 06:52:48 UTC',
    box: { xMin: 0.28, yMin: 0.58, xMax: 0.72, yMax: 0.88 },
  },
];

export const CameraAiTab: React.FC = () => {
  const [cameraMode, setCameraMode] = useState<'LIVE' | 'DEMO'>('LIVE');
  const [cameraState, setCameraState] = useState<'ACTIVE' | 'DISCONNECTED'>('ACTIVE');
  const [selectedIdx, setSelectedIdx] = useState<number>(0);
  const [isPlaying, setIsPlaying] = useState<boolean>(true);

  const activeDet = SAMPLE_DETECTIONS[selectedIdx];

  // Visual Canvases
  const windshieldCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const topDownCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const animTimeRef = useRef<number>(0);

  // 1. Windshield Perspective Visualizer
  useEffect(() => {
    let animId: number;
    let lastTime = performance.now();

    const render = (now: number) => {
      const dt = (now - lastTime) / 1000;
      lastTime = now;

      if (isPlaying) {
        animTimeRef.current += dt;
      }

      // Render Windshield Camera View (Driver Perspective)
      const canvas = windshieldCanvasRef.current;
      if (canvas && cameraState === 'ACTIVE') {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const w = canvas.width;
          const h = canvas.height;
          const t = animTimeRef.current;

          // Sky / Distant Horizon
          ctx.fillStyle = '#0F172A';
          ctx.fillRect(0, 0, w, h * 0.4);

          // Ground / Roadway (Asphalt perspective trapezoid)
          ctx.fillStyle = '#111827';
          ctx.beginPath();
          ctx.moveTo(w * 0.42, h * 0.4);
          ctx.lineTo(w * 0.58, h * 0.4);
          ctx.lineTo(w * 0.95, h);
          ctx.lineTo(w * 0.05, h);
          ctx.closePath();
          ctx.fill();

          // Green Grass Shoulders
          ctx.fillStyle = '#064E3B';
          ctx.beginPath();
          ctx.moveTo(0, h * 0.4);
          ctx.lineTo(w * 0.42, h * 0.4);
          ctx.lineTo(w * 0.05, h);
          ctx.lineTo(0, h);
          ctx.closePath();
          ctx.fill();

          ctx.beginPath();
          ctx.moveTo(w, h * 0.4);
          ctx.lineTo(w * 0.58, h * 0.4);
          ctx.lineTo(w * 0.95, h);
          ctx.lineTo(w, h);
          ctx.closePath();
          ctx.fill();

          // Center Line (Yellow dashed receding in perspective)
          ctx.strokeStyle = '#FACC15';
          ctx.lineWidth = 2.5;
          ctx.setLineDash([12, 10]);
          ctx.lineDashOffset = -(t * 60) % 22;
          ctx.beginPath();
          ctx.moveTo(w * 0.5, h * 0.4);
          ctx.lineTo(w * 0.5, h);
          ctx.stroke();
          ctx.setLineDash([]);

          // White Edge Lines
          ctx.strokeStyle = '#F9FAFB';
          ctx.lineWidth = 2;
          ctx.beginPath();
          ctx.moveTo(w * 0.42, h * 0.4);
          ctx.lineTo(w * 0.05, h);
          ctx.moveTo(w * 0.58, h * 0.4);
          ctx.lineTo(w * 0.95, h);
          ctx.stroke();

          // Camera Optical Scanning Beam
          const scanY = h * 0.42 + ((Math.sin(t * 3) + 1) / 2) * (h * 0.55);
          ctx.strokeStyle = 'rgba(56, 189, 248, 0.4)';
          ctx.lineWidth = 1.5;
          ctx.beginPath();
          ctx.moveTo(w * 0.1, scanY);
          ctx.lineTo(w * 0.9, scanY);
          ctx.stroke();

          // ADAS Target Bounding Box on Road Defect
          const box = activeDet.box;
          const boxLeft = box.xMin * w;
          const boxTop = box.yMin * h;
          const boxW = (box.xMax - box.xMin) * w;
          const boxH = (box.yMax - box.yMin) * h;

          drawCameraBoundingBox(
            ctx,
            boxLeft + boxW / 2,
            boxTop + boxH / 2,
            boxW,
            boxH,
            activeDet.hazardType,
            activeDet.confidence,
            activeDet.trackingId,
            activeDet.isConfirmed
          );

          // HUD Windshield Watermark
          ctx.fillStyle = 'rgba(148, 163, 184, 0.6)';
          ctx.font = '10px monospace';
          ctx.fillText(`CAMERAX • ${activeDet.source} • LATENCY ${activeDet.latencyMs}ms`, 16, 22);
        }
      }

      // Render Top-Down Road Context
      const topCanvas = topDownCanvasRef.current;
      if (topCanvas) {
        const ctx = topCanvas.getContext('2d');
        if (ctx) {
          const w = topCanvas.width;
          const h = topCanvas.height;
          const t = animTimeRef.current;

          // Roadway surface
          const roadY = h / 2;
          drawRoadSurface(ctx, w, h, roadY, 110, t * 50);

          // Car A (Lead) with forward camera vision cone
          const carX = w * 0.28;
          const carY = roadY - 22;
          const hzX = w * 0.72;

          drawVehicle(ctx, carX, carY, {
            id: 'a',
            name: 'Car A (Lead)',
            speedKmh: 45,
            heading: 90,
            showFovCone: true,
            labelExtra: 'Phone A CameraX Active',
          });

          // Hazard on road
          drawHazard(ctx, hzX, carY, {
            type: activeDet.hazardType,
            detected: true,
            distanceM: activeDet.distanceM,
          });

          // Distance Connector Line from Car A front bumper to Hazard
          ctx.save();
          ctx.strokeStyle = '#38BDF8';
          ctx.lineWidth = 1.5;
          ctx.setLineDash([4, 4]);
          ctx.beginPath();
          ctx.moveTo(carX + 24, carY);
          ctx.lineTo(hzX - 16, carY);
          ctx.stroke();
          ctx.setLineDash([]);

          // Distance Pill
          const midX = (carX + 24 + hzX - 16) / 2;
          ctx.fillStyle = '#0F172A';
          ctx.strokeStyle = '#38BDF8';
          ctx.lineWidth = 1.2;
          ctx.beginPath();
          ctx.roundRect(midX - 32, carY - 22, 64, 16, 4);
          ctx.fill();
          ctx.stroke();

          ctx.fillStyle = '#38BDF8';
          ctx.font = 'bold 9px monospace';
          ctx.textAlign = 'center';
          ctx.fillText(`ADAS: ${activeDet.distanceM.toFixed(1)}m`, midX, carY - 11);
          ctx.restore();
        }
      }

      animId = requestAnimationFrame(render);
    };

    animId = requestAnimationFrame(render);
    return () => cancelAnimationFrame(animId);
  }, [cameraState, activeDet, isPlaying]);

  return (
    <div className="space-y-6">
      {/* 1. Header & Concept Brief */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl relative overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center space-x-2.5">
            <span className="p-2 bg-indigo-600/20 text-indigo-400 rounded-xl border border-indigo-500/30">
              <Camera className="w-5 h-5" />
            </span>
            <div>
              <h2 className="text-xl font-bold text-white tracking-tight">
                On-Device Vision AI (NanoDet-Plus ONNX Runtime Mobile)
              </h2>
              <p className="text-xs text-slate-400">
                Feature 4 of 9 • Real-time Optical Road Hazard Detection & Temporal Confirmation Engine
              </p>
            </div>
          </div>

          <div className="flex items-center space-x-2">
            {/* Mode Switch: Live vs Demo */}
            <div className="flex bg-slate-950 p-1 rounded-xl border border-slate-800 text-xs font-mono">
              <button
                onClick={() => {
                  setCameraMode('LIVE');
                  setCameraState('ACTIVE');
                }}
                className={`px-3 py-1 rounded-lg font-bold transition-all ${
                  cameraMode === 'LIVE'
                    ? 'bg-emerald-600 text-white shadow-md'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                LIVE DEVICE
              </button>
              <button
                onClick={() => {
                  setCameraMode('DEMO');
                  setCameraState('ACTIVE');
                }}
                className={`px-3 py-1 rounded-lg font-bold transition-all ${
                  cameraMode === 'DEMO'
                    ? 'bg-indigo-600 text-white shadow-md'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                DEMO REPLAY
              </button>
            </div>

            {/* Connection Toggle */}
            <button
              onClick={() => setCameraState((prev) => (prev === 'ACTIVE' ? 'DISCONNECTED' : 'ACTIVE'))}
              className={`px-3 py-1.5 rounded-full text-xs font-mono font-bold border flex items-center space-x-1.5 transition-all ${
                cameraState === 'ACTIVE'
                  ? 'bg-emerald-500/20 text-emerald-400 border-emerald-500/40'
                  : 'bg-rose-500/20 text-rose-400 border-rose-500/40'
              }`}
              title="Toggle Simulated Physical Camera Link"
            >
              <span className={`w-2 h-2 rounded-full ${cameraState === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-rose-400'}`} />
              <span>{cameraState === 'ACTIVE' ? 'CAMERAX ACTIVE' : 'CAMERA DISCONNECTED'}</span>
            </button>
          </div>
        </div>

        {/* What it does & Why it matters cards */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-4">
          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-slate-400 tracking-wider mb-1">
              What It Does
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Processes real-time camera frames at 2–5 FPS using an INT8-quantized NanoDet-Plus M320 neural network executing locally on the phone CPU via ONNX Runtime Mobile. Emits bounding boxes, class labels, and geometric ADAS distance estimates without internet connectivity.
            </p>
          </div>

          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-emerald-400 tracking-wider mb-1">
              Why It Matters for Road Safety
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Optical sensing spots hazards 20–40 meters before the tires impact them, preventing rim damage, sudden swerving into oncoming traffic, and high-speed two-wheeler spills. Temporal tracking suppresses single-frame headlight glare and puddle false alarms.
            </p>
          </div>
        </div>
      </div>

      {/* 2. Visualizer: Live Camera HUD & Top-Down Road Context */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Left: Windshield Camera HUD View (55-60% width) */}
        <div className="lg:col-span-7 bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-2xl flex flex-col justify-between space-y-4">
          <div className="flex items-center justify-between border-b border-slate-800 pb-3">
            <div className="flex items-center space-x-2">
              <Eye className="w-4 h-4 text-emerald-400" />
              <h3 className="text-sm font-bold text-white tracking-tight">
                Windshield Camera Optical Detection View (NanoDet-Plus M320 INT8)
              </h3>
            </div>

            <div className="flex items-center space-x-2">
              <button
                onClick={() => setIsPlaying(!isPlaying)}
                className="p-1 rounded bg-slate-800 text-slate-300 hover:text-white"
                title={isPlaying ? 'Pause Feed' : 'Resume Feed'}
              >
                {isPlaying ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
              </button>
            </div>
          </div>

          {/* Windshield Viewfinder Canvas */}
          <div className="relative rounded-xl overflow-hidden border border-slate-800 bg-slate-950 shadow-inner">
            {cameraState === 'DISCONNECTED' ? (
              <div className="h-64 flex flex-col items-center justify-center p-6 text-center space-y-3">
                <AlertCircle className="w-10 h-10 text-rose-500 animate-bounce" />
                <div>
                  <div className="text-sm font-bold text-white uppercase tracking-wider">
                    CAMERA DISCONNECTED
                  </div>
                  <p className="text-xs text-slate-400 max-w-sm mt-1">
                    No physical camera frames received over USB ADB. Connect Phone A (Samsung Galaxy M30s) or switch to labelled Demo Replay.
                  </p>
                </div>
                <button
                  onClick={() => {
                    setCameraMode('DEMO');
                    setCameraState('ACTIVE');
                  }}
                  className="px-4 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-bold transition-all shadow-md"
                >
                  Switch to Demo Model Replay
                </button>
              </div>
            ) : (
              <canvas
                ref={windshieldCanvasRef}
                width={640}
                height={260}
                className="w-full h-auto block"
              />
            )}
          </div>

          {/* Top-Down Road Context Canvas */}
          <div className="rounded-xl overflow-hidden border border-slate-800/80 bg-slate-950">
            <div className="px-3 py-1.5 bg-slate-950 border-b border-slate-800 flex items-center justify-between text-[10px] font-mono text-slate-400">
              <span>OVERHEAD SENSOR FOV CONTEXT (Car A Forward Optical Cone)</span>
              <span className="text-emerald-400 font-bold">2 FPS • 38m Range</span>
            </div>
            <canvas
              ref={topDownCanvasRef}
              width={640}
              height={140}
              className="w-full h-auto block"
            />
          </div>
        </div>

        {/* Right: Model Telemetry & Temporal Confirmation Stepper */}
        <div className="lg:col-span-5 space-y-4">
          {/* Target Sample Switcher */}
          <div className="bg-slate-900 border border-slate-800 rounded-2xl p-4 shadow-xl space-y-3">
            <div className="text-xs font-bold text-slate-300 uppercase tracking-wider">
              Select Detected Hazard Scenario
            </div>
            <div className="grid grid-cols-3 gap-2">
              {SAMPLE_DETECTIONS.map((det, idx) => (
                <button
                  key={det.id}
                  onClick={() => setSelectedIdx(idx)}
                  className={`p-2.5 rounded-xl border text-left transition-all ${
                    idx === selectedIdx
                      ? 'bg-indigo-950/80 border-indigo-500 text-white shadow-md'
                      : 'bg-slate-950 border-slate-800 text-slate-400 hover:border-slate-700'
                  }`}
                >
                  <div className="text-[10px] font-mono font-bold truncate">{det.hazardType}</div>
                  <div className="text-[9px] text-slate-500 font-mono mt-0.5">{det.distanceM}m ahead</div>
                </button>
              ))}
            </div>
          </div>

          {/* 4-Stage Confirmation Stepper */}
          <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-xl space-y-3">
            <div className="flex items-center space-x-2 border-b border-slate-800 pb-2">
              <ShieldCheck className="w-4 h-4 text-emerald-400" />
              <h4 className="text-xs font-bold text-white uppercase tracking-wider">
                Temporal Confirmation Pipeline
              </h4>
            </div>

            <div className="space-y-2 text-xs font-mono">
              <div className="p-2.5 rounded-lg bg-slate-950 border border-slate-800 flex items-center justify-between">
                <span className="text-slate-400">1. CAMERA FRAME:</span>
                <span className="text-slate-200">1280x720 YUV420</span>
              </div>
              <div className="p-2.5 rounded-lg bg-slate-950 border border-slate-800 flex items-center justify-between">
                <span className="text-slate-400">2. OBJECT DETECTED:</span>
                <span className="text-amber-400 font-bold">
                  {activeDet.hazardType} ({(activeDet.confidence * 100).toFixed(0)}%)
                </span>
              </div>
              <div className="p-2.5 rounded-lg bg-slate-950 border border-slate-800 flex items-center justify-between">
                <span className="text-slate-400">3. TRACK CONFIRMED:</span>
                <span className="text-emerald-400 font-bold">{activeDet.frameHits}</span>
              </div>
              <div className="p-2.5 rounded-lg bg-slate-950 border border-slate-800 flex items-center justify-between">
                <span className="text-slate-400">4. V2V EVENT EMITTED:</span>
                <span className="text-indigo-400 font-bold">EVENT_DISPATCHED (517B)</span>
              </div>
            </div>
          </div>

          {/* On-Device Neural Execution Metrics */}
          <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-xl space-y-3">
            <div className="flex items-center space-x-2 border-b border-slate-800 pb-2">
              <Cpu className="w-4 h-4 text-cyan-400" />
              <h4 className="text-xs font-bold text-white uppercase tracking-wider">
                Model Runtime Performance
              </h4>
            </div>

            <div className="grid grid-cols-2 gap-3 text-xs font-mono">
              <div className="bg-slate-950 p-2.5 rounded-lg border border-slate-800">
                <div className="text-[10px] text-slate-500 uppercase">Architecture</div>
                <div className="text-white font-bold mt-0.5">NanoDet-Plus M320</div>
              </div>
              <div className="bg-slate-950 p-2.5 rounded-lg border border-slate-800">
                <div className="text-[10px] text-slate-500 uppercase">Quantization</div>
                <div className="text-cyan-400 font-bold mt-0.5">INT8 (CPU Optimized)</div>
              </div>
              <div className="bg-slate-950 p-2.5 rounded-lg border border-slate-800">
                <div className="text-[10px] text-slate-500 uppercase">Phone A (Exynos 9611)</div>
                <div className="text-emerald-400 font-bold mt-0.5">58 ms / frame</div>
              </div>
              <div className="bg-slate-950 p-2.5 rounded-lg border border-slate-800">
                <div className="text-[10px] text-slate-500 uppercase">Phone B (Snapdragon)</div>
                <div className="text-emerald-400 font-bold mt-0.5">24 ms / frame</div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
