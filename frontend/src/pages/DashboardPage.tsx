import React from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Bot, FileText, ShieldCheck, Ticket } from 'lucide-react';
import { analyticsApi, documentApi, ticketApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';

export const DashboardPage: React.FC = () => {
  const { user, hasPermission, hasAnyPermission } = useAuth();

  const canReadDocs = hasPermission('DOCUMENT_READ');
  const canReadTickets = hasAnyPermission(['TICKET_READ_OWN', 'TICKET_READ_ASSIGNED', 'TICKET_READ_ALL']);
  const canReadAnalytics = hasPermission('ANALYTICS_READ');

  const { data: docs } = useQuery({
    queryKey: ['documents'],
    queryFn: documentApi.list,
    enabled: canReadDocs,
  });

  const { data: tickets } = useQuery({
    queryKey: ['tickets', 'ALL'],
    queryFn: () => ticketApi.list(),
    enabled: canReadTickets,
  });

  const { data: analytics } = useQuery({
    queryKey: ['analytics', 'overview'],
    queryFn: analyticsApi.overview,
    enabled: canReadAnalytics,
  });

  return (
    <div className="space-y-6">
      <div className="rounded-2xl border border-slate-800 bg-gradient-to-r from-indigo-950/60 via-slate-900 to-slate-900 p-6">
        <p className="text-xs font-semibold uppercase tracking-wider text-indigo-400">
          Workspace: {user?.tenantSlug}
        </p>
        <h2 className="mt-1 text-2xl font-bold text-white">Welcome back, {user?.fullName}</h2>
        <p className="mt-1 text-sm text-slate-400">
          Your session is scoped to tenant <span className="font-mono text-slate-300">{user?.tenantId}</span> with
          roles {user?.roles.join(', ')}.
        </p>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {canReadDocs && (
          <Link
            to="/documents"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 transition hover:border-indigo-500/40"
          >
            <FileText className="h-5 w-5 text-indigo-400" />
            <p className="mt-3 text-2xl font-bold text-white">{docs?.length ?? '—'}</p>
            <p className="text-xs text-slate-400">Authorized Knowledge Documents</p>
          </Link>
        )}

        {canReadTickets && (
          <Link
            to="/tickets"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 transition hover:border-indigo-500/40"
          >
            <Ticket className="h-5 w-5 text-emerald-400" />
            <p className="mt-3 text-2xl font-bold text-white">{tickets?.length ?? '—'}</p>
            <p className="text-xs text-slate-400">Visible Support Tickets</p>
          </Link>
        )}

        {hasPermission('RAG_CHAT') && (
          <Link
            to="/chat"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 transition hover:border-indigo-500/40"
          >
            <Bot className="h-5 w-5 text-violet-400" />
            <p className="mt-3 text-lg font-bold text-white">Ask AI</p>
            <p className="text-xs text-slate-400">Grounded RAG Q&amp;A with Citations</p>
          </Link>
        )}

        {canReadAnalytics && (
          <Link
            to="/analytics"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 transition hover:border-indigo-500/40"
          >
            <ShieldCheck className="h-5 w-5 text-amber-400" />
            <p className="mt-3 text-2xl font-bold text-white">
              {analytics ? `${analytics.averageResolutionHours}h` : '—'}
            </p>
            <p className="text-xs text-slate-400">Avg Ticket Resolution Time</p>
          </Link>
        )}
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900/60 p-5">
        <h3 className="text-sm font-semibold text-white">Effective Permissions</h3>
        <div className="mt-3 flex flex-wrap gap-2">
          {user?.permissions.map((perm) => (
            <span
              key={perm}
              className="rounded-md border border-slate-700 bg-slate-950 px-2.5 py-1 font-mono text-xs text-slate-300"
            >
              {perm}
            </span>
          ))}
        </div>
      </div>
    </div>
  );
};
