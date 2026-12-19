import React, { useState, useEffect } from 'react';
import type { AheadHazardsResponse } from '../types';
import { fetchAheadHazards } from '../api/client';
import { Compass, Gauge, AlertCircle, Navigation, ShieldCheck, Eye } from 'lucide-react';

export const AheadCorridorSimulator: React.FC = () => {
  // Vehicle simulation parameters
  const [lat] = useState<number>(12.9716);
  const [lon] = useState<number>(77.5946);
  const [heading, setHeading] = useState<number>(0.0); // 0° North
  const [speedKmh, setSpeedKmh] = useState<number>(45.0);
  const [lookaheadM, setLookaheadM] = useState<number>(500.0);
  const [corridorWidthM, setCorridorWidthM] = useState<number>(20.0);

  const [aheadData, setAheadData] = useState<AheadHazardsResponse | null>(null);
  const [loading, setLoading] = useState<boolean>(false);

  const loadAheadHazards = async () => {
    setLoading(true);
    try {
      const res = await fetchAheadHazards({
        lat,
        lon,
        heading,
        speed_mps: speedKmh / 3.6,
        lookahead_meters: lookaheadM,
        corridor_half_width_m: corridorWidthM / 2.0,
      });
      setAheadData(res);
    } catch (err) {
      console.warn('Failed to load ahead hazards:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadAheadHazards();
  }, [lat, lon, heading, speedKmh, lookaheadM, corridorWidthM]);

  const primaryAlert =
    aheadData?.hazards_ahead && aheadData.hazards_ahead.length > 0
      ? aheadData.hazards_ahead[0]
      : null;

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-800 pb-4">
        <div>
          <div className="flex items-center space-x-2">
            <Navigation className="w-5 h-5 text-indigo-400" />
            <h3 className="text-lg font-bold text-white tracking-tight">
              Ahead-of-Vehicle Corridor & Hazard Warning Engine
            </h3>
          </div>
          <p className="text-xs text-slate-400 mt-1">
            Real-time look-ahead corridor projection. Suppresses behind-vehicle hazards (&gt;85° relative bearing) and irrelevant parallel roads.
          </p>
        </div>

        <button
          onClick={loadAheadHazards}
          disabled={loading}
          className="px-3 py-1.5 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-semibold transition-all"
        >
          {loading ? 'Evaluating...' : 'Re-calculate Corridor'}
        </button>
      </div>

      {/* Main Grid: Corridor 3D Visualizer + Telemetry Controls */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Left: 3D Ahead Runway / Perspective Corridor Visualizer (NIRA Dynamics Style) */}
        <div className="lg:col-span-5 bg-slate-950 border border-slate-800/80 rounded-2xl p-4 flex flex-col justify-between relative overflow-hidden min-h-[380px]">
          {/* Top Status */}
          <div className="flex items-center justify-between text-xs text-slate-400 z-10">
            <span className="font-mono text-[11px] text-emerald-400 flex items-center space-x-1">
              <span className="w-2 h-2 rounded-full bg-emerald-400 animate-ping inline-block" />
              <span>RADAR LOOK-AHEAD</span>
            </span>
            <span className="font-mono text-slate-500">MAX {lookaheadM.toFixed(0)}m</span>
          </div>

          {/* Perspective Trapezoid Runway */}
          <div className="relative w-full my-auto py-6 flex flex-col items-center justify-center">
            {/* 3D Runway Polygon Simulation */}
            <div
              className="relative w-48 h-64 bg-gradient-to-t from-emerald-600/30 via-amber-500/20 to-indigo-950/40 border-x-2 border-indigo-500/40 rounded-t-sm shadow-[0_0_30px_rgba(99,102,241,0.15)] flex flex-col justify-between items-center py-2"
              style={{
                clipPath: 'polygon(20% 0%, 80% 0%, 100% 100%, 0% 100%)',
              }}
            >
              {/* Distance Grid Lines */}
              <div className="w-full border-b border-indigo-400/20 text-[9px] text-right pr-4 text-indigo-300 font-mono">
                1 km
              </div>
              <div className="w-full border-b border-indigo-400/20 text-[9px] text-right pr-6 text-indigo-300 font-mono">
                500 m
              </div>
              <div className="w-full border-b border-amber-400/30 text-[9px] text-right pr-8 text-amber-300 font-mono">
                200 m
              </div>
              <div className="w-full border-b border-emerald-400/40 text-[9px] text-right pr-10 text-emerald-300 font-mono">
                50 m
              </div>
            </div>

            {/* Bottom Vehicle Position Arrow */}
            <div className="w-7 h-7 rounded-full bg-indigo-600 text-white flex items-center justify-center -mt-3.5 shadow-lg shadow-indigo-500/50 z-10 border-2 border-white">
              <Navigation className="w-4 h-4 transform" style={{ transform: `rotate(${heading}deg)` }} />
            </div>
            <span className="text-[10px] text-slate-400 mt-1 font-mono">0m (Host Vehicle)</span>
          </div>

          {/* Warning Banner at Bottom of Runway */}
          {primaryAlert ? (
            <div className="p-3 bg-gradient-to-r from-amber-950/80 to-slate-900 border border-amber-500/50 rounded-xl flex items-center space-x-3 z-10 animate-pulse">
              <div className="w-10 h-10 rounded-xl bg-amber-500/20 border border-amber-500/40 flex items-center justify-center text-amber-400 shrink-0">
                <AlertCircle className="w-6 h-6" />
              </div>
              <div className="flex-1 min-w-0">
                <div className="flex items-center justify-between">
                  <div className="text-xs font-bold text-white uppercase tracking-wider">
                    {primaryAlert.alert_title}
                  </div>
                  <span className="text-[11px] font-mono font-bold text-amber-400">
                    {primaryAlert.distance_ahead_m.toFixed(0)}m
                  </span>
                </div>
                <div className="text-[11px] text-slate-300 truncate">
                  {primaryAlert.alert_message}
                </div>
                {primaryAlert.estimated_time_to_reach_s !== undefined && (
                  <div className="text-[10px] text-amber-400 font-mono mt-0.5">
                    ETA: ~{primaryAlert.estimated_time_to_reach_s.toFixed(1)}s at {speedKmh.toFixed(0)} km/h
                  </div>
                )}
              </div>
            </div>
          ) : (
            <div className="p-3 bg-slate-900/60 border border-emerald-900/40 rounded-xl flex items-center space-x-2 text-xs text-emerald-400 z-10">
              <ShieldCheck className="w-4 h-4 text-emerald-400 shrink-0" />
              <span>Corridor Clear. No detected hazards ahead.</span>
            </div>
          )}
        </div>

        {/* Right: Interactive Telemetry Controls & Ahead Queue */}
        <div className="lg:col-span-7 space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            {/* Speed slider */}
            <div className="bg-slate-950/60 border border-slate-800 p-3 rounded-xl space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="text-slate-400 flex items-center space-x-1">
                  <Gauge className="w-3.5 h-3.5 text-indigo-400" />
                  <span>Host Speed</span>
                </span>
                <span className="font-mono text-white font-bold">{speedKmh.toFixed(0)} km/h</span>
              </div>
              <input
                type="range"
                min="0"
                max="120"
                step="5"
                value={speedKmh}
                onChange={(e) => setSpeedKmh(parseFloat(e.target.value))}
                className="w-full accent-indigo-500"
              />
            </div>

            {/* Heading slider */}
            <div className="bg-slate-950/60 border border-slate-800 p-3 rounded-xl space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="text-slate-400 flex items-center space-x-1">
                  <Compass className="w-3.5 h-3.5 text-indigo-400" />
                  <span>Heading Angle</span>
                </span>
                <span className="font-mono text-white font-bold">{heading.toFixed(0)}°</span>
              </div>
              <input
                type="range"
                min="0"
                max="359"
                step="5"
                value={heading}
                onChange={(e) => setHeading(parseFloat(e.target.value))}
                className="w-full accent-indigo-500"
              />
            </div>

            {/* Lookahead Distance */}
            <div className="bg-slate-950/60 border border-slate-800 p-3 rounded-xl space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="text-slate-400 flex items-center space-x-1">
                  <Eye className="w-3.5 h-3.5 text-indigo-400" />
                  <span>Lookahead Horizon</span>
                </span>
                <span className="font-mono text-white font-bold">{lookaheadM.toFixed(0)}m</span>
              </div>
              <input
                type="range"
                min="100"
                max="2000"
                step="50"
                value={lookaheadM}
                onChange={(e) => setLookaheadM(parseFloat(e.target.value))}
                className="w-full accent-indigo-500"
              />
            </div>

            {/* Corridor Width */}
            <div className="bg-slate-950/60 border border-slate-800 p-3 rounded-xl space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="text-slate-400 flex items-center space-x-1">
                  <Navigation className="w-3.5 h-3.5 text-indigo-400" />
                  <span>Corridor Width</span>
                </span>
                <span className="font-mono text-white font-bold">{corridorWidthM.toFixed(0)}m</span>
              </div>
              <input
                type="range"
                min="10"
                max="50"
                step="2"
                value={corridorWidthM}
                onChange={(e) => setCorridorWidthM(parseFloat(e.target.value))}
                className="w-full accent-indigo-500"
              />
            </div>
          </div>

          {/* Ahead Hazards Queue */}
          <div className="space-y-2">
            <div className="flex items-center justify-between text-xs text-slate-400">
              <span className="font-semibold text-slate-300">
                Corridor Targets ({aheadData?.hazards_ahead.length ?? 0})
              </span>
              <span className="text-[10px] text-slate-500">Sorted by Along-Track Distance</span>
            </div>

            <div className="space-y-2 max-h-52 overflow-y-auto pr-1">
              {aheadData?.hazards_ahead && aheadData.hazards_ahead.length > 0 ? (
                aheadData.hazards_ahead.map((h, idx) => (
                  <div
                    key={h.hazard_id || (h as any).event_id || `target-${idx}`}
                    className="p-3 bg-slate-950/80 border border-slate-800 rounded-xl flex items-center justify-between text-xs hover:border-indigo-500/50 transition-all"
                  >
                    <div className="flex items-center space-x-3 min-w-0">
                      <div className="w-8 h-8 rounded-lg bg-indigo-950 border border-indigo-800 flex items-center justify-center font-bold text-indigo-300 text-xs shrink-0">
                        {h.distance_ahead_m.toFixed(0)}m
                      </div>
                      <div className="truncate">
                        <div className="font-bold text-white uppercase text-[12px]">{h.type}</div>
                        <div className="text-[11px] text-slate-400">
                          Cross-track: {h.lateral_offset_m.toFixed(1)}m
                        </div>
                      </div>
                    </div>

                    <div className="text-right shrink-0">
                      <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-amber-500/20 text-amber-300 border border-amber-500/30">
                        Risk {(h.severity * 100).toFixed(0)}%
                      </span>
                      {h.estimated_time_to_reach_s !== undefined && (
                        <div className="text-[10px] text-slate-400 font-mono mt-0.5">
                          ETA: {h.estimated_time_to_reach_s.toFixed(0)}s
                        </div>
                      )}
                    </div>
                  </div>
                ))
              ) : (
                <div className="text-center py-6 text-xs text-slate-500 bg-slate-950/40 rounded-xl border border-slate-900">
                  No hazards located within the current {lookaheadM}m forward corridor.
                </div>
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
