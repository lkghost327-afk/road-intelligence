import React from 'react';
import { ResponsiveContainer, BarChart, Bar, XAxis, YAxis, Tooltip, Cell } from 'recharts';
import { PieChart as PieIcon } from 'lucide-react';

interface TypeChartProps {
  typesCount: Record<string, number>;
}

const COLORS = ['#6366F1', '#EC4899', '#F59E0B', '#10B981', '#3B82F6', '#8B5CF6'];

export const TypeChart: React.FC<TypeChartProps> = ({ typesCount }) => {
  const data = Object.entries(typesCount).map(([type, count]) => ({
    name: type.replace('_', ' '),
    count,
  }));

  return (
    <div className="bg-slate-900/70 border border-slate-800 rounded-xl p-4 flex flex-col h-full shadow-lg">
      <div className="flex items-center space-x-2 pb-3 border-b border-slate-800">
        <PieIcon className="w-4 h-4 text-indigo-400" />
        <h3 className="text-sm font-semibold text-white uppercase tracking-wider">
          Hazard Distribution
        </h3>
      </div>

      <div className="mt-3 flex-1 min-h-[220px]">
        {data.length === 0 ? (
          <p className="text-xs text-slate-500 py-12 text-center italic">
            No hazard data available yet.
          </p>
        ) : (
          <ResponsiveContainer width="100%" height={220}>
            <BarChart data={data} margin={{ top: 10, right: 10, left: -20, bottom: 20 }}>
              <XAxis
                dataKey="name"
                stroke="#64748b"
                fontSize={11}
                tickLine={false}
                interval={0}
                angle={-25}
                textAnchor="end"
              />
              <YAxis stroke="#64748b" fontSize={11} tickLine={false} allowDecimals={false} />
              <Tooltip
                contentStyle={{
                  backgroundColor: '#0f172a',
                  borderColor: '#334155',
                  borderRadius: '8px',
                  fontSize: '12px',
                  color: '#f8fafc',
                }}
              />
              <Bar dataKey="count" radius={[4, 4, 0, 0]}>
                {data.map((_, index) => (
                  <Cell key={`cell-${index}`} fill={COLORS[index % COLORS.length]} />
                ))}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        )}
      </div>
    </div>
  );
};
