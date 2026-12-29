import { apiClient } from '../lib/apiClient';
import type {
  AnalyticsOverviewResponse,
  AuthTokenResponse,
  ChatAnswerResponse,
  ChatMessageResponse,
  ChatSessionDetailResponse,
  ChatSessionSummaryResponse,
  CreatePlatformAdminRequest,
  DocumentResponse,
  LoginRequest,
  NotificationResponse,
  PermissionResponse,
  PlatformAnalyticsResponse,
  PlatformSettingsResponse,
  RegisterEmployeeRequest,
  RoleResponse,
  SimilarChunkResponse,
  TenantRegisterRequest,
  TenantResponse,
  TenantStatus,
  TicketCommentResponse,
  TicketDetailResponse,
  TicketLinkResponse,
  TicketPriority,
  TicketRelationshipType,
  TicketResponse,
  TicketStatus,
  UserSummaryResponse,
} from '../types/api';

export const authApi = {
  login: (payload: LoginRequest) =>
    apiClient.post<AuthTokenResponse>('/api/auth/login', payload).then((r) => r.data),
  registerTenant: (payload: TenantRegisterRequest) =>
    apiClient.post<AuthTokenResponse>('/api/auth/tenants/register', payload).then((r) => r.data),
  registerEmployee: (payload: RegisterEmployeeRequest) =>
    apiClient.post<AuthTokenResponse>('/api/auth/register', payload).then((r) => r.data),
  logout: (refreshToken: string) =>
    apiClient.post('/api/auth/logout', { refreshToken }),
  logoutAll: () =>
    apiClient.post('/api/auth/logout-all'),
  me: () =>
    apiClient.get<UserSummaryResponse>('/api/auth/me').then((r) => r.data),
};

export const rbacApi = {
  listPermissions: () =>
    apiClient.get<PermissionResponse[]>('/api/auth/permissions').then((r) => r.data),
  listRoles: () =>
    apiClient.get<RoleResponse[]>('/api/auth/roles').then((r) => r.data),
  createRole: (payload: { name: string; description: string; permissionNames: string[] }) =>
    apiClient.post<RoleResponse>('/api/auth/roles', payload).then((r) => r.data),
  updateRole: (roleId: string, payload: { name: string; description: string; permissionNames: string[] }) =>
    apiClient.put<RoleResponse>(`/api/auth/roles/${roleId}`, payload).then((r) => r.data),
  deactivateRole: (roleId: string) =>
    apiClient.patch<RoleResponse>(`/api/auth/roles/${roleId}/deactivate`).then((r) => r.data),
  activateRole: (roleId: string) =>
    apiClient.patch<RoleResponse>(`/api/auth/roles/${roleId}/activate`).then((r) => r.data),
  deleteRole: (roleId: string) =>
    apiClient.delete(`/api/auth/roles/${roleId}`),
  listUsers: () =>
    apiClient.get<UserSummaryResponse[]>('/api/auth/users').then((r) => r.data),
  assignUserRoles: (userId: string, roleIds: string[]) =>
    apiClient.put<UserSummaryResponse>(`/api/auth/users/${userId}/roles`, { roleIds }).then((r) => r.data),
  updateUserStatus: (userId: string, enabled: boolean) =>
    apiClient.patch<UserSummaryResponse>(`/api/auth/users/${userId}/status`, { enabled }).then((r) => r.data),
};

export const platformApi = {
  listTenants: () =>
    apiClient.get<TenantResponse[]>('/api/platform/tenants').then((r) => r.data),
  createTenant: (payload: TenantRegisterRequest) =>
    apiClient.post<TenantResponse>('/api/platform/tenants', payload).then((r) => r.data),
  updateTenantStatus: (tenantId: string, status: TenantStatus) =>
    apiClient.patch<TenantResponse>(`/api/platform/tenants/${tenantId}/status`, { status }).then((r) => r.data),
  analytics: () =>
    apiClient.get<PlatformAnalyticsResponse>('/api/platform/analytics').then((r) => r.data),
  settings: () =>
    apiClient.get<PlatformSettingsResponse>('/api/platform/settings').then((r) => r.data),
  listAdmins: () =>
    apiClient.get<UserSummaryResponse[]>('/api/platform/admins').then((r) => r.data),
  createAdmin: (payload: CreatePlatformAdminRequest) =>
    apiClient.post<UserSummaryResponse>('/api/platform/admins', payload).then((r) => r.data),
  updateAdminStatus: (userId: string, enabled: boolean) =>
    apiClient.patch<UserSummaryResponse>(`/api/platform/admins/${userId}/status`, { enabled }).then((r) => r.data),
};

