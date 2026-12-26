import React from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

interface ProtectedRouteProps {
  children: React.ReactNode;
  anyPermissions?: string[];
  requiredRole?: string;
}

export const ProtectedRoute: React.FC<ProtectedRouteProps> = ({
  children,
  anyPermissions,
  requiredRole,
}) => {
  const { isAuthenticated, isLoading, hasAnyPermission, hasRole } = useAuth();
  const location = useLocation();

  if (isLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-950 text-slate-300">
        Loading DevDesk AI workspace...
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (requiredRole && !hasRole(requiredRole)) {
    return (
      <div className="rounded-xl border border-rose-500/30 bg-rose-950/30 p-6 text-rose-200">
        Access denied: requires role <span className="font-mono font-semibold">{requiredRole}</span>.
      </div>
    );
  }

  if (anyPermissions && anyPermissions.length > 0 && !hasAnyPermission(anyPermissions)) {
    return (
      <div className="rounded-xl border border-rose-500/30 bg-rose-950/30 p-6 text-rose-200">
        Access denied: missing required permission ({anyPermissions.join(' or ')}).
      </div>
    );
  }

  return <>{children}</>;
};
