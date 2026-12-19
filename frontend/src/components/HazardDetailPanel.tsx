import React from 'react';
import type { HazardDetail } from '../types';
import { X, CheckCircle2, AlertCircle, Clock, MapPin, ShieldAlert } from 'lucide-react';

interface HazardDetailPanelProps {
  hazard: HazardDetail | null;
  onClose: () => void;
}

export const HazardDetailPanel: React.FC<HazardDetailPanelProps> = ({ hazard, onClose }) => {
  if (!hazard) return null;

  const getScoreBadge = (score?: number, _cat?: string) => {
    if (score === undefined || score === null) return { bg: 'bg-slate-700', text: 'text-slate-300', label: 'UNSCORED' };
    if (score >= 85) return { bg: 'bg-rose-500/20 border-rose-500/40 text-rose-400', label: 'CRITICAL' };
    if (score >= 70) return { bg: 'bg-orange-500/20 border-orange-500/40 text-orange-400', label: 'HIGH' };
    if (score >= 50) return { bg: 'bg-amber-500/20 border-amber-500/40 text-amber-400', label: 'MODERATE' };
    return { bg: 'bg-emerald-500/20 border-emerald-500/40 text-emerald-400', label: 'LOW' };
  };

  const badge = getScoreBadge(hazard.risk_score, hazard.risk_category);

  return (
    <div className="fixed inset-y-0 right-0 z-50 w-full max-w-md bg-slate-900 border-l border-slate-800 shadow-2xl p-6 overflow-y-auto flex flex-col space-y-6">
      {/* Header */}
      <div className="flex items-center justify-between pb-4 border-b border-slate-800">
        <div className="flex items-center space-x-2">
          <ShieldAlert className="w-5 h-5 text-indigo-400" />
          <h2 className="text-lg font-bold text-white uppercase tracking-wide">
            {hazard.type.replace('_', ' ')}
          </h2>
        </div>
        <button
          onClick={onClose}
          className="p-1 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
        >
          <X className="w-5 h-5" />
        </button>
      </div>

      {/* Status & Score Banner */}
      <div className="grid grid-cols-2 gap-3">
        <div className="bg-slate-800/80 p-3 rounded-xl border border-slate-700">
          <p className="text-xs text-slate-400 uppercase font-medium">Status</p>
          <div className="flex items-center space-x-1.5 mt-1">
            {hazard.status === 'VERIFIED' ? (
              <CheckCircle2 className="w-4 h-4 text-emerald-400" />
            ) : (
              <AlertCircle className="w-4 h-4 text-amber-400" />
            )}
            <span
              className={`text-sm font-semibold ${
                hazard.status === 'VERIFIED' ? 'text-emerald-400' : 'text-amber-400'
              }`}
            >
              {hazard.status}
            </span>
          </div>
        </div>

        <div className={`p-3 rounded-xl border ${badge.bg}`}>
          <p className="text-xs uppercase font-medium text-slate-400">Risk Score</p>
          <div className="flex items-baseline space-x-1.5 mt-1">
            <span className="text-xl font-bold text-white">
              {hazard.risk_score ?? 'N/A'}
            </span>
            <span className="text-xs text-slate-400">/ 100</span>
            <span className="text-xs font-semibold ml-auto">{badge.label}</span>
          </div>
        </div>
      </div>

      {/* Geospatial & Attributes */}
      <div className="bg-slate-800/50 p-4 rounded-xl border border-slate-800 space-y-3">
        <h3 className="text-xs font-semibold text-slate-300 uppercase tracking-wider">
          Geospatial Position
        </h3>
        <div className="flex items-start space-x-2 text-sm text-slate-300">
          <MapPin className="w-4 h-4 text-indigo-400 mt-0.5" />
          <div>
            <p>
              Lat: <span className="font-mono text-white">{hazard.lat.toFixed(6)}</span>
            </p>
            <p>
              Lon: <span className="font-mono text-white">{hazard.lon.toFixed(6)}</span>
            </p>
            {hazard.bearing !== undefined && hazard.bearing !== null && (
              <p className="text-xs text-slate-400 mt-1">
                Bearing: <span className="font-mono text-white">{hazard.bearing}°</span>
              </p>
            )}
          </div>
        </div>
      </div>

      {/* Confidence & Supporting Stats */}
      <div className="bg-slate-800/50 p-4 rounded-xl border border-slate-800 space-y-3">
        <h3 className="text-xs font-semibold text-slate-300 uppercase tracking-wider">
          Statistical Evidence
        </h3>
        <div className="grid grid-cols-2 gap-2 text-xs">
          <div className="bg-slate-900/60 p-2.5 rounded-lg border border-slate-800">
            <span className="text-slate-400">Avg Confidence:</span>
            <p className="text-sm font-semibold text-white mt-0.5">
              {(hazard.average_confidence * 100).toFixed(1)}%
            </p>
          </div>
          <div className="bg-slate-900/60 p-2.5 rounded-lg border border-slate-800">
            <span className="text-slate-400">Total Reports:</span>
            <p className="text-sm font-semibold text-white mt-0.5">
              {hazard.report_count}
            </p>
          </div>
          <div className="bg-slate-900/60 p-2.5 rounded-lg border border-slate-800">
            <span className="text-slate-400">GPS Uncertainty:</span>
            <p className="text-sm font-semibold text-white mt-0.5">
              {hazard.gps_uncertainty_m ? `±${hazard.gps_uncertainty_m.toFixed(1)} m` : 'N/A'}
            </p>
          </div>
          <div className="bg-slate-900/60 p-2.5 rounded-lg border border-slate-800">
            <span className="text-slate-400">First Seen:</span>
            <p className="text-xs text-slate-300 mt-1 truncate">
              {new Date(hazard.first_seen).toLocaleDateString()}
            </p>
          </div>
        </div>
      </div>

      {/* Timeline of Supporting Reports */}
      <div className="flex-1 space-y-3">
        <h3 className="text-xs font-semibold text-slate-300 uppercase tracking-wider flex items-center space-x-1.5">
          <Clock className="w-3.5 h-3.5 text-indigo-400" />
          <span>Supporting Reports ({hazard.reports?.length || 0})</span>
        </h3>

        <div className="space-y-2 max-h-60 overflow-y-auto pr-1">
          {hazard.reports && hazard.reports.length > 0 ? (
            hazard.reports.map((r, idx) => (
              <div
                key={idx}
                className="bg-slate-800/70 p-3 rounded-lg border border-slate-700/60 text-xs flex items-center justify-between"
              >
                <div>
                  <span className="font-semibold text-indigo-300">Report #{r.order}</span>
                  <p className="text-slate-400 text-[11px] mt-0.5">
                    {new Date(r.created_at).toLocaleTimeString()}
                  </p>
                </div>
                <div className="text-right">
                  <span className="text-emerald-400 font-semibold font-mono">
                    {(r.confidence * 100).toFixed(0)}% conf
                  </span>
                  <p className="text-slate-400 text-[11px]">±{r.gps_accuracy_m.toFixed(1)}m</p>
                </div>
              </div>
            ))
          ) : (
            <p className="text-xs text-slate-500 italic">No supporting reports detailed.</p>
          )}
        </div>
      </div>
    </div>
  );
};
