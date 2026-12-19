import React from 'react';
import type { RoadEventItem } from '../types';
import { Activity, Clock } from 'lucide-react';

interface EventFeedProps {
  events: RoadEventItem[];
}

export const EventFeed: React.FC<EventFeedProps> = ({ events }) => {
  return (
    <div className="bg-slate-900/70 border border-slate-800 rounded-xl p-4 flex flex-col h-full shadow-lg">
      <div className="flex items-center justify-between pb-3 border-b border-slate-800">
        <div className="flex items-center space-x-2">
          <Activity className="w-4 h-4 text-indigo-400" />
          <h3 className="text-sm font-semibold text-white uppercase tracking-wider">
            Live Ingestion Stream
          </h3>
        </div>
        <span className="text-[11px] text-slate-400 bg-slate-800 px-2 py-0.5 rounded-full">
          {events.length} Recent
        </span>
      </div>

      <div className="mt-3 space-y-2.5 overflow-y-auto max-h-[360px] pr-1">
        {events.length === 0 ? (
          <p className="text-xs text-slate-500 py-6 text-center italic">
            Waiting for road-event stream ingestion...
          </p>
        ) : (
          events.map((ev) => {
            const isReady = ev.status === 'READY';
            return (
              <div
                key={ev.event_id}
                className="bg-slate-800/60 hover:bg-slate-800 border border-slate-700/50 p-2.5 rounded-lg flex items-center justify-between text-xs transition-colors"
              >
                <div>
                  <div className="flex items-center space-x-2">
                    <span className="font-semibold text-slate-200 capitalize">
                      {ev.event_type.replace('_', ' ')}
                    </span>
                    <span
                      className={`text-[10px] px-1.5 py-0.2 rounded font-medium ${
                        isReady
                          ? 'bg-emerald-500/20 text-emerald-400'
                          : 'bg-amber-500/20 text-amber-400'
                      }`}
                    >
                      {ev.status}
                    </span>
                  </div>
                  <p className="text-[11px] text-slate-400 mt-1 flex items-center space-x-1">
                    <Clock className="w-3 h-3 text-slate-500" />
                    <span>{new Date(ev.created_at).toLocaleTimeString()}</span>
                    <span>•</span>
                    <span>±{ev.gps_accuracy_m.toFixed(1)}m</span>
                  </p>
                </div>

                <div className="text-right">
                  <span className="font-mono font-semibold text-indigo-400">
                    {(ev.confidence * 100).toFixed(0)}%
                  </span>
                  <p className="text-[10px] text-slate-500 font-mono truncate max-w-[80px]">
                    {ev.event_id.slice(0, 8)}
                  </p>
                </div>
              </div>
            );
          })
        )}
      </div>
    </div>
  );
};
