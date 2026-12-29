import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Bell, Check, CheckCheck } from 'lucide-react';
import { notificationApi } from '../api/devdeskApi';

export const NotificationsPage: React.FC = () => {
  const queryClient = useQueryClient();
  const [unreadOnly, setUnreadOnly] = useState(false);

  const { data: notifications = [], isLoading } = useQuery({
    queryKey: ['notifications', 'list', unreadOnly],
    queryFn: () => notificationApi.list(unreadOnly),
  });

  const markReadMutation = useMutation({
    mutationFn: notificationApi.markRead,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  });

  const markAllMutation = useMutation({
    mutationFn: notificationApi.markAllRead,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  });

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-[#172B4D]">Notifications</h2>
          <p className="text-sm text-[#626F86]">Real-time ticket updates delivered asynchronously via Kafka.</p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setUnreadOnly((prev) => !prev)}
            className={`rounded-md border px-3 py-1.5 text-xs font-semibold transition-all duration-200 ${
              unreadOnly
                ? 'border-[#0052CC] bg-[#E9F2FF] text-[#0052CC] hover:bg-[#CCE0FF] active:bg-[#B3D4FF]'
                : 'jira-btn-secondary'
            }`}
          >
            {unreadOnly ? 'Showing Unread' : 'Unread Only'}
          </button>
          <button
            type="button"
            onClick={() => markAllMutation.mutate()}
            disabled={markAllMutation.isPending}
            className="jira-btn-secondary inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-semibold"
          >
            <CheckCheck className="h-3.5 w-3.5" /> Mark all read
          </button>
        </div>
      </div>

      <div className="space-y-2.5">
        {isLoading ? (
          <p className="text-xs text-[#626F86]">Loading notifications...</p>
        ) : notifications.length === 0 ? (
          <div className="jira-card rounded-lg border border-[#DFE1E6] bg-[#F4F5F7] p-8 text-center text-xs text-[#626F86]">
            <Bell className="mx-auto mb-2 h-6 w-6 text-[#626F86]" />
            No notifications to display.
          </div>
        ) : (
          notifications.map((n) => (
            <div
              key={n.id}
              className={`jira-card flex items-start justify-between gap-4 rounded-lg border p-4 transition-all duration-200 hover:border-[#B3D4FF] ${
                n.read
                  ? 'border-[#DFE1E6] bg-white text-[#626F86]'
                  : 'border-[#B3D4FF] bg-[#E9F2FF]/60 text-[#172B4D]'
              }`}
            >
              <div>
                <div className="flex items-center gap-2">
                  <span className="rounded border border-[#B3D4FF] bg-[#E9F2FF] px-1.5 py-0.5 font-mono text-[10px] font-semibold text-[#0052CC]">
                    {n.type}
                  </span>
                  <span className="text-[11px] text-[#626F86]">{new Date(n.createdAt).toLocaleString()}</span>
                </div>
                <p className="mt-1.5 text-sm font-semibold text-[#172B4D]">{n.title}</p>
                <p className="mt-0.5 text-xs text-[#626F86]">{n.message}</p>
              </div>
              {!n.read && (
                <button
                  type="button"
                  onClick={() => markReadMutation.mutate(n.id)}
                  className="jira-btn-secondary inline-flex shrink-0 items-center gap-1 rounded-md px-2.5 py-1 text-xs font-semibold"
                >
                  <Check className="h-3.5 w-3.5" /> Read
                </button>
              )}
            </div>
          ))
        )}
      </div>
    </div>
  );
};