export const documentApi = {
  list: () =>
    apiClient.get<DocumentResponse[]>('/api/documents').then((r) => r.data),
  upload: (file: File, allowedRoles: string[]) => {
    const formData = new FormData();
    formData.append('file', file);
    const params = new URLSearchParams();
    allowedRoles.forEach((role) => params.append('allowedRoles', role));
    const query = params.toString();
    return apiClient
      .post<DocumentResponse>(`/api/documents/upload${query ? `?${query}` : ''}`, formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
      })
      .then((r) => r.data);
  },
  download: async (id: string, filename: string) => {
    const response = await apiClient.get<Blob>(`/api/documents/${id}/download`, {
      responseType: 'blob',
    });
    const url = window.URL.createObjectURL(response.data);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = filename;
    document.body.appendChild(anchor);
    anchor.click();
    anchor.remove();
    window.URL.revokeObjectURL(url);
  },
  delete: (id: string) =>
    apiClient.delete(`/api/documents/${id}`),
};

export const ragApi = {
  ask: (payload: { question: string; sessionId?: string | null; topK?: number; documentId?: string | null }) =>
    apiClient.post<ChatAnswerResponse>('/api/rag/chat', payload).then((r) => r.data),
  listSessions: () =>
    apiClient.get<ChatSessionSummaryResponse[]>('/api/rag/chat/sessions').then((r) => r.data),
  getSession: (sessionId: string) =>
    apiClient.get<ChatSessionDetailResponse>(`/api/rag/chat/sessions/${sessionId}`).then((r) => r.data),
  deleteSession: (sessionId: string) =>
    apiClient.delete(`/api/rag/chat/sessions/${sessionId}`),
  submitFeedback: (messageId: string, feedback: 1 | -1) =>
    apiClient.patch<ChatMessageResponse>(`/api/rag/chat/messages/${messageId}/feedback`, { feedback }).then((r) => r.data),
  searchVectors: (query: string, topK = 5, documentId?: string) =>
    apiClient
      .get<SimilarChunkResponse[]>('/api/rag/vectors/search', {
        params: { query, topK, ...(documentId ? { documentId } : {}) },
      })
      .then((r) => r.data),
};

export const ticketApi = {
  list: (status?: TicketStatus) =>
    apiClient
      .get<TicketResponse[]>('/api/tickets', { params: status ? { status } : {} })
      .then((r) => r.data),
  get: (id: string) =>
    apiClient.get<TicketDetailResponse>(`/api/tickets/${id}`).then((r) => r.data),
  create: (payload: {
    title: string;
    description: string;
    category?: string;
    priority: TicketPriority;
    relatedTicketId?: string;
    relationshipType?: TicketRelationshipType;
  }) => apiClient.post<TicketResponse>('/api/tickets', payload).then((r) => r.data),
  addLink: (id: string, targetTicketId: string, relationshipType: TicketRelationshipType) =>
    apiClient
      .post<TicketLinkResponse>(`/api/tickets/${id}/links`, { targetTicketId, relationshipType })
      .then((r) => r.data),
  assign: (id: string, assignedTo: string, assignedToName?: string) =>
    apiClient.patch<TicketResponse>(`/api/tickets/${id}/assign`, { assignedTo, assignedToName }).then((r) => r.data),
  updateStatus: (id: string, status: TicketStatus, resolutionNote?: string) =>
    apiClient.patch<TicketResponse>(`/api/tickets/${id}/status`, { status, resolutionNote }).then((r) => r.data),
  addComment: (id: string, body: string, internalNote = false) =>
    apiClient.post<TicketCommentResponse>(`/api/tickets/${id}/comments`, { body, internalNote }).then((r) => r.data),
};

export const notificationApi = {
  list: (unreadOnly = false) =>
    apiClient
      .get<NotificationResponse[]>('/api/notifications', { params: { unreadOnly } })
      .then((r) => r.data),
  unreadCount: () =>
    apiClient.get<{ unreadCount: number }>('/api/notifications/unread-count').then((r) => r.data),
  markRead: (id: string) =>
    apiClient.patch<NotificationResponse>(`/api/notifications/${id}/read`).then((r) => r.data),
  markAllRead: () =>
    apiClient.patch('/api/notifications/read-all'),
};

export const analyticsApi = {
  overview: () =>
    apiClient.get<AnalyticsOverviewResponse>('/api/analytics/overview').then((r) => r.data),
};
