import React from 'react';
import {
  ShieldAlert,
  Activity,
  Car,
  Map,
  Camera,
  Radio,
  Navigation,
  AlertTriangle,
  Send,
  FileCheck2,
  RefreshCw,
  Smartphone,
  Server,
} from 'lucide-react';
import type { JudgeTabId } from '../types';

interface JudgeConsoleNavbarProps {
  activeTab: JudgeTabId;
  onSelectTab: (tabId: JudgeTabId) => void;
  onRefresh: () => void;
  loading: boolean;
  totalHazards: number;
  totalEvents: number;
}

export const JudgeConsoleNavbar: React.FC<JudgeConsoleNavbarProps> = ({
  activeTab,
  onSelectTab,
  onRefresh,
  loading,
  totalHazards,
  totalEvents,
}) => {
  const tabs: { id: JudgeTabId; label: string; icon: React.FC<{ className?: string }>; tag?: string }[] = [
    { id: 'overview', label: '1. OVERVIEW', icon: Activity },
    { id: 'simulation', label: '2. SIMULATION', icon: Car, tag: 'SPACEBAR' },
    { id: 'map', label: '3. LIVE MAP', icon: Map },
    { id: 'camera', label: '4. CAMERA AI', icon: Camera },
    { id: 'v2v', label: '5. BLE V2V (P2P)', icon: Radio },
    { id: 'ahead_warning', label: '6. AHEAD WARNING', icon: Navigation },
    { id: 'collision_risk', label: '7. COLLISION RISK', icon: AlertTriangle },
    { id: 'junction_reporting', label: '8. JUNCTION REPORT', icon: Send },
    { id: 'evidence', label: '9. EVIDENCE MATRIX', icon: FileCheck2 },
  ];

  return (
    <header className="bg-slate-900 border-b border-slate-800 text-white sticky top-0 z-40 shadow-2xl">
      {/* Top System Status Header */}
      <div className="max-w-7xl mx-auto px-4 sm:px-6 py-3 flex flex-wrap items-center justify-between gap-4 border-b border-slate-800/80">
        <div className="flex items-center space-x-3">
          <div className="bg-gradient-to-br from-indigo-600 to-indigo-700 p-2.5 rounded-xl flex items-center justify-center shadow-lg shadow-indigo-600/30">
            <ShieldAlert className="w-6 h-6 text-white" />
          </div>
          <div>
            <div className="flex items-center space-x-2">
              <h1 className="text-lg font-black tracking-tight text-white">
                BUILDX JUDGE CONSOLE
              </h1>
              <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-indigo-500/20 text-indigo-300 border border-indigo-500/40">
                STAGE 1.10.5
              </span>
            </div>
            <p className="text-[11px] text-slate-400 font-medium">
              Autonomous Road Safety Intelligence & Ahead-of-Vehicle V2V Warning Mesh
            </p>
          </div>
        </div>

        {/* Real Hardware & Subsystem Status Pills */}
        <div className="flex flex-wrap items-center gap-2">
          {/* Backend Status */}
          <div className="flex items-center space-x-1.5 px-2.5 py-1 rounded-full bg-slate-950 border border-slate-800 text-[11px] font-mono">
            <Server className="w-3.5 h-3.5 text-cyan-400" />
            <span className="text-slate-300">Backend:</span>
            <span className="text-emerald-400 font-bold">8088 LIVE</span>
          </div>

          {/* Phone A (Samsung M30s) */}
          <div className="hidden sm:flex items-center space-x-1.5 px-2.5 py-1 rounded-full bg-slate-950 border border-slate-800 text-[11px] font-mono">
            <Smartphone className="w-3.5 h-3.5 text-blue-400" />
            <span className="text-slate-300">Phone A:</span>
            <span className="text-emerald-400 font-bold">M30s (100%)</span>
          </div>

          {/* Phone B (OnePlus Nord CE4) */}
          <div className="hidden md:flex items-center space-x-1.5 px-2.5 py-1 rounded-full bg-slate-950 border border-slate-800 text-[11px] font-mono">
            <Smartphone className="w-3.5 h-3.5 text-purple-400" />
            <span className="text-slate-300">Phone B:</span>
            <span className="text-emerald-400 font-bold">Nord CE4 (100%)</span>
          </div>

          {/* BLE V2V Link */}
          <div className="flex items-center space-x-1.5 px-2.5 py-1 rounded-full bg-slate-950 border border-slate-800 text-[11px] font-mono">
            <Radio className="w-3.5 h-3.5 text-purple-400" />
            <span className="text-slate-300">BLE:</span>
            <span className="text-cyan-400 font-bold">MTU 517</span>
          </div>

          {/* Active Hazards & Events Counters */}
          <div className="hidden lg:flex items-center space-x-2 px-2.5 py-1 rounded-full bg-slate-950 border border-slate-800 text-[11px] font-mono">
            <span className="text-slate-400">Hazards: <strong className="text-amber-400">{totalHazards}</strong></span>
            <span className="text-slate-600">|</span>
            <span className="text-slate-400">Events: <strong className="text-indigo-400">{totalEvents}</strong></span>
          </div>

          {/* Refresh Action */}
          <button
            onClick={onRefresh}
            disabled={loading}
            className="flex items-center space-x-1.5 bg-slate-800 hover:bg-slate-700 text-slate-200 px-3 py-1.5 rounded-lg text-xs font-semibold border border-slate-700 transition-all shadow-sm"
            title="Refresh All Feeds"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin text-indigo-400' : ''}`} />
            <span className="hidden sm:inline">Refresh</span>
          </button>
        </div>
      </div>

      {/* 9-Tab Navigation Bar */}
      <nav className="max-w-7xl mx-auto px-2 sm:px-6 overflow-x-auto scrollbar-none flex items-center space-x-1 py-1.5">
        {tabs.map((tab) => {
          const Icon = tab.icon;
          const isActive = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              onClick={() => onSelectTab(tab.id)}
              className={`flex items-center space-x-2 px-3 py-2 rounded-xl text-xs font-bold transition-all whitespace-nowrap relative ${
                isActive
                  ? 'bg-gradient-to-r from-indigo-600 to-indigo-700 text-white shadow-lg shadow-indigo-600/30'
                  : 'text-slate-400 hover:text-slate-100 hover:bg-slate-800/60'
              }`}
            >
              <Icon className={`w-4 h-4 ${isActive ? 'text-white' : 'text-slate-400'}`} />
              <span>{tab.label}</span>
              {tab.tag && (
                <span className="hidden xl:inline text-[9px] font-mono font-bold px-1.5 py-0.2 rounded bg-amber-500/20 text-amber-300 border border-amber-500/30">
                  {tab.tag}
                </span>
              )}
            </button>
          );
        })}
      </nav>
    </header>
  );
};
