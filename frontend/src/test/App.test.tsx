import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AppRoutes } from '../App';
import { authApi, notificationApi, rbacApi, ticketApi } from '../api/devdeskApi';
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

  it('disables assignment, status updates, and comments when viewing a permanently CLOSED ticket', async () => {
    const adminUser = {
      id: '11111111-1111-1111-1111-111111111111',
      tenantId: '22222222-2222-2222-2222-222222222222',
      tenantSlug: 'acme-corp',
      fullName: 'Admin User',
      email: 'admin@acme.com',
      enabled: true,
      tokenVersion: 1,
      roles: ['ADMIN'],
      permissions: [
        'TICKET_CREATE',
        'TICKET_READ_ALL',
        'TICKET_ASSIGN',
        'TICKET_UPDATE_STATUS',
        'USER_MANAGE',
        'NOTIFICATION_READ',
      ],
      createdAt: '2026-12-26T00:00:00Z',
    };
    const closedTicket = {
      id: '33333333-3333-3333-3333-333333333333',
      tenantId: adminUser.tenantId,
      ticketNumber: 'TKT-9001',
      title: 'Locked Ticket',
      description: 'Already finished',
      category: 'GENERAL',
      priority: 'MEDIUM' as const,
      status: 'CLOSED' as const,
      createdBy: adminUser.id,
      assignedTo: adminUser.id,
      assignedToName: 'Admin User',
      resolutionNote: 'Resolved',
      resolvedAt: '2026-12-26T01:00:00Z',
      createdAt: '2026-12-26T00:00:00Z',
      updatedAt: '2026-12-26T01:00:00Z',
    };

    vi.spyOn(authApi, 'me').mockResolvedValue(adminUser);
    vi.spyOn(notificationApi, 'unreadCount').mockResolvedValue({ unreadCount: 0 });
    vi.spyOn(rbacApi, 'listUsers').mockResolvedValue([adminUser]);
    vi.spyOn(ticketApi, 'list').mockResolvedValue([closedTicket]);
    vi.spyOn(ticketApi, 'get').mockResolvedValue({ ticket: closedTicket, comments: [], links: [], auditLogs: [] });
    const createSpy = vi.spyOn(ticketApi, 'create').mockResolvedValue({
      ...closedTicket,
      id: '44444444-4444-4444-4444-444444444444',
      ticketNumber: 'TKT-9002',
      title: 'Issue occurring again',
      status: 'OPEN',
    });

    localStorage.setItem(
      SESSION_STORAGE_KEY,
      JSON.stringify({
        accessToken: 'fake-jwt',
        refreshToken: 'fake-refresh',
        user: adminUser,
      }),
    );

    const queryClient = new QueryClient();
    render(
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <MemoryRouter initialEntries={['/tickets']}>
            <AppRoutes />
          </MemoryRouter>
        </AuthProvider>
      </QueryClientProvider>,
    );

    fireEvent.click(await screen.findByText('Locked Ticket'));

    expect(
      await screen.findByText('This ticket is permanently closed and cannot be modified or reopened.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Assign Ticket' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Save Status' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Reply' })).toBeDisabled();
    expect(
      screen.getByPlaceholderText('This ticket is permanently closed. Comments are disabled.'),
    ).toBeDisabled();

    fireEvent.click(screen.getByRole('button', { name: /Report Related Issue/i }));
    expect(await screen.findByText(/Reporting related ticket linked to/i)).toBeInTheDocument();
    fireEvent.change(screen.getByPlaceholderText('Ticket title'), {
      target: { value: 'Issue occurring again' },
    });
    fireEvent.change(screen.getByPlaceholderText('Describe the issue...'), {
      target: { value: 'Happening after fix' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Submit Ticket' }));

    await vi.waitFor(() => {
      expect(createSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          title: 'Issue occurring again',
          relatedTicketId: closedTicket.id,
          relationshipType: 'FOLLOW_UP',
        }),
      );
    });
  });
});
