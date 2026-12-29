import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, Send } from 'lucide-react';
import { rbacApi, ticketApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';
import { extractApiError } from '../lib/apiClient';
import type { TicketPriority, TicketStatus } from '../types/api';

const STATUS_OPTIONS: TicketStatus[] = ['OPEN', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER', 'RESOLVED', 'CLOSED'];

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

  const { data: users = [] } = useQuery({
    queryKey: ['rbac', 'users'],
    queryFn: rbacApi.listUsers,
    enabled: canAssign && canListUsers,
  });

  const createMutation = useMutation({
    mutationFn: () => ticketApi.create({ title, description, category, priority }),
    onSuccess: (created) => {
      setShowCreate(false);
      setTitle('');
      setDescription('');
      setSelectedTicketId(created.id);
      setActionError(null);
      queryClient.invalidateQueries({ queryKey: ['tickets'] });
    },
    onError: (err) => setActionError(extractApiError(err)),
  });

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
          <input
            type="text"
            required
            placeholder="Ticket title"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            className="rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20 sm:col-span-2"
          />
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
                    className={`rounded px-2 py-0.5 text-xs font-semibold ${
                      detail.ticket.status === 'RESOLVED' || detail.ticket.status === 'CLOSED'
                        ? 'bg-[#E3FCEF] text-[#00875A]'
                        : detail.ticket.status === 'IN_PROGRESS'
                          ? 'bg-[#FFFAE6] text-[#974F0C]'
                          : 'bg-[#E9F2FF] text-[#0052CC]'
                    }`}
                  >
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

              {(canAssign || canUpdateStatus) && (
                <div className="grid gap-4 rounded-md border border-[#DFE1E6] bg-[#F4F5F7] p-4 sm:grid-cols-2">
                  {canAssign && (
                    <div className="space-y-2">
                      <label className="block text-xs font-semibold text-[#172B4D]">Assign Support Agent</label>
                      {users.length > 0 ? (
                        <select
                          value={assigneeId}
                          onChange={(e) => setAssigneeId(e.target.value)}
                          className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] transition-colors duration-200 hover:border-[#0052CC] focus:border-[#0C66E4] focus:outline-none"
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
                          onChange={(e) => setAssigneeId(e.target.value)}
                          placeholder="Assignee UUID"
                          className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] focus:border-[#0C66E4] focus:outline-none"
                        />
                      )}
                      <button
                        type="button"
                        disabled={!assigneeId || assignMutation.isPending}
                        onClick={() => assignMutation.mutate()}
                        className="jira-btn-primary rounded-md px-3 py-1.5 text-xs font-semibold"
                      >
                        Assign Ticket
                      </button>
                    </div>
                  )}

                  {canUpdateStatus && (
                    <div className="space-y-2">
                      <label className="block text-xs font-semibold text-[#172B4D]">Update Workflow Status</label>
                      <select
                        value={nextStatus}
                        onChange={(e) => setNextStatus(e.target.value as TicketStatus)}
                        className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] transition-colors duration-200 hover:border-[#0052CC] focus:border-[#0C66E4] focus:outline-none"
                      >
                        {STATUS_OPTIONS.map((s) => (
                          <option key={s} value={s}>{s}</option>
                        ))}
                      </select>
                      <input
                        type="text"
                        value={resolutionNote}
                        onChange={(e) => setResolutionNote(e.target.value)}
                        placeholder="Optional resolution note"
                        className="w-full rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:outline-none"
                      />
                      <button
                        type="button"
                        disabled={statusMutation.isPending}
                        onClick={() => statusMutation.mutate()}
                        className="jira-btn-success rounded-md px-3 py-1.5 text-xs font-semibold"
                      >
                        Save Status
                      </button>
                    </div>
                  )}
                </div>
              )}

              <div className="space-y-3">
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
                  onSubmit={(e) => { e.preventDefault(); if (commentBody.trim()) commentMutation.mutate(); }}
                  className="space-y-2 pt-2"
                >
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={commentBody}
                      onChange={(e) => setCommentBody(e.target.value)}
                      placeholder="Write a reply..."
                      className="flex-1 rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
                    />
                    <button
                      type="submit"
                      disabled={commentMutation.isPending || !commentBody.trim()}
                      className="jira-btn-primary inline-flex items-center gap-1.5 rounded-md px-3.5 py-2 text-xs font-semibold"
                    >
                      <Send className="h-3.5 w-3.5" /> Reply
                    </button>
                  </div>
                  {canAddInternalNote && (
                    <label className="inline-flex cursor-pointer items-center gap-2 text-xs font-medium text-[#974F0C]">
                      <input
                        type="checkbox"
                        checked={internalNote}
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
