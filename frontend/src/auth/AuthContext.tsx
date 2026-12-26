import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { authApi } from '../api/devdeskApi';
import {
  getStoredSession,
  registerSessionExpiredHandler,
  setStoredSession,
  type StoredSession,
} from '../lib/apiClient';
import type {
  AuthTokenResponse,
  LoginRequest,
  RegisterEmployeeRequest,
  TenantRegisterRequest,
  UserSummaryResponse,
} from '../types/api';

interface AuthContextValue {
  session: StoredSession | null;
  user: UserSummaryResponse | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  hasPermission: (permission: string) => boolean;
  hasAnyPermission: (permissions: string[]) => boolean;
  hasRole: (role: string) => boolean;
  login: (payload: LoginRequest) => Promise<void>;
  registerTenant: (payload: TenantRegisterRequest) => Promise<void>;
  registerEmployee: (payload: RegisterEmployeeRequest) => Promise<void>;
  logout: () => Promise<void>;
  refreshUser: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [session, setSession] = useState<StoredSession | null>(() => getStoredSession());
  const [isLoading, setIsLoading] = useState<boolean>(() => Boolean(getStoredSession()?.accessToken));

  const applyAuthResponse = useCallback((res: AuthTokenResponse) => {
    const next: StoredSession = {
      accessToken: res.accessToken,
      refreshToken: res.refreshToken,
      user: res.user,
    };
    setStoredSession(next);
    setSession(next);
  }, []);

  const clearSession = useCallback(() => {
    setStoredSession(null);
    setSession(null);
  }, []);

  useEffect(() => {
    registerSessionExpiredHandler(clearSession);
  }, [clearSession]);

  useEffect(() => {
    let active = true;
    const initial = getStoredSession();
    if (!initial?.accessToken) {
      setIsLoading(false);
      return;
    }

    authApi
      .me()
      .then((user) => {
        if (!active) return;
        const updated: StoredSession = { ...initial, user };
        setStoredSession(updated);
        setSession(updated);
      })
      .catch(() => {
        if (!active) return;
        clearSession();
      })
      .finally(() => {
        if (active) setIsLoading(false);
      });

    return () => {
      active = false;
    };
  }, [clearSession]);

  const login = useCallback(async (payload: LoginRequest) => {
    const res = await authApi.login(payload);
    applyAuthResponse(res);
  }, [applyAuthResponse]);

  const registerTenant = useCallback(async (payload: TenantRegisterRequest) => {
    const res = await authApi.registerTenant(payload);
    applyAuthResponse(res);
  }, [applyAuthResponse]);

  const registerEmployee = useCallback(async (payload: RegisterEmployeeRequest) => {
    const res = await authApi.registerEmployee(payload);
    applyAuthResponse(res);
  }, [applyAuthResponse]);

  const logout = useCallback(async () => {
    const refreshToken = session?.refreshToken;
    clearSession();
    if (refreshToken) {
      try {
        await authApi.logout(refreshToken);
      } catch {
        // Ignore network errors during client sign-out.
      }
    }
  }, [clearSession, session?.refreshToken]);

  const refreshUser = useCallback(async () => {
    const current = getStoredSession();
    if (!current) return;
    const user = await authApi.me();
    const updated: StoredSession = { ...current, user };
    setStoredSession(updated);
    setSession(updated);
  }, []);

  const hasPermission = useCallback(
    (permission: string) => Boolean(session?.user?.permissions?.includes(permission)),
    [session?.user?.permissions],
  );

  const hasAnyPermission = useCallback(
    (permissions: string[]) => permissions.some((p) => session?.user?.permissions?.includes(p)),
    [session?.user?.permissions],
  );

  const hasRole = useCallback(
    (role: string) => Boolean(session?.user?.roles?.includes(role)),
    [session?.user?.roles],
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      session,
      user: session?.user ?? null,
      isAuthenticated: Boolean(session?.accessToken && session?.user),
      isLoading,
      hasPermission,
      hasAnyPermission,
      hasRole,
      login,
      registerTenant,
      registerEmployee,
      logout,
      refreshUser,
    }),
    [session, isLoading, hasPermission, hasAnyPermission, hasRole, login, registerTenant, registerEmployee, logout, refreshUser],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return ctx;
}
