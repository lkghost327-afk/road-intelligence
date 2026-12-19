import React, { useState } from 'react';
import { HazardMap } from '../HazardMap';
import { HazardFilters } from '../HazardFilters';
import { HazardDetailPanel } from '../HazardDetailPanel';
import type { Hazard, HazardDetail, FilterState } from '../../types';
import { Map, Layers, ShieldCheck, Eye, Smartphone, Cpu, Navigation } from 'lucide-react';

interface LiveMapTabProps {
  hazards: Hazard[];
  selectedHazard: HazardDetail | null;
  onSelectHazard: (hazard: Hazard) => void;
  onCloseDetail: () => void;
}

export const LiveMapTab: React.FC<LiveMapTabProps> = ({
  hazards,
  selectedHazard,
  onSelectHazard,
  onCloseDetail,
}) => {
  const [mapMode, setMapMode] = useState<'LIVE' | 'DEMO'>('LIVE');
  const [filters, setFilters] = useState<FilterState>({
    type: 'ALL',
    status: 'ALL',
    category: 'ALL',
    search: '',
  });

  // Layer Toggles
  const [layers, setLayers] = useState({
    verifiedRealWorld: true,
    cameraDetected: true,
    sensorDerived: true,
    userReported: true,
    simulatedDiagnostic: false, // OFF by default to keep public empirical layers clean!
  });

  const toggleLayer = (key: keyof typeof layers) => {
    setLayers((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  // Filter hazards by search, category, and layer toggles
  const filteredHazards = hazards.filter((h) => {
    // 1. Layer Filters
    const isSimulated = h.hazard_id.includes('sim') || (h as any).is_simulated;
    if (isSimulated && !layers.simulatedDiagnostic) return false;
    if (h.status === 'VERIFIED' && !layers.verifiedRealWorld) return false;

    // 2. Dropdown Filters
    if (filters.category !== 'ALL' && h.risk_category !== filters.category) return false;
    if (filters.type !== 'ALL' && h.type.toUpperCase() !== filters.type) return false;
    if (filters.status !== 'ALL' && h.status !== filters.status) return false;

    // 3. Search
    if (filters.search) {
      const q = filters.search.toLowerCase();
      return h.type.toLowerCase().includes(q) || h.hazard_id.toLowerCase().includes(q);
    }
    return true;
  });

  return (
    <div className="space-y-6">
      {/* 1. Header & Concept Brief */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl relative overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center space-x-2.5">
            <span className="p-2 bg-emerald-600/20 text-emerald-400 rounded-xl border border-emerald-500/30">
              <Map className="w-5 h-5" />
            </span>
            <div>
              <h2 className="text-xl font-bold text-white tracking-tight">
                Live Road Intelligence Geographic Map
              </h2>
              <p className="text-xs text-slate-400">
                Feature 3 of 9 • MapLibre Native Vector Tile Rendering & Multi-Layer Hazard Spatial Intelligence
              </p>
            </div>
          </div>

          <div className="flex items-center space-x-2">
            {/* Mode Switch: Live vs Demo Route */}
            <div className="flex bg-slate-950 p-1 rounded-xl border border-slate-800 text-xs font-mono">
              <button
                onClick={() => setMapMode('LIVE')}
                className={`px-3 py-1 rounded-lg font-bold transition-all ${
                  mapMode === 'LIVE'
                    ? 'bg-emerald-600 text-white shadow-md'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                LIVE POSTGIS ({hazards.length})
              </button>
              <button
                onClick={() => setMapMode('DEMO')}
                className={`px-3 py-1 rounded-lg font-bold transition-all ${
                  mapMode === 'DEMO'
                    ? 'bg-indigo-600 text-white shadow-md'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                DEMO CORRIDOR
              </button>
            </div>

            <span className="px-3 py-1.5 rounded-full text-xs font-mono font-semibold bg-slate-800 text-slate-300 border border-slate-700">
              CARTO VOYAGER GL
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
              Aggregates geo-referenced physical hazards across the road network into PostGIS spatial clusters. Renders real-time hazard markers, severity scores (0–100), verified road defects, and ahead-of-vehicle warning corridors using vector tiles.
            </p>
          </div>

          <div className="bg-slate-950/70 border border-slate-800 rounded-xl p-3.5">
            <div className="text-xs font-bold uppercase text-emerald-400 tracking-wider mb-1">
              Why It Matters for Road Safety
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              Provides civil municipal authorities and road safety engineers with a single live operational picture of physical deterioration, repeated pothole impact hotspots, and high-risk blind curves before fatal rollover crashes occur.
            </p>
          </div>
        </div>
      </div>

      {/* Demo Route Corridor Notification Banner (When in Demo Mode) */}
      {mapMode === 'DEMO' && (
        <div className="p-3.5 bg-indigo-950/70 border border-indigo-500/60 rounded-xl flex items-center justify-between text-xs shadow-lg">
          <div className="flex items-center space-x-2.5">
            <Navigation className="w-4 h-4 text-cyan-400 shrink-0" />
            <div className="font-mono text-slate-200">
              <strong className="text-cyan-400">DEMONSTRATION SAMPLE ROUTE ACTIVE:</strong> Chennai GST Road / Vandalur Arterial Corridor (Lat 12.8756, Lon 80.0851) • Car A Leading, Car B Following
            </div>
          </div>
          <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-amber-500/20 text-amber-300 border border-amber-500/40">
            SIMULATED CORRIDOR
          </span>
        </div>
      )}

      {/* 2. Interactive Layer Toggles Strip */}
      <div className="bg-slate-900 border border-slate-800 rounded-xl p-3.5 flex flex-wrap items-center justify-between gap-3 shadow-lg">
        <div className="flex items-center space-x-2 text-xs font-bold text-slate-300 uppercase tracking-wider">
          <Layers className="w-4 h-4 text-cyan-400" />
          <span>Map Intelligence Layers:</span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            onClick={() => toggleLayer('verifiedRealWorld')}
            className={`px-3 py-1 rounded-lg text-xs font-semibold border transition-all flex items-center space-x-1.5 ${
              layers.verifiedRealWorld
                ? 'bg-emerald-600/30 text-emerald-300 border-emerald-500/60'
                : 'bg-slate-800/60 text-slate-500 border-slate-700'
            }`}
          >
            <ShieldCheck className="w-3.5 h-3.5" />
            <span>Verified Real-World</span>
          </button>

          <button
            onClick={() => toggleLayer('cameraDetected')}
            className={`px-3 py-1 rounded-lg text-xs font-semibold border transition-all flex items-center space-x-1.5 ${
              layers.cameraDetected
                ? 'bg-blue-600/30 text-blue-300 border-blue-500/60'
                : 'bg-slate-800/60 text-slate-500 border-slate-700'
            }`}
          >
            <Eye className="w-3.5 h-3.5" />
            <span>Camera Vision AI</span>
          </button>

          <button
            onClick={() => toggleLayer('sensorDerived')}
            className={`px-3 py-1 rounded-lg text-xs font-semibold border transition-all flex items-center space-x-1.5 ${
              layers.sensorDerived
                ? 'bg-purple-600/30 text-purple-300 border-purple-500/60'
                : 'bg-slate-800/60 text-slate-500 border-slate-700'
            }`}
          >
            <Cpu className="w-3.5 h-3.5" />
            <span>IMU / Accelerometer</span>
          </button>

          <button
            onClick={() => toggleLayer('userReported')}
            className={`px-3 py-1 rounded-lg text-xs font-semibold border transition-all flex items-center space-x-1.5 ${
              layers.userReported
                ? 'bg-amber-600/30 text-amber-300 border-amber-500/60'
                : 'bg-slate-800/60 text-slate-500 border-slate-700'
            }`}
          >
            <Smartphone className="w-3.5 h-3.5" />
            <span>Driver Reported</span>
          </button>

          <button
            onClick={() => toggleLayer('simulatedDiagnostic')}
            className={`px-3 py-1 rounded-lg text-xs font-semibold border transition-all flex items-center space-x-1.5 ${
              layers.simulatedDiagnostic
                ? 'bg-rose-600/30 text-rose-300 border-rose-500/60'
                : 'bg-slate-800/60 text-slate-500 border-slate-700'
            }`}
          >
            <span>⚠️ Simulated / Benchmarks</span>
          </button>
        </div>
      </div>

      {/* 3. Filters Bar */}
      <HazardFilters
        filters={filters}
        onChange={setFilters}
        totalCount={hazards.length}
        filteredCount={filteredHazards.length}
      />

      {/* 4. Live MapLibre Map Canvas */}
      <div className="w-full rounded-2xl overflow-hidden border border-slate-800 shadow-2xl">
        <HazardMap
          hazards={filteredHazards}
          selectedHazard={selectedHazard}
          onSelectHazard={onSelectHazard}
        />
      </div>

      {/* 5. Slide-over Detail Panel */}
      <HazardDetailPanel hazard={selectedHazard} onClose={onCloseDetail} />
    </div>
  );
};
