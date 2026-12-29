import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { History, Link2, Lock, Plus, Send } from 'lucide-react';
import { rbacApi, ticketApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';
import { extractApiError } from '../lib/apiClient';
import type { TicketPriority, TicketRelationshipType, TicketStatus } from '../types/api';

const STATUS_OPTIONS: TicketStatus[] = ['OPEN', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER', 'RESOLVED', 'CLOSED'];
const RELATIONSHIP_OPTIONS: { value: TicketRelationshipType; label: string }[] = [
  { value: 'FOLLOW_UP', label: 'FOLLOW_UP — Follow-up to a previous ticket' },
  { value: 'RELATES_TO', label: 'RELATES_TO — Related issue' },
  { value: 'DUPLICATES', label: 'DUPLICATES — Duplicate of another ticket' },
  { value: 'CAUSED_BY', label: 'CAUSED_BY — Issue caused by another ticket' },
  { value: 'BLOCKS', label: 'BLOCKS — One ticket blocks another' },
  { value: 'DEPENDS_ON', label: 'DEPENDS_ON — One ticket depends on another' },
];

export const TicketsPage: React.FC = () => {
  const { user, hasPermission, hasAnyPermission } = useAuth();
  const queryClient = useQueryClient();

  const canCreate = hasPermission('TICKET_CREATE');
  const canAssign = hasPermission('TICKET_ASSIGN');
  const canUpdateStatus = hasPermission('TICKET_UPDATE_STATUS');
  const canAddInternalNote = hasAnyPermission(['TICKET_READ_ALL', 'TICKET_READ_ASSIGNED']);
  const canListUsers = hasPermission('USER_MANAGE');

  const [statusFilter, setStatusFilter] = useState<TicketStatus | ''>('');
  const [selectedTicketId, setSelectedTicketId] = useState<string | null>(null);
  const [showCreate, setShowCreate] = useState(false);

  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [category, setCategory] = useState('IT_SUPPORT');
  const [priority, setPriority] = useState<TicketPriority>('MEDIUM');
  const [relatedSource, setRelatedSource] = useState<{
    id: string;
    ticketNumber: string;
    title: string;
  } | null>(null);
  const [relationshipType, setRelationshipType] = useState<TicketRelationshipType>('FOLLOW_UP');
  const [linkTargetId, setLinkTargetId] = useState('');
  const [linkRelType, setLinkRelType] = useState<TicketRelationshipType>('RELATES_TO');

  const [assigneeId, setAssigneeId] = useState('');
  const [nextStatus, setNextStatus] = useState<TicketStatus>('IN_PROGRESS');
  const [resolutionNote, setResolutionNote] = useState('');
  const [commentBody, setCommentBody] = useState('');
  const [internalNote, setInternalNote] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const { data: tickets = [], isLoading } = useQuery({
    queryKey: ['tickets', statusFilter || 'ALL'],
    queryFn: () => ticketApi.list(statusFilter || undefined),
  });

  const { data: detail } = useQuery({
    queryKey: ['tickets', 'detail', selectedTicketId],
    queryFn: () => ticketApi.get(selectedTicketId!),
    enabled: Boolean(selectedTicketId),
  });

  const isTicketClosed = detail?.ticket.status === 'CLOSED';
  const closedTooltip = 'This ticket is permanently closed and cannot be modified or reopened.';

  const { data: users = [] } = useQuery({
    queryKey: ['rbac', 'users'],
    queryFn: rbacApi.listUsers,
    enabled: canAssign && canListUsers,
  });

  const createMutation = useMutation({
    mutationFn: () =>
      ticketApi.create({
        title,
        description,
        category,
        priority,
        relatedTicketId: relatedSource?.id,
        relationshipType: relatedSource ? relationshipType : undefined,
      }),
    onSuccess: (created) => {
      setShowCreate(false);
      setTitle('');
      setDescription('');
      setRelatedSource(null);
      setRelationshipType('FOLLOW_UP');
      setSelectedTicketId(created.id);
      setActionError(null);
      queryClient.invalidateQueries({ queryKey: ['tickets'] });
    },
    onError: (err) => setActionError(extractApiError(err)),
  });

  const linkMutation = useMutation({
    mutationFn: () => ticketApi.addLink(selectedTicketId!, linkTargetId, linkRelType),
    onSuccess: () => {
      setLinkTargetId('');
      setActionError(null);
      queryClient.invalidateQueries({ queryKey: ['tickets', 'detail', selectedTicketId] });
      queryClient.invalidateQueries({ queryKey: ['tickets', 'detail', linkTargetId] });
    },
    onError: (err) => setActionError(extractApiError(err)),
  });

  const startRelatedTicket = () => {
    if (!detail) return;
    setRelatedSource({
      id: detail.ticket.id,
      ticketNumber: detail.ticket.ticketNumber,
      title: detail.ticket.title,
    });
    setRelationshipType('FOLLOW_UP');
    setCategory(detail.ticket.category);
    setPriority(detail.ticket.priority);
    setTitle('');
    setDescription('');
    setActionError(null);
    setShowCreate(true);
  };

  const assignMutation = useMutation({
    mutationFn: () => {
      const selectedAssignee = users.find((u) => u.id === assigneeId);
      return ticketApi.assign(selectedTicketId!, assigneeId, selectedAssignee?.fullName);
    },
    onSuccess: () => {
      setActionError(null);
      queryClient.invalidateQueries({ queryKey: ['tickets'] });
    },
    onError: (err) => setActionError(extractApiError(err)),
  });

  const statusMutation = useMutation({
    mutationFn: () => ticketApi.updateStatus(selectedTicketId!, nextStatus, resolutionNote),
    onSuccess: () => {
      setResolutionNote('');
      setActionError(null);
      queryClient.invalidateQueries({ queryKey: ['tickets'] });
    },
    onError: (err) => setActionError(extractApiError(err)),
  });

  const commentMutation = useMutation({
    mutationFn: () => ticketApi.addComment(selectedTicketId!, commentBody, internalNote),
    onSuccess: () => {
      setCommentBody('');
      setInternalNote(false);
      setActionError(null);
      queryClient.invalidateQueries({ queryKey: ['tickets', 'detail', selectedTicketId] });
    },
    onError: (err) => setActionError(extractApiError(err)),
  });

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-[#172B4D]">Support Tickets</h2>
          <p className="text-sm text-[#626F86]">Record-level access enforced by tenant and role permissions.</p>
        </div>
        <div className="flex items-center gap-2">
          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value as TicketStatus | '')}
            className="rounded-md border border-[#DFE1E6] bg-white px-3 py-2 text-xs font-medium text-[#172B4D] transition-colors duration-200 hover:border-[#0052CC] focus:border-[#0C66E4] focus:outline-none"
          >
            <option value="">All statuses</option>
            {STATUS_OPTIONS.map((s) => (
              <option key={s} value={s}>{s}</option>
            ))}
          </select>
          {canCreate && (
            <button
              type="button"
              onClick={() => setShowCreate((prev) => !prev)}
              className="jira-btn-primary inline-flex items-center gap-1.5 rounded-md px-3.5 py-2 text-xs font-semibold"
            >
              <Plus className="h-4 w-4" /> New Ticket
            </button>
          )}
        </div>
      </div>

      {actionError && (
        <div className="rounded-md border border-[#FFBDAD] bg-[#FFEBE6] px-4 py-2 text-xs font-medium text-[#DE350B]">
          {actionError}
        </div>
      )}

      {showCreate && (
        <form
          onSubmit={(e) => { e.preventDefault(); createMutation.mutate(); }}
          className="jira-card grid gap-3 rounded-lg border border-[#DFE1E6] bg-white p-5 sm:grid-cols-2"
        >
          {relatedSource && (
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-md border border-[#B3D4FF] bg-[#E9F2FF] px-3.5 py-2.5 text-xs text-[#172B4D] sm:col-span-2">
              <div className="flex items-center gap-2">
                <Link2 className="h-4 w-4 shrink-0 text-[#0052CC]" />
                <span>
                  Reporting related ticket linked to{' '}
                  <strong className="font-mono text-[#0052CC]">{relatedSource.ticketNumber}</strong>:{' '}
                  {relatedSource.title}
                </span>
              </div>
              <button
                type="button"
                onClick={() => setRelatedSource(null)}
                className="jira-btn-secondary rounded px-2 py-1 text-[11px] font-semibold"
              >
                Unlink
              </button>
            </div>
          )}
          <input
            type="text"
            required
            placeholder="Ticket title"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            className="rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20 sm:col-span-2"
          />
          {relatedSource && (
            <select
              aria-label="Relationship type"
              value={relationshipType}
              onChange={(e) => setRelationshipType(e.target.value as TicketRelationshipType)}
              className="rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20 sm:col-span-2"
            >
              {RELATIONSHIP_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          )}
          <input
            type="text"
            placeholder="Category (e.g. ACCESS, IT_SUPPORT)"
            value={category}
            onChange={(e) => setCategory(e.target.value)}
            className="rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
          />
          <select
            value={priority}
            onChange={(e) => setPriority(e.target.value as TicketPriority)}
            className="rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
          >
            <option value="LOW">LOW</option>
            <option value="MEDIUM">MEDIUM</option>
            <option value="HIGH">HIGH</option>
            <option value="URGENT">URGENT</option>
          </select>
          <textarea
            required
            rows={3}
            placeholder="Describe the issue..."
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            className="rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20 sm:col-span-2"
          />
          <div className="sm:col-span-2">
            <button
              type="submit"
              disabled={createMutation.isPending}
              className="jira-btn-primary rounded-md px-4 py-2 text-xs font-semibold"
            >
              {createMutation.isPending ? 'Submitting...' : 'Submit Ticket'}
            </button>
          </div>
        </form>
      )}

      <div className="grid gap-5 lg:grid-cols-[340px_1fr]">
        <div className="jira-card space-y-2 rounded-lg border border-[#DFE1E6] bg-[#F4F5F7] p-3">
          {isLoading ? (
            <p className="p-3 text-xs text-[#626F86]">Loading tickets...</p>
          ) : tickets.length === 0 ? (
            <p className="p-3 text-xs text-[#626F86]">No tickets found.</p>
          ) : (
            tickets.map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => {
                  setSelectedTicketId(t.id);
                  setNextStatus(t.status);
                  setAssigneeId(t.assignedTo ?? '');
                }}
                className={`w-full rounded-md border p-3 text-left transition-all duration-200 ${
                  selectedTicketId === t.id
                    ? 'border-[#0052CC] bg-[#E9F2FF] shadow-xs'
                    : 'border-[#DFE1E6] bg-white hover:border-[#0052CC] hover:bg-[#E9F2FF]/45 hover:shadow-xs'
                }`}
              >
                <div className="flex items-center justify-between text-[11px]">
                  <span className="font-mono font-semibold text-[#0052CC]">{t.ticketNumber}</span>
                  <span
                    className={`rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                      t.priority === 'URGENT' || t.priority === 'HIGH'
                        ? 'bg-[#FFEBE6] text-[#DE350B]'
                        : t.priority === 'MEDIUM'
                          ? 'bg-[#FFFAE6] text-[#974F0C]'
                          : 'bg-[#F4F5F7] text-[#626F86]'
                    }`}
                  >
                    {t.priority}
                  </span>
                </div>
                <p className="mt-1 truncate text-sm font-semibold text-[#172B4D]">{t.title}</p>
                <p className="mt-1 text-[11px] text-[#626F86]">
                  Status: <span className="font-semibold text-[#172B4D]">{t.status}</span>
                </p>
              </button>
            ))
          )}
        </div>

        <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-5">
          {!detail ? (
            <p className="text-sm text-[#626F86]">Select a ticket to inspect details, workflow status, and comments.</p>
          ) : (
            <div className="space-y-5">
              <div className="border-b border-[#DFE1E6] pb-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="font-mono text-xs font-semibold text-[#0052CC]">{detail.ticket.ticketNumber}</span>
                  <span
                    className={`inline-flex items-center gap-1 rounded px-2 py-0.5 text-xs font-semibold ${
                      detail.ticket.status === 'CLOSED'
                        ? 'border border-[#C1C7D0] bg-[#DFE1E6] text-[#172B4D]'
                        : detail.ticket.status === 'RESOLVED'
                          ? 'bg-[#E3FCEF] text-[#00875A]'
                          : detail.ticket.status === 'IN_PROGRESS'
                            ? 'bg-[#FFFAE6] text-[#974F0C]'
                            : 'bg-[#E9F2FF] text-[#0052CC]'
                    }`}
                  >
                    {isTicketClosed && <Lock className="h-3 w-3" />}
                    {detail.ticket.status}
                  </span>
                </div>
                <h3 className="mt-2 text-lg font-bold text-[#172B4D]">{detail.ticket.title}</h3>
                <p className="mt-2 whitespace-pre-wrap text-sm text-[#172B4D]">{detail.ticket.description}</p>
                <div className="mt-3 flex flex-wrap gap-4 text-xs text-[#626F86]">
                  <span>
                    Priority: <strong className="text-[#172B4D]">{detail.ticket.priority}</strong>
                  </span>
                  <span>
                    Category: <strong className="text-[#172B4D]">{detail.ticket.category}</strong>
                  </span>
                  <span>
                    Assigned:{' '}
                    <strong className="text-[#172B4D]">
                      {!detail.ticket.assignedTo
                        ? 'Unassigned'
                        : detail.ticket.assignedToName ||
                          users.find((u) => u.id === detail.ticket.assignedTo)?.fullName ||
                          (detail.ticket.assignedTo === user?.id ? user.fullName : detail.ticket.assignedTo)}
                    </strong>
                  </span>
                </div>
              </div>

              {isTicketClosed && (
                <div
                  role="status"
                  className="flex flex-wrap items-center justify-between gap-3 rounded-md border border-[#DFE1E6] bg-[#F4F5F7] px-3.5 py-2.5 text-xs font-medium text-[#172B4D]"
                >
                  <div className="flex items-center gap-2">
                    <Lock className="h-3.5 w-3.5 shrink-0 text-[#626F86]" />
                    <span>{closedTooltip}</span>
                  </div>
                  {canCreate && (
                    <button
                      type="button"
                      onClick={startRelatedTicket}
                      className="jira-btn-primary inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-semibold"
                    >
                      <Link2 className="h-3.5 w-3.5" /> Report Related Issue
                    </button>
                  )}
                </div>
              )}

              {(canAssign || canUpdateStatus) && (
                <div className="grid gap-4 rounded-md border border-[#DFE1E6] bg-[#F4F5F7] p-4 sm:grid-cols-2">
                  {canAssign && (
                    <div className="space-y-2" title={isTicketClosed ? closedTooltip : undefined}>
                      <label className="block text-xs font-semibold text-[#172B4D]">Assign Support Agent</label>
                      {users.length > 0 ? (
                        <select
                          value={assigneeId}
                          disabled={isTicketClosed}
                          onChange={(e) => setAssigneeId(e.target.value)}
                          className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] transition-colors duration-200 hover:border-[#0052CC] focus:border-[#0C66E4] focus:outline-none disabled:bg-[#F4F5F7] disabled:text-[#626F86] disabled:hover:border-[#DFE1E6]"
                        >
                          <option value="">Select user...</option>
                          {users.map((u) => (
                            <option key={u.id} value={u.id}>
                              {u.fullName} ({u.roles.join(', ')})
                            </option>
                          ))}
                        </select>
                      ) : (
                        <input
                          type="text"
                          value={assigneeId}
                          disabled={isTicketClosed}
                          onChange={(e) => setAssigneeId(e.target.value)}
                          placeholder="Assignee UUID"
                          className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] focus:border-[#0C66E4] focus:outline-none disabled:bg-[#F4F5F7] disabled:text-[#626F86]"
                        />
                      )}
                      <button
                        type="button"
                        disabled={isTicketClosed || !assigneeId || assignMutation.isPending}
                        title={isTicketClosed ? closedTooltip : undefined}
                        onClick={() => {
                          if (!isTicketClosed) assignMutation.mutate();
                        }}
                        className="jira-btn-primary rounded-md px-3 py-1.5 text-xs font-semibold"
                      >
                        Assign Ticket
                      </button>
                    </div>
                  )}

                  {canUpdateStatus && (
                    <div className="space-y-2" title={isTicketClosed ? closedTooltip : undefined}>
                      <label className="block text-xs font-semibold text-[#172B4D]">Update Workflow Status</label>
                      <select
                        value={nextStatus}
                        disabled={isTicketClosed}
                        onChange={(e) => setNextStatus(e.target.value as TicketStatus)}
                        className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] transition-colors duration-200 hover:border-[#0052CC] focus:border-[#0C66E4] focus:outline-none disabled:bg-[#F4F5F7] disabled:text-[#626F86] disabled:hover:border-[#DFE1E6]"
                      >
                        {STATUS_OPTIONS.map((s) => (
                          <option key={s} value={s}>{s}</option>
                        ))}
                      </select>
                      <input
                        type="text"
                        value={resolutionNote}
                        disabled={isTicketClosed}
                        onChange={(e) => setResolutionNote(e.target.value)}
                        placeholder={isTicketClosed ? 'Closed tickets cannot be edited' : 'Optional resolution note'}
                        className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:outline-none disabled:bg-[#F4F5F7] disabled:text-[#626F86]"
                      />
                      <button
                        type="button"
                        disabled={isTicketClosed || statusMutation.isPending}
                        title={isTicketClosed ? closedTooltip : undefined}
                        onClick={() => {
                          if (!isTicketClosed) statusMutation.mutate();
                        }}
                        className="jira-btn-success rounded-md px-3 py-1.5 text-xs font-semibold"
                      >
                        Save Status
                      </button>
                    </div>
                  )}
                </div>
              )}

              <div className="space-y-3 border-t border-[#DFE1E6] pt-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h4 className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-[#626F86]">
                    <Link2 className="h-3.5 w-3.5 text-[#0052CC]" />
                    Related Tickets ({detail.links?.length ?? 0})
                  </h4>
                </div>

                {(detail.links?.length ?? 0) === 0 ? (
                  <p className="text-xs text-[#626F86]">No linked tickets.</p>
                ) : (
                  <div className="space-y-1.5">
                    {detail.links!.map((lnk) => (
                      <div
                        key={lnk.id}
                        className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs transition-colors duration-200 hover:border-[#B3D4FF] hover:bg-[#E9F2FF]/45"
                      >
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="rounded border border-[#C0B6F2] bg-[#EAE6FF] px-1.5 py-0.5 font-mono text-[10px] font-semibold text-[#6554C0]">
                            {lnk.relationshipType}
                          </span>
                          <span className="text-[11px] text-[#626F86]">
                            {lnk.direction === 'OUTGOING' ? 'Related to:' : 'Referenced by:'}
                          </span>
                          <button
                            type="button"
                            onClick={() => setSelectedTicketId(lnk.linkedTicketId)}
                            className="font-mono font-semibold text-[#0052CC] hover:underline"
                          >
                            {lnk.linkedTicketNumber}
                          </button>
                          <span className="font-medium text-[#172B4D]">{lnk.linkedTicketTitle}</span>
                        </div>
                        <span
                          className={`rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                            lnk.linkedTicketStatus === 'CLOSED'
                              ? 'bg-[#DFE1E6] text-[#172B4D]'
                              : lnk.linkedTicketStatus === 'RESOLVED'
                                ? 'bg-[#E3FCEF] text-[#00875A]'
                                : 'bg-[#E9F2FF] text-[#0052CC]'
                          }`}
                        >
                          {lnk.linkedTicketStatus}
                        </span>
                      </div>
                    ))}
                  </div>
                )}

                {!isTicketClosed && tickets.some((t) => t.id !== detail.ticket.id) && (
                  <div className="flex flex-wrap items-center gap-2 pt-1">
                    <select
                      aria-label="Link relationship type"
                      value={linkRelType}
                      onChange={(e) => setLinkRelType(e.target.value as TicketRelationshipType)}
                      className="rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] focus:border-[#0C66E4] focus:outline-none"
                    >
                      {RELATIONSHIP_OPTIONS.map((opt) => (
                        <option key={opt.value} value={opt.value}>
                          {opt.value}
                        </option>
                      ))}
                    </select>
                    <select
                      aria-label="Target ticket to link"
                      value={linkTargetId}
                      onChange={(e) => setLinkTargetId(e.target.value)}
                      className="min-w-[200px] flex-1 rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] focus:border-[#0C66E4] focus:outline-none"
                    >
                      <option value="">Link to another ticket...</option>
                      {tickets
                        .filter((t) => t.id !== detail.ticket.id)
                        .map((t) => (
                          <option key={t.id} value={t.id}>
                            {t.ticketNumber} — {t.title} ({t.status})
                          </option>
                        ))}
                    </select>
                    <button
                      type="button"
                      disabled={!linkTargetId || linkMutation.isPending}
                      onClick={() => linkMutation.mutate()}
                      className="jira-btn-secondary rounded-md px-3 py-1.5 text-xs font-semibold"
                    >
                      Link Ticket
                    </button>
                  </div>
                )}
              </div>

              {(detail.auditLogs?.length ?? 0) > 0 && (
                <div className="space-y-2 border-t border-[#DFE1E6] pt-4">
                  <h4 className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-[#626F86]">
                    <History className="h-3.5 w-3.5 text-[#626F86]" />
                    Audit History ({detail.auditLogs!.length})
                  </h4>
                  <div className="space-y-1.5">
                    {detail.auditLogs!.map((entry) => (
                      <div
                        key={entry.id}
                        className="flex flex-wrap items-center justify-between gap-2 rounded border border-[#DFE1E6] bg-[#F4F5F7]/70 px-3 py-1.5 text-[11px]"
                      >
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="rounded bg-white px-1.5 py-0.5 font-mono font-semibold text-[#172B4D] border border-[#DFE1E6]">
                            {entry.action}
                          </span>
                          <span className="text-[#172B4D]">{entry.details}</span>
                        </div>
                        <span className="text-[#626F86]">
                          {entry.actorEmail ?? entry.actorId} · {new Date(entry.createdAt).toLocaleString()}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              <div className="space-y-3 border-t border-[#DFE1E6] pt-4">
                <h4 className="text-xs font-semibold uppercase tracking-wider text-[#626F86]">
                  Comments ({detail.comments.length})
                </h4>
                <div className="space-y-2">
                  {detail.comments.map((c) => (
                    <div
                      key={c.id}
                      className={`rounded-md border p-3 text-xs ${
                        c.internalNote
                          ? 'border-[#FFE380] bg-[#FFFAE6]'
                          : 'border-[#DFE1E6] bg-[#FAFBFC]'
                      }`}
                    >
                      <div className="flex items-center justify-between text-[#626F86]">
                        <span className="font-semibold text-[#172B4D]">{c.authorEmail ?? c.authorId}</span>
                        <span>
                          {c.internalNote ? 'Internal Note · ' : ''}
                          {new Date(c.createdAt).toLocaleString()}
                        </span>
                      </div>
                      <p className="mt-1.5 text-[#172B4D]">{c.body}</p>
                    </div>
                  ))}
                </div>

                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    if (!isTicketClosed && commentBody.trim()) commentMutation.mutate();
                  }}
                  title={isTicketClosed ? closedTooltip : undefined}
                  className="space-y-2 pt-2"
                >
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={commentBody}
                      disabled={isTicketClosed}
                      onChange={(e) => setCommentBody(e.target.value)}
                      placeholder={
                        isTicketClosed
                          ? 'This ticket is permanently closed. Comments are disabled.'
                          : 'Write a reply...'
                      }
                      className="flex-1 rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20 disabled:bg-[#F4F5F7] disabled:text-[#626F86]"
                    />
                    <button
                      type="submit"
                      disabled={isTicketClosed || commentMutation.isPending || !commentBody.trim()}
                      title={isTicketClosed ? closedTooltip : undefined}
                      className="jira-btn-primary inline-flex items-center gap-1.5 rounded-md px-3.5 py-2 text-xs font-semibold"
                    >
                      <Send className="h-3.5 w-3.5" /> Reply
                    </button>
                  </div>
                  {canAddInternalNote && (
                    <label
                      className={`inline-flex items-center gap-2 text-xs font-medium text-[#974F0C] ${
                        isTicketClosed ? 'cursor-not-allowed opacity-60' : 'cursor-pointer'
                      }`}
                    >
                      <input
                        type="checkbox"
                        checked={internalNote}
                        disabled={isTicketClosed}
                        onChange={(e) => setInternalNote(e.target.checked)}
                        className="accent-[#FFAB00]"
                      />
                      Internal support note (hidden from ticket creator)
                    </label>
                  )}
                </form>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
