import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AppRoutes } from '../App';
import { authApi, notificationApi } from '../api/devdeskApi';
import { AuthProvider } from '../auth/AuthContext';
import { AUTH_EXPIRED_NOTICE_KEY, SESSION_EXPIRED_MESSAGE, SESSION_STORAGE_KEY } from '../lib/apiClient';

describe('DevDesk AI Frontend Auth & RBAC Navigation', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it('redirects unauthenticated users to login portal, shows session notice when present, and switches auth tabs', async () => {
    sessionStorage.setItem(AUTH_EXPIRED_NOTICE_KEY, SESSION_EXPIRED_MESSAGE);
    const queryClient = new QueryClient();
    render(
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <MemoryRouter initialEntries={['/documents']}>
            <AppRoutes />
          </MemoryRouter>
        </AuthProvider>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('DevDesk AI')).toBeInTheDocument();
    expect(screen.getByText(SESSION_EXPIRED_MESSAGE)).toBeInTheDocument();
    expect(screen.getByPlaceholderText('you@company.com')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /New Company/i }));
    expect(screen.getByPlaceholderText('Acme Corporation')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Join Team/i }));
    expect(screen.getByPlaceholderText('John Smith')).toBeInTheDocument();
  });

  it('shows permission-scoped navigation and hides admin/analytics routes for EMPLOYEE', async () => {
    const employeeUser = {
      id: '11111111-1111-1111-1111-111111111111',
      tenantId: '22222222-2222-2222-2222-222222222222',
      tenantSlug: 'acme-corp',
      fullName: 'Alice Employee',
      email: 'alice@acme.com',
      enabled: true,
      tokenVersion: 1,
      roles: ['EMPLOYEE'],
      permissions: ['DOCUMENT_READ', 'RAG_CHAT', 'TICKET_CREATE', 'TICKET_READ_OWN', 'NOTIFICATION_READ'],
      createdAt: '2026-12-26T00:00:00Z',
    };
    vi.spyOn(authApi, 'me').mockResolvedValue(employeeUser);
    vi.spyOn(notificationApi, 'unreadCount').mockResolvedValue({ unreadCount: 2 });

    localStorage.setItem(
      SESSION_STORAGE_KEY,
      JSON.stringify({
        accessToken: 'fake-jwt',
        refreshToken: 'fake-refresh',
        user: employeeUser,
      }),
    );

    const queryClient = new QueryClient();
    render(
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <MemoryRouter initialEntries={['/analytics']}>
            <AppRoutes />
          </MemoryRouter>
        </AuthProvider>
      </QueryClientProvider>,
    );

    expect(await screen.findByText(/Tenant: acme-corp/i)).toBeInTheDocument();
    expect(screen.getByText(/Access denied: missing required permission/i)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /AI Assistant/i })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Support Tickets/i })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Users & RBAC/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /SaaS Tenants/i })).not.toBeInTheDocument();
  });
});
