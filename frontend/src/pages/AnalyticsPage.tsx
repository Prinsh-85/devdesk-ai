import React from 'react';
import { useQuery } from '@tanstack/react-query';
import { analyticsApi } from '../api/devdeskApi';

const BreakdownCard: React.FC<{ title: string; counts: Record<string, number>; total: number }> = ({
  title,
  counts,
  total,
}) => {
  const entries = Object.entries(counts);
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
      <h3 className="text-sm font-semibold text-white">{title}</h3>
      {entries.length === 0 ? (
        <p className="mt-3 text-xs text-slate-500">No metrics recorded yet.</p>
      ) : (
        <div className="mt-4 space-y-3">
          {entries.map(([key, count]) => {
            const pct = total > 0 ? Math.round((count / total) * 100) : 0;
            return (
              <div key={key} className="space-y-1">
                <div className="flex justify-between text-xs">
                  <span className="font-medium text-slate-300">{key}</span>
                  <span className="text-slate-400">
                    {count} ({pct}%)
                  </span>
                </div>
                <div className="h-2 overflow-hidden rounded-full bg-slate-800">
                  <div className="h-full rounded-full bg-indigo-500" style={{ width: `${pct}%` }} />
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

export const AnalyticsPage: React.FC = () => {
  const { data: overview, isLoading } = useQuery({
    queryKey: ['analytics', 'overview'],
    queryFn: analyticsApi.overview,
  });

  if (isLoading) {
    return <p className="text-sm text-slate-400">Loading tenant analytics...</p>;
  }

  if (!overview) {
    return <p className="text-sm text-slate-400">Analytics data unavailable.</p>;
  }

  const metrics = [
    { label: 'Total Tickets', value: overview.totalTickets },
    { label: 'Open', value: overview.openTickets },
    { label: 'In Progress', value: overview.inProgressTickets },
    { label: 'Resolved + Closed', value: overview.resolvedTickets + overview.closedTickets },
    { label: 'Unassigned', value: overview.unassignedTickets },
    { label: 'Avg Resolution', value: `${overview.averageResolutionHours}h` },
    { label: 'Active Documents', value: overview.activeDocuments },
    {
      label: 'Knowledge Storage',
      value: `${(overview.totalDocumentStorageBytes / (1024 * 1024)).toFixed(2)} MB`,
    },
  ];

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-white">Tenant Analytics</h2>
        <p className="text-sm text-slate-400">
          Real-time support &amp; knowledge metrics computed from Kafka business events for tenant{' '}
          <span className="font-mono text-slate-300">{overview.tenantId}</span>.
        </p>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {metrics.map((m) => (
          <div key={m.label} className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
            <p className="text-xs text-slate-400">{m.label}</p>
            <p className="mt-1.5 text-2xl font-bold text-white">{m.value}</p>
          </div>
        ))}
      </div>

      <div className="grid gap-5 lg:grid-cols-3">
        <BreakdownCard title="Tickets by Status" counts={overview.ticketsByStatus} total={overview.totalTickets} />
        <BreakdownCard title="Tickets by Priority" counts={overview.ticketsByPriority} total={overview.totalTickets} />
        <BreakdownCard title="Tickets by Category" counts={overview.ticketsByCategory} total={overview.totalTickets} />
      </div>
    </div>
  );
};
