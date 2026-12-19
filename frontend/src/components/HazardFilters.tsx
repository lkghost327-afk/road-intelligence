import React from 'react';
import type { FilterState } from '../types';
import { Search } from 'lucide-react';

interface HazardFiltersProps {
  filters: FilterState;
  onChange: (filters: FilterState) => void;
  totalCount: number;
  filteredCount: number;
}

export const HazardFilters: React.FC<HazardFiltersProps> = ({
  filters,
  onChange,
  totalCount,
  filteredCount,
}) => {
  return (
    <div className="bg-slate-900/70 border border-slate-800 rounded-xl p-4 flex flex-wrap items-center justify-between gap-4">
      <div className="flex flex-wrap items-center gap-3 flex-1 min-w-[280px]">
        {/* Search */}
        <div className="relative flex-1 min-w-[200px]">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
          <input
            type="text"
            placeholder="Search by hazard ID or type..."
            value={filters.search}
            onChange={(e) => onChange({ ...filters, search: e.target.value })}
            className="w-full bg-slate-800/80 border border-slate-700 text-sm text-slate-200 pl-9 pr-3 py-1.5 rounded-lg focus:outline-none focus:border-indigo-500 transition-colors"
          />
        </div>

        {/* Type select */}
        <div className="flex items-center space-x-1.5">
          <label className="text-xs text-slate-400 font-medium">Type:</label>
          <select
            value={filters.type}
            onChange={(e) => onChange({ ...filters, type: e.target.value })}
            className="bg-slate-800/80 border border-slate-700 text-xs text-slate-200 px-2.5 py-1.5 rounded-lg focus:outline-none focus:border-indigo-500"
          >
            <option value="ALL">All Types</option>
            <option value="pothole">Pothole</option>
            <option value="speed_hump">Speed Hump</option>
            <option value="debris">Debris</option>
            <option value="water">Water Pooling</option>
            <option value="crack">Road Crack</option>
            <option value="obstruction">Obstruction</option>
            <option value="near_miss_vehicle">Near-Miss (Vehicle)</option>
            <option value="near_miss_pedestrian">Near-Miss (Pedestrian)</option>
          </select>
        </div>

        {/* Verification Status */}
        <div className="flex items-center space-x-1.5">
          <label className="text-xs text-slate-400 font-medium">Status:</label>
          <select
            value={filters.status}
            onChange={(e) => onChange({ ...filters, status: e.target.value })}
            className="bg-slate-800/80 border border-slate-700 text-xs text-slate-200 px-2.5 py-1.5 rounded-lg focus:outline-none focus:border-indigo-500"
          >
            <option value="ALL">All Statuses</option>
            <option value="VERIFIED">Verified Only</option>
            <option value="UNVERIFIED">Unverified Only</option>
            <option value="NEW">New</option>
          </select>
        </div>

        {/* Risk Category */}
        <div className="flex items-center space-x-1.5">
          <label className="text-xs text-slate-400 font-medium">Risk:</label>
          <select
            value={filters.category}
            onChange={(e) => onChange({ ...filters, category: e.target.value })}
            className="bg-slate-800/80 border border-slate-700 text-xs text-slate-200 px-2.5 py-1.5 rounded-lg focus:outline-none focus:border-indigo-500"
          >
            <option value="ALL">All Risk Levels</option>
            <option value="CRITICAL">Critical (≥ 85)</option>
            <option value="HIGH">High (70 - 84)</option>
            <option value="MODERATE">Moderate (50 - 69)</option>
            <option value="LOW">Low (&lt; 50)</option>
          </select>
        </div>
      </div>

      <div className="text-xs text-slate-400">
        Showing <span className="font-semibold text-slate-200">{filteredCount}</span> of{' '}
        <span className="font-semibold text-slate-200">{totalCount}</span> hazards
      </div>
    </div>
  );
};
