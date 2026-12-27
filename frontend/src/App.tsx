import React from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthProvider } from './auth/AuthContext';
import { Layout } from './components/Layout';
import { ProtectedRoute } from './components/ProtectedRoute';
import { AdminRbacPage } from './pages/AdminRbacPage';
import { AnalyticsPage } from './pages/AnalyticsPage';
import { DashboardPage } from './pages/DashboardPage';
import { DocumentsPage } from './pages/DocumentsPage';
import { LoginPage } from './pages/LoginPage';
import { NotificationsPage } from './pages/NotificationsPage';
import { PlatformTenantsPage } from './pages/PlatformTenantsPage';
import { RagChatPage } from './pages/RagChatPage';
import { TicketsPage } from './pages/TicketsPage';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      staleTime: 10_000,
    },
  },
});

export const AppRoutes: React.FC = () => (
  <Routes>
    <Route path="/login" element={<LoginPage />} />
    <Route
      path="/"
      element={
        <ProtectedRoute>
          <Layout />
        </ProtectedRoute>
      }
    >
      <Route index element={<DashboardPage />} />
      <Route
        path="chat"
        element={
          <ProtectedRoute anyPermissions={['RAG_CHAT']}>
            <RagChatPage />
          </ProtectedRoute>
        }
      />
      <Route
        path="documents"
        element={
          <ProtectedRoute anyPermissions={['DOCUMENT_READ', 'DOCUMENT_UPLOAD', 'RAG_SEARCH']}>
            <DocumentsPage />
          </ProtectedRoute>
        }
      />
      <Route
        path="tickets"
        element={
          <ProtectedRoute
            anyPermissions={['TICKET_CREATE', 'TICKET_READ_OWN', 'TICKET_READ_ASSIGNED', 'TICKET_READ_ALL']}
          >
            <TicketsPage />
          </ProtectedRoute>
        }
      />
      <Route
        path="notifications"
        element={
          <ProtectedRoute anyPermissions={['NOTIFICATION_READ']}>
            <NotificationsPage />
          </ProtectedRoute>
        }
      />
      <Route
        path="analytics"
        element={
          <ProtectedRoute anyPermissions={['ANALYTICS_READ']}>
            <AnalyticsPage />
          </ProtectedRoute>
        }
      />
      <Route
        path="admin/rbac"
        element={
          <ProtectedRoute anyPermissions={['ROLE_MANAGE', 'USER_MANAGE']}>
            <AdminRbacPage />
          </ProtectedRoute>
        }
      />
      <Route
        path="platform/tenants"
        element={
          <ProtectedRoute
            requiredRole="SUPER_ADMIN"
            anyPermissions={[
              'TENANT_MANAGE',
              'PLATFORM_ANALYTICS_READ',
              'PLATFORM_ADMIN_MANAGE',
              'PLATFORM_SETTINGS_MANAGE',
            ]}
          >
            <PlatformTenantsPage />
          </ProtectedRoute>
        }
      />
    </Route>
    <Route path="*" element={<Navigate to="/" replace />} />
  </Routes>
);

export const App: React.FC = () => (
  <QueryClientProvider client={queryClient}>
    <AuthProvider>
      <BrowserRouter>
        <AppRoutes />
      </BrowserRouter>
    </AuthProvider>
  </QueryClientProvider>
);

export default App;
