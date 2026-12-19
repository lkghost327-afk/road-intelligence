import React, { useState, useEffect } from 'react';
import type { HotspotsResponse } from '../types';
import { fetchHotspots } from '../api/client';
import { AlertTriangle, ShieldAlert, Info, Radio, Calendar, CheckCircle2 } from 'lucide-react';

interface HotspotsPanelProps {
  onSelectHotspot?: (lat: number, lon: number, title: string) => void;
}

export const HotspotsPanel: React.FC<HotspotsPanelProps> = ({ onSelectHotspot }) => {
  const [data, setData] = useState<HotspotsResponse | null>(null);
  const [activeTab, setActiveTab] = useState<'accidents' | 'risk'>('accidents');
  const [loading, setLoading] = useState<boolean>(false);

  useEffect(() => {
    let mounted = true;
    const load = async () => {
      setLoading(true);
      try {
        const res = await fetchHotspots();
        if (mounted) setData(res);
      } catch (e) {
        console.warn('Failed to fetch hotspots:', e);
      } finally {
        if (mounted) setLoading(false);
      }
    };
    load();
    return () => {
      mounted = false;
    };
  }, []);

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-xl space-y-4">
      {/* Header */}
      <div className="flex items-center justify-between">
        <div className="flex items-center space-x-2">
          <ShieldAlert className="w-5 h-5 text-amber-400" />
          <h3 className="text-base font-bold text-white tracking-tight">
            Spatial Hotspots & Risk Aggregates
          </h3>
        </div>
        <div className="flex bg-slate-800 p-0.5 rounded-lg text-xs">
          <button
            onClick={() => setActiveTab('accidents')}
            className={`px-3 py-1.5 rounded-md font-semibold transition-all ${
              activeTab === 'accidents'
                ? 'bg-rose-600 text-white shadow'
                : 'text-slate-400 hover:text-white'
            }`}
          >
            Accident Hotspots ({data?.accident_hotspots?.length ?? 0})
          </button>
          <button
            onClick={() => setActiveTab('risk')}
            className={`px-3 py-1.5 rounded-md font-semibold transition-all ${
              activeTab === 'risk'
                ? 'bg-amber-600 text-white shadow'
                : 'text-slate-400 hover:text-white'
            }`}
          >
            Road-Risk Hotspots ({data?.road_risk_hotspots?.length ?? 0})
          </button>
        </div>
      </div>

      {/* Tab description & Disclaimers */}
      {activeTab === 'accidents' ? (
        <div className="p-3 bg-rose-950/40 border border-rose-900/50 rounded-xl text-xs text-rose-200 flex items-start space-x-2">
          <Info className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
          <div>
            <span className="font-semibold">Empirical Accident Hotspots:</span> Aggregated from
            verified, independent multi-source collision reports. Diagnostic and simulated events
            are strictly excluded.
          </div>
        </div>
      ) : (
        <div className="p-3 bg-amber-950/40 border border-amber-900/50 rounded-xl text-xs text-amber-200 flex items-start space-x-2">
          <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
          <div>
            <span className="font-semibold uppercase">Experimental Road-Risk Index:</span>{' '}
            Predictive risk indices derived from high spatial density of potholes, pavement cracks,
            and near-miss telemetry. Does not represent empirical collision reports.
          </div>
        </div>
      )}

      {/* Hotspots List */}
      <div className="space-y-3 max-h-80 overflow-y-auto pr-1">
        {loading && <div className="text-center py-6 text-sm text-slate-500">Loading spatial aggregates...</div>}

        {!loading && activeTab === 'accidents' && (
          <>
            {!data?.accident_hotspots || data.accident_hotspots.length === 0 ? (
              <div className="text-center py-6 text-sm text-slate-500">
                No active accident hotspots identified in the current observation window.
              </div>
            ) : (
              data.accident_hotspots.map((h) => (
                <div
                  key={h.hotspot_id}
                  onClick={() => onSelectHotspot?.(h.latitude, h.longitude, h.label)}
                  className="p-3 bg-slate-950/70 border border-rose-900/30 hover:border-rose-600/60 rounded-xl transition-all cursor-pointer space-y-2 group"
                >
                  <div className="flex items-center justify-between">
                    <div className="flex items-center space-x-2">
                      <span className="w-2.5 h-2.5 rounded-full bg-rose-500 animate-pulse" />
                      <span className="text-sm font-bold text-white group-hover:text-rose-400 transition-colors">
                        {h.label}
                      </span>
                    </div>
                    <span className="text-[10px] uppercase font-bold px-2 py-0.5 rounded bg-rose-500/20 text-rose-400 border border-rose-500/30">
                      Sev {(h.severity_index * 100).toFixed(0)}%
                    </span>
                  </div>

                  <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-[11px] text-slate-400">
                    <div className="flex items-center space-x-1">
                      <Radio className="w-3.5 h-3.5 text-slate-500" />
                      <span>{h.verified_accident_count} verified reports</span>
                    </div>
                    <div className="flex items-center space-x-1">
                      <CheckCircle2 className="w-3.5 h-3.5 text-emerald-400" />
                      <span>{h.independent_devices} devices</span>
                    </div>
                    <div className="flex items-center space-x-1">
                      <Calendar className="w-3.5 h-3.5 text-slate-500" />
                      <span>{h.observation_window_days}d window</span>
                    </div>
                    <div className="flex items-center space-x-1">
                      <CheckCircle2 className="w-3.5 h-3.5 text-blue-400" />
                      <span>Conf {(h.confidence * 100).toFixed(0)}%</span>
                    </div>
                  </div>
                </div>
              ))
            )}
          </>
        )}

        {!loading && activeTab === 'risk' && (
          <>
            {!data?.road_risk_hotspots || data.road_risk_hotspots.length === 0 ? (
              <div className="text-center py-6 text-sm text-slate-500">
                No high-density road-risk clusters registered in this area.
              </div>
            ) : (
              data.road_risk_hotspots.map((h) => (
                <div
                  key={h.hotspot_id}
                  onClick={() => onSelectHotspot?.(h.latitude, h.longitude, h.label)}
                  className="p-3 bg-slate-950/70 border border-amber-900/30 hover:border-amber-600/60 rounded-xl transition-all cursor-pointer space-y-2 group"
                >
                  <div className="flex items-center justify-between">
                    <div className="flex items-center space-x-2">
                      <span className="w-2.5 h-2.5 rounded-full bg-amber-500" />
                      <span className="text-sm font-bold text-white group-hover:text-amber-400 transition-colors">
                        {h.label}
                      </span>
                    </div>
                    <span className="text-[10px] uppercase font-bold px-2 py-0.5 rounded bg-amber-500/20 text-amber-400 border border-amber-500/30">
                      Score {h.experimental_risk_score}/100
                    </span>
                  </div>

                  <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-[11px] text-slate-400">
                    <div className="flex items-center space-x-1">
                      <Radio className="w-3.5 h-3.5 text-slate-500" />
                      <span>{h.hazard_count} hazards</span>
                    </div>
                    <div className="flex items-center space-x-1">
                      <AlertTriangle className="w-3.5 h-3.5 text-amber-400" />
                      <span>{h.near_miss_count} near-misses</span>
                    </div>
                    <div className="flex items-center space-x-1">
                      <Calendar className="w-3.5 h-3.5 text-slate-500" />
                      <span>{h.observation_window_days}d window</span>
                    </div>
                    <div className="flex items-center space-x-1">
                      <CheckCircle2 className="w-3.5 h-3.5 text-emerald-400" />
                      <span>{h.independent_contributing_devices} devices</span>
                    </div>
                  </div>
                </div>
              ))
            )}
          </>
        )}
      </div>
    </div>
  );
};
