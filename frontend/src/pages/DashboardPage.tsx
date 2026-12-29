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
      <div className="jira-card rounded-lg border border-[#DFE1E6] bg-[#F4F5F7] p-6">
        <span className="inline-flex items-center rounded bg-[#E9F2FF] px-2 py-0.5 text-[11px] font-semibold uppercase tracking-wider text-[#0052CC]">
          Workspace: {user?.tenantSlug}
        </span>
        <h2 className="mt-2 text-2xl font-bold text-[#172B4D]">Welcome back, {user?.fullName}</h2>
        <p className="mt-1 text-sm text-[#626F86]">
          Your session is scoped to tenant{' '}
          <span className="rounded bg-white px-1.5 py-0.5 font-mono text-xs text-[#172B4D] border border-[#DFE1E6]">
            {user?.tenantId}
          </span>{' '}
          with roles <span className="font-medium text-[#172B4D]">{user?.roles.join(', ')}</span>.
        </p>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {canReadDocs && (
          <Link
            to="/documents"
            className="jira-card jira-card-interactive group rounded-lg border border-[#DFE1E6] bg-white p-5"
          >
            <div className="inline-flex h-9 w-9 items-center justify-center rounded-md bg-[#E9F2FF] text-[#0052CC]">
              <FileText className="h-5 w-5" />
            </div>
            <p className="mt-3 text-2xl font-bold text-[#172B4D]">{docs?.length ?? '—'}</p>
            <p className="text-xs font-medium text-[#626F86]">Authorized Knowledge Documents</p>
          </Link>
        )}

        {canReadTickets && (
          <Link
            to="/tickets"
            className="jira-card jira-card-interactive group rounded-lg border border-[#DFE1E6] bg-white p-5"
          >
            <div className="inline-flex h-9 w-9 items-center justify-center rounded-md bg-[#E3FCEF] text-[#00875A]">
              <Ticket className="h-5 w-5" />
            </div>
            <p className="mt-3 text-2xl font-bold text-[#172B4D]">{tickets?.length ?? '—'}</p>
            <p className="text-xs font-medium text-[#626F86]">Visible Support Tickets</p>
          </Link>
        )}

        {hasPermission('RAG_CHAT') && (
          <Link
            to="/chat"
            className="jira-card jira-card-interactive group rounded-lg border border-[#DFE1E6] bg-white p-5"
          >
            <div className="inline-flex h-9 w-9 items-center justify-center rounded-md bg-[#EAE6FF] text-[#6554C0]">
              <Bot className="h-5 w-5" />
            </div>
            <p className="mt-3 text-lg font-bold text-[#172B4D]">Ask AI</p>
            <p className="text-xs font-medium text-[#626F86]">Grounded RAG Q&amp;A with Citations</p>
          </Link>
        )}

        {canReadAnalytics && (
          <Link
            to="/analytics"
            className="jira-card jira-card-interactive group rounded-lg border border-[#DFE1E6] bg-white p-5"
          >
            <div className="inline-flex h-9 w-9 items-center justify-center rounded-md bg-[#FFFAE6] text-[#FFAB00]">
              <ShieldCheck className="h-5 w-5" />
            </div>
            <p className="mt-3 text-2xl font-bold text-[#172B4D]">
              {analytics ? `${analytics.averageResolutionHours}h` : '—'}
            </p>
            <p className="text-xs font-medium text-[#626F86]">Avg Ticket Resolution Time</p>
          </Link>
        )}
      </div>

      <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-5">
        <h3 className="text-sm font-semibold text-[#172B4D]">Effective Permissions</h3>
        <div className="mt-3 flex flex-wrap gap-2">
          {user?.permissions.map((perm) => (
            <span
              key={perm}
              className="rounded border border-[#DFE1E6] bg-[#F4F5F7] px-2.5 py-1 font-mono text-xs font-medium text-[#172B4D]"
            >
              {perm}
            </span>
          ))}
        </div>
      </div>
    </div>
  );
};
