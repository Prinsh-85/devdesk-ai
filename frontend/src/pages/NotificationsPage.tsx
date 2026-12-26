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
          <h2 className="text-xl font-bold text-white">Notifications</h2>
          <p className="text-sm text-slate-400">Real-time ticket updates delivered asynchronously via Kafka.</p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setUnreadOnly((prev) => !prev)}
            className={`rounded-lg border px-3 py-1.5 text-xs font-medium ${
              unreadOnly
                ? 'border-indigo-500 bg-indigo-600/20 text-indigo-200'
                : 'border-slate-700 bg-slate-900 text-slate-300'
            }`}
          >
            {unreadOnly ? 'Showing Unread' : 'Unread Only'}
          </button>
          <button
            type="button"
            onClick={() => markAllMutation.mutate()}
            disabled={markAllMutation.isPending}
            className="inline-flex items-center gap-1.5 rounded-lg bg-slate-800 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-700"
          >
            <CheckCheck className="h-3.5 w-3.5" /> Mark all read
          </button>
        </div>
      </div>

      <div className="space-y-2">
        {isLoading ? (
          <p className="text-xs text-slate-400">Loading notifications...</p>
        ) : notifications.length === 0 ? (
          <div className="rounded-xl border border-slate-800 bg-slate-900/60 p-8 text-center text-xs text-slate-400">
            <Bell className="mx-auto mb-2 h-6 w-6 text-slate-500" />
            No notifications to display.
          </div>
        ) : (
          notifications.map((n) => (
            <div
              key={n.id}
              className={`flex items-start justify-between gap-4 rounded-xl border p-4 ${
                n.read
                  ? 'border-slate-800 bg-slate-900/50 text-slate-400'
                  : 'border-indigo-500/40 bg-indigo-950/20 text-slate-100'
              }`}
            >
              <div>
                <div className="flex items-center gap-2">
                  <span className="rounded bg-slate-800 px-1.5 py-0.5 font-mono text-[10px] text-indigo-300">
                    {n.type}
                  </span>
                  <span className="text-[11px] text-slate-500">{new Date(n.createdAt).toLocaleString()}</span>
                </div>
                <p className="mt-1 text-sm font-semibold">{n.title}</p>
                <p className="mt-0.5 text-xs opacity-90">{n.message}</p>
              </div>
              {!n.read && (
                <button
                  type="button"
                  onClick={() => markReadMutation.mutate(n.id)}
                  className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-slate-700 px-2.5 py-1 text-xs text-slate-200 hover:bg-slate-800"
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
