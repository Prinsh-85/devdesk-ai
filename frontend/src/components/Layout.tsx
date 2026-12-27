import React from 'react';
import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  BarChart3,
  Bell,
  Bot,
  Building2,
  FileText,
  LayoutDashboard,
  LogOut,
  ShieldCheck,
  Ticket,
} from 'lucide-react';
import { notificationApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';

interface NavItem {
  to: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  visible: boolean;
  badge?: number;
}

export const Layout: React.FC = () => {
  const { user, logout, hasPermission, hasAnyPermission, hasRole } = useAuth();
  const navigate = useNavigate();

  const canReadNotifications = hasPermission('NOTIFICATION_READ');
  const { data: unreadData } = useQuery({
    queryKey: ['notifications', 'unread-count', user?.id],
    queryFn: notificationApi.unreadCount,
    enabled: canReadNotifications,
    refetchInterval: 20_000,
  });

  const navItems: NavItem[] = [
    { to: '/', label: 'Overview', icon: LayoutDashboard, visible: true },
    { to: '/chat', label: 'AI Assistant', icon: Bot, visible: hasPermission('RAG_CHAT') },
    {
      to: '/documents',
      label: 'Knowledge Base',
      icon: FileText,
      visible: hasAnyPermission(['DOCUMENT_READ', 'DOCUMENT_UPLOAD', 'RAG_SEARCH']),
    },
    {
      to: '/tickets',
      label: 'Support Tickets',
      icon: Ticket,
      visible: hasAnyPermission(['TICKET_CREATE', 'TICKET_READ_OWN', 'TICKET_READ_ASSIGNED', 'TICKET_READ_ALL']),
    },
    {
      to: '/notifications',
      label: 'Notifications',
      icon: Bell,
      visible: canReadNotifications,
      badge: unreadData?.unreadCount,
    },
    {
      to: '/analytics',
      label: 'Analytics',
      icon: BarChart3,
      visible: hasPermission('ANALYTICS_READ'),
    },
    {
      to: '/admin/rbac',
      label: 'Users & RBAC',
      icon: ShieldCheck,
      visible: hasAnyPermission(['ROLE_MANAGE', 'USER_MANAGE']),
    },
    {
      to: '/platform/tenants',
      label: 'Platform Governance',
      icon: Building2,
      visible:
        hasRole('SUPER_ADMIN') &&
        hasAnyPermission([
          'TENANT_MANAGE',
          'PLATFORM_ANALYTICS_READ',
          'PLATFORM_ADMIN_MANAGE',
          'PLATFORM_SETTINGS_MANAGE',
        ]),
    },
  ];

  const handleLogout = async () => {
    await logout();
    navigate('/login');
  };

  return (
    <div className="flex min-h-screen bg-slate-950 text-slate-100">
      <aside className="flex w-64 shrink-0 flex-col border-r border-slate-800 bg-slate-900/70">
        <div className="border-b border-slate-800 px-5 py-4">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-indigo-600 font-bold text-white">
              D
            </div>
            <div>
              <h1 className="text-sm font-bold tracking-wide text-white">DevDesk AI</h1>
              <p className="text-xs text-slate-400">Tenant: {user?.tenantSlug ?? '—'}</p>
            </div>
          </div>
        </div>

        <nav className="flex-1 space-y-1 p-3">
          {navItems
            .filter((item) => item.visible)
            .map((item) => {
              const Icon = item.icon;
              return (
                <NavLink
                  key={item.to}
                  to={item.to}
                  end={item.to === '/'}
                  className={({ isActive }) =>
                    `flex items-center justify-between rounded-lg px-3 py-2 text-sm font-medium transition ${
                      isActive
                        ? 'bg-indigo-600/20 text-indigo-300 ring-1 ring-indigo-500/40'
                        : 'text-slate-300 hover:bg-slate-800 hover:text-white'
                    }`
                  }
                >
                  <span className="flex items-center gap-2.5">
                    <Icon className="h-4 w-4" />
                    {item.label}
                  </span>
                  {item.badge !== undefined && item.badge > 0 && (
                    <span className="rounded-full bg-indigo-600 px-2 py-0.5 text-xs font-semibold text-white">
                      {item.badge}
                    </span>
                  )}
                </NavLink>
              );
            })}
        </nav>

        <div className="border-t border-slate-800 p-4">
          <div className="mb-3">
            <p className="truncate text-sm font-medium text-white">{user?.fullName}</p>
            <p className="truncate text-xs text-slate-400">{user?.email}</p>
            <div className="mt-1.5 flex flex-wrap gap-1">
              {user?.roles.map((role) => (
                <span
                  key={role}
                  className="rounded bg-slate-800 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-indigo-300"
                >
                  {role}
                </span>
              ))}
            </div>
          </div>
          <button
            type="button"
            onClick={handleLogout}
            className="flex w-full items-center justify-center gap-2 rounded-lg border border-slate-700 bg-slate-800/70 px-3 py-2 text-xs font-medium text-slate-200 transition hover:bg-slate-800 hover:text-white"
          >
            <LogOut className="h-3.5 w-3.5" />
            Sign out
          </button>
        </div>
      </aside>

      <main className="flex-1 overflow-y-auto p-6 lg:p-8">
        <div className="mx-auto max-w-6xl">
          <Outlet />
        </div>
      </main>
    </div>
  );
};
