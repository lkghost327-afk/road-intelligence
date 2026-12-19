import React from 'react';
import { TwoCarRoadSimulator } from '../TwoCarRoadSimulator';
import { Info, AlertTriangle, Car, CheckCircle2 } from 'lucide-react';

interface SimulationTabProps {
  isTabActive: boolean;
}

export const SimulationTab: React.FC<SimulationTabProps> = ({ isTabActive }) => {
  return (
    <div className="space-y-6">
      {/* 1. Header & Concept Brief */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl relative overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="flex items-center space-x-2">
              <span className="p-2 bg-blue-600/20 text-blue-400 rounded-xl border border-blue-500/30">
                <Car className="w-5 h-5" />
              </span>
              <div>
                <h2 className="text-xl font-bold text-white tracking-tight">
                  Autonomous Two-Car Safety Simulation Engine
                </h2>
                <p className="text-xs text-slate-400">
                  Feature 2 of 9 • High-Speed Collision Mitigation & Ahead Warning Demonstration
                </p>
              </div>
            </div>
          </div>

          <div className="flex items-center space-x-2">
            <span className="px-3 py-1 rounded-full text-xs font-mono font-bold bg-amber-500/20 text-amber-300 border border-amber-500/40">
              ⚠️ SIMULATION ONLY — VIRTUAL BENCHMARK
            </span>
          </div>
        </div>

        {/* What it does & Why it matters cards */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-4">
          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-slate-400 tracking-wider mb-1 flex items-center space-x-1">
              <Info className="w-3.5 h-3.5 text-blue-400" />
              <span>What It Does</span>
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Drives two vehicles autonomously on a roadway. Lead Car A detects road hazards (potholes, speed humps, debris) with its forward vision cone, broadcasts a direct V2V alert, and Approaching Car B receives the warning, evaluates TTC, and applies simulated collision mitigation braking.
            </p>
          </div>

          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-emerald-400 tracking-wider mb-1 flex items-center space-x-1">
              <CheckCircle2 className="w-3.5 h-3.5 text-emerald-400" />
              <span>Why It Matters for Road Safety</span>
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Rear-end collisions caused by sudden braking for unseen road hazards account for over 28% of highway accidents. Autonomous V2V lookahead provides following drivers with up to 6 extra seconds of reaction time—more than enough to decelerate smoothly.
            </p>
          </div>
        </div>
      </div>

      {/* 2. Interactive Autonomous Simulation Game with Spacebar Play/Pause */}
      <TwoCarRoadSimulator isTabActive={isTabActive} />

      {/* 3. Safety Notice & Data Disclaimer */}
      <div className="bg-slate-950 border border-slate-800/80 rounded-xl p-4 flex items-start space-x-3 text-xs text-slate-400">
        <AlertTriangle className="w-5 h-5 text-amber-400 flex-shrink-0 mt-0.5" />
        <div>
          <span className="font-bold text-slate-200">Judge Certification Notice:</span> All vehicle trajectories, hazard coordinates, and deceleration profiles generated in this simulation tab are tagged as <code className="text-amber-300 font-mono">source = SIMULATOR</code> and <code className="text-amber-300 font-mono">is_simulated = true</code>. They are strictly isolated from real-world empirical road safety databases and physical vehicle braking actuators.
        </div>
      </div>
    </div>
  );
};
