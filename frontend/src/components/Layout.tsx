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
    <div className="flex min-h-screen flex-col bg-white text-[#172B4D] md:flex-row">
      <aside className="flex w-full shrink-0 flex-col border-b border-[#DFE1E6] bg-[#F4F5F7] md:w-64 md:border-b-0 md:border-r">
        <div className="border-b border-[#DFE1E6] px-5 py-4">
          <div className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-md bg-[#0052CC] text-sm font-bold text-white shadow-xs">
              D
            </div>
            <div>
              <h1 className="text-sm font-bold tracking-tight text-[#172B4D]">DevDesk AI</h1>
              <p className="text-xs text-[#626F86]">Tenant: {user?.tenantSlug ?? '—'}</p>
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
                    `group flex items-center justify-between rounded-md px-3 py-2 text-sm font-medium transition-all duration-200 ${
                      isActive
                        ? 'bg-[#E9F2FF] font-semibold text-[#0052CC] ring-1 ring-[#B3D4FF] shadow-2xs'
                        : 'text-[#172B4D] hover:bg-[#E9F2FF]/70 hover:text-[#0052CC] active:bg-[#CCE0FF]'
                    }`
                  }
                >
                  <span className="flex items-center gap-2.5">
                    <Icon className="h-4 w-4 shrink-0" />
                    {item.label}
                  </span>
                  {item.badge !== undefined && item.badge > 0 && (
                    <span className="rounded-full bg-[#0052CC] px-2 py-0.5 text-[11px] font-semibold text-white">
                      {item.badge}
                    </span>
                  )}
                </NavLink>
              );
            })}
        </nav>

        <div className="border-t border-[#DFE1E6] bg-[#F4F5F7] p-4">
          <div className="mb-3 rounded-md border border-[#DFE1E6] bg-white p-3">
            <p className="truncate text-sm font-semibold text-[#172B4D]">{user?.fullName}</p>
            <p className="truncate text-xs text-[#626F86]">{user?.email}</p>
            <div className="mt-2 flex flex-wrap gap-1">
              {user?.roles.map((role) => (
                <span
                  key={role}
                  className="rounded bg-[#E9F2FF] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-[#0052CC]"
                >
                  {role}
                </span>
              ))}
            </div>
          </div>
          <button
            type="button"
            onClick={handleLogout}
            className="jira-btn-secondary flex w-full items-center justify-center gap-2 rounded-md px-3 py-2 text-xs font-semibold"
          >
            <LogOut className="h-3.5 w-3.5" />
            Sign out
          </button>
        </div>
      </aside>

      <main className="min-w-0 flex-1 overflow-y-auto bg-white p-5 sm:p-6 lg:p-8">
        <Outlet />
      </main>
    </div>
  );
};
