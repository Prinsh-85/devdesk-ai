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
      <div className="flex min-h-screen items-center justify-center bg-white text-sm font-medium text-[#626F86]">
        Loading DevDesk AI workspace...
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (requiredRole && !hasRole(requiredRole)) {
    return (
      <div className="rounded-lg border border-[#FFBDAD] bg-[#FFEBE6] p-6 text-sm text-[#DE350B]">
        Access denied: requires role <span className="font-mono font-semibold">{requiredRole}</span>.
      </div>
    );
  }

  if (anyPermissions && anyPermissions.length > 0 && !hasAnyPermission(anyPermissions)) {
    return (
      <div className="rounded-lg border border-[#FFBDAD] bg-[#FFEBE6] p-6 text-sm text-[#DE350B]">
        Access denied: missing required permission ({anyPermissions.join(' or ')}).
      </div>
    );
  }

  return <>{children}</>;
};
