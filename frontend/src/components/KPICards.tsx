import React from 'react';
import { AlertTriangle, CheckCircle2, Flame, Layers } from 'lucide-react';

interface KPICardsProps {
  summary: {
    total_hazards: number;
    verified_hazards: number;
    unverified_hazards: number;
    critical_hazards: number;
    high_risk_hazards: number;
    total_events: number;
    pending_outbox_events: number;
  };
}

export const KPICards: React.FC<KPICardsProps> = ({ summary }) => {
  const cards = [
    {
      label: 'Active Hazards',
      value: summary.total_hazards,
      subtext: `${summary.unverified_hazards} pending verification`,
      icon: AlertTriangle,
      color: 'text-amber-400',
      bg: 'bg-amber-400/10 border-amber-400/20',
    },
    {
      label: 'Verified Hazards',
      value: summary.verified_hazards,
      subtext: 'Confidence ≥ 0.70',
      icon: CheckCircle2,
      color: 'text-emerald-400',
      bg: 'bg-emerald-400/10 border-emerald-400/20',
    },
    {
      label: 'Critical / High Risk',
      value: summary.critical_hazards + summary.high_risk_hazards,
      subtext: `${summary.critical_hazards} Critical (Score ≥ 85)`,
      icon: Flame,
      color: 'text-rose-400',
      bg: 'bg-rose-400/10 border-rose-400/20',
    },
    {
      label: 'Total Ingested Events',
      value: summary.total_events,
      subtext: 'Via Mobile & Near-Miss Adapters',
      icon: Layers,
      color: 'text-indigo-400',
      bg: 'bg-indigo-400/10 border-indigo-400/20',
    },
  ];

  return (
    <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
      {cards.map((c, i) => {
        const Icon = c.icon;
        return (
          <div
            key={i}
            className={`p-4 rounded-xl border backdrop-blur-sm bg-slate-900/70 border-slate-800 flex items-center justify-between transition-all hover:border-slate-700`}
          >
            <div>
              <p className="text-xs font-medium uppercase tracking-wider text-slate-400">
                {c.label}
              </p>
              <h3 className="text-2xl font-bold text-white mt-1">{c.value}</h3>
              <p className="text-xs text-slate-400 mt-1">{c.subtext}</p>
            </div>
            <div className={`p-3 rounded-lg border ${c.bg}`}>
              <Icon className={`w-5 h-5 ${c.color}`} />
            </div>
          </div>
        );
      })}
    </div>
  );
};
