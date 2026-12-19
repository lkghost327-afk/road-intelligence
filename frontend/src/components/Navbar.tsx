import React from 'react';
import { ShieldAlert, RefreshCw } from 'lucide-react';

interface NavbarProps {
  onRefresh: () => void;
  loading: boolean;
  eventCount?: number;
  hazardCount?: number;
}

export const Navbar: React.FC<NavbarProps> = ({
  onRefresh,
  loading,
}) => {
  return (
    <header className="bg-slate-900 border-b border-slate-800 text-white px-6 py-4 flex flex-wrap items-center justify-between gap-4 sticky top-0 z-30 shadow-lg">
      <div className="flex items-center space-x-3">
        <div className="bg-indigo-600 p-2 rounded-lg flex items-center justify-center shadow-md shadow-indigo-500/20">
          <ShieldAlert className="w-6 h-6 text-white" />
        </div>
        <div>
          <h1 className="text-xl font-bold tracking-tight bg-gradient-to-r from-white via-slate-200 to-indigo-300 bg-clip-text text-transparent">
            Road Safety Intelligence
          </h1>
          <p className="text-xs text-slate-400 font-medium">
            AI-Powered Hazard Detection & Segment Risk Aggregation
          </p>
        </div>
      </div>

      <div className="flex items-center space-x-4">
        <div className="hidden sm:flex items-center space-x-2 bg-slate-800/80 px-3 py-1.5 rounded-full border border-slate-700 text-xs">
          <span className="flex h-2 w-2 relative">
            <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75"></span>
            <span className="relative inline-flex rounded-full h-2 w-2 bg-emerald-500"></span>
          </span>
          <span className="text-slate-300 font-medium">Outbox Pipeline: Live</span>
          <span className="text-slate-500">|</span>
          <span className="text-slate-400">Alg v1</span>
        </div>

        <button
          onClick={onRefresh}
          disabled={loading}
          className="flex items-center space-x-2 bg-indigo-600 hover:bg-indigo-500 active:bg-indigo-700 disabled:opacity-50 text-white px-3.5 py-1.5 rounded-lg text-sm font-medium transition-all shadow-sm shadow-indigo-600/30"
          title="Refresh Data"
        >
          <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
          <span className="hidden md:inline">Refresh</span>
        </button>
      </div>
    </header>
  );
};
