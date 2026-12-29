export type RoleScope = 'PLATFORM' | 'TENANT';
export type TenantStatus = 'ACTIVE' | 'SUSPENDED';
export type TicketPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';
export type TicketStatus = 'OPEN' | 'IN_PROGRESS' | 'WAITING_FOR_CUSTOMER' | 'RESOLVED' | 'CLOSED';
export type TicketRelationshipType =
  | 'RELATES_TO'
  | 'DUPLICATES'
  | 'CAUSED_BY'
  | 'BLOCKS'
  | 'DEPENDS_ON'
  | 'FOLLOW_UP';
export type ChatRole = 'USER' | 'ASSISTANT';

export interface ErrorResponse {
  timestamp: string;
  status: number;
  error: string;
  errorCode?: string;
  message: string;
  path: string;
}

export interface UserSummaryResponse {
  id: string;
  tenantId: string;
  tenantSlug: string;
  fullName: string;
  email: string;
  enabled: boolean;
  tokenVersion: number;
  roles: string[];
  permissions: string[];
  createdAt: string;
}

export interface AuthTokenResponse {
  tokenType: string;
  accessToken: string;
  expiresInSeconds: number;
  refreshToken: string;
  user: UserSummaryResponse;
}

export interface TenantRegisterRequest {
  companyName: string;
  companySlug: string;
  adminFullName: string;
  adminEmail: string;
  adminPassword: string;
}

export interface RegisterEmployeeRequest {
  tenantSlug: string;
  fullName: string;
  email: string;
  password: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface PermissionResponse {
  id: string;
  name: string;
  scope: RoleScope;
  description: string;
}

export interface RoleResponse {
  id: string;
  tenantId: string | null;
  name: string;
  scope: RoleScope;
  description: string;
  active: boolean;
  systemProtected: boolean;
  permissions: string[];
  createdAt: string;
  updatedAt: string;
}

export interface TenantResponse {
  id: string;
  name: string;
  slug: string;
  status: TenantStatus;
  systemPlatform: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface PlatformAnalyticsResponse {
  totalCompanyTenants: number;
  activeCompanyTenants: number;
  suspendedCompanyTenants: number;
  totalCompanyUsersCount: number;
  totalPlatformOperators: number;
  generatedAt: string;
}

export interface PlatformSettingsResponse {
  platformTenantSlug: string;
  jwtIssuer: string;
  jwtSigningAlgorithm: string;
  accessTokenTtlSeconds: number;
  refreshTokenTtlSeconds: number;
  dynamicRbacEnabled: boolean;
  tenantIsolationModel: string;
  platformPermissions: PermissionResponse[];
}

export interface CreatePlatformAdminRequest {
  fullName: string;
  email: string;
  password: string;
}

export interface DocumentResponse {
  id: string;
  tenantId: string;
  uploadedBy: string;
  allowedRoles: string[];
  originalFileName: string;
  storedFileName: string;
  contentType: string;
  fileSize: number;
  storageKey: string;
  uploadedAt: string;
}

export interface SimilarChunkResponse {
  id: string;
  documentId: string;
  originalFileName: string;
  pageNumber: number | null;
  chunkIndex: number | null;
  content: string;
  score: number | null;
  metadata: Record<string, unknown>;
}

export interface CitationResponse {
  documentId: string;
  originalFileName: string;
  pageNumber: number | null;
  chunkIndex: number | null;
  score: number | null;
  excerpt: string;
}

export interface ChatAnswerResponse {
  sessionId: string;
  messageId: string;
  question: string;
  answer: string;
  model: string | null;
  grounded: boolean;
  citations: CitationResponse[];
  createdAt: string;
}

export interface ChatSessionSummaryResponse {
  id: string;
  title: string;
  createdAt: string;
  updatedAt: string;
}

export interface ChatMessageResponse {
  id: string;
  role: ChatRole;
  content: string;
  model: string | null;
  feedback: number | null;
  citations: CitationResponse[];
  createdAt: string;
}

export interface ChatSessionDetailResponse {
  id: string;
  title: string;
  messages: ChatMessageResponse[];
  createdAt: string;
  updatedAt: string;
}

export interface TicketResponse {
  id: string;
  tenantId: string;
  ticketNumber: string;
  title: string;
  description: string;
  category: string;
  priority: TicketPriority;
  status: TicketStatus;
  createdBy: string;
  assignedTo: string | null;
  assignedToName?: string | null;
  resolutionNote: string | null;
  resolvedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface TicketCommentResponse {
  id: string;
  ticketId: string;
  tenantId: string;
  authorId: string;
  authorEmail: string | null;
  body: string;
  internalNote: boolean;
  createdAt: string;
}

export interface TicketLinkResponse {
  id: string;
  relationshipType: TicketRelationshipType;
  direction: 'OUTGOING' | 'INCOMING';
  linkedTicketId: string;
  linkedTicketNumber: string;
  linkedTicketTitle: string;
  linkedTicketStatus: TicketStatus;
  createdBy: string;
  createdAt: string;
}

export interface TicketAuditLogResponse {
  id: string;
  action: string;
  actorId: string;
  actorEmail: string | null;
  details: string;
  createdAt: string;
}

export interface TicketDetailResponse {
  ticket: TicketResponse;
  comments: TicketCommentResponse[];
  links?: TicketLinkResponse[];
  auditLogs?: TicketAuditLogResponse[];
}

export interface NotificationResponse {
  id: string;
  tenantId: string;
  recipientUserId: string;
  type: 'TICKET_CREATED' | 'TICKET_ASSIGNED' | 'TICKET_STATUS_CHANGED' | 'TICKET_COMMENTED' | 'ROLE_UPDATED';
  title: string;
  message: string;
  referenceId: string | null;
  referenceType: string | null;
  read: boolean;
  readAt: string | null;
  createdAt: string;
}

export interface AnalyticsOverviewResponse {
  tenantId: string;
  totalTickets: number;
  openTickets: number;
  inProgressTickets: number;
  resolvedTickets: number;
  closedTickets: number;
  unassignedTickets: number;
  averageResolutionHours: number;
  ticketsByStatus: Record<string, number>;
  ticketsByPriority: Record<string, number>;
  ticketsByCategory: Record<string, number>;
  activeDocuments: number;
  totalDocumentStorageBytes: number;
  generatedAt: string;
}
