import axios, { AxiosError, InternalAxiosRequestConfig } from 'axios';
import type { AuthTokenResponse, ErrorResponse } from '../types/api';

export const SESSION_STORAGE_KEY = 'devdesk.auth.session';
export const AUTH_EXPIRED_NOTICE_KEY = 'devdesk.auth.expiredNotice';
export const SESSION_EXPIRED_MESSAGE =
  'Your session expired or your permissions were updated by an administrator. Please sign in again.';

export function setAuthExpiredNotice(message = SESSION_EXPIRED_MESSAGE): void {
  sessionStorage.setItem(AUTH_EXPIRED_NOTICE_KEY, message);
}

export function consumeAuthExpiredNotice(): string | null {
  const msg = sessionStorage.getItem(AUTH_EXPIRED_NOTICE_KEY);
  if (msg) {
    sessionStorage.removeItem(AUTH_EXPIRED_NOTICE_KEY);
  }
  return msg;
}

export interface StoredSession {
  accessToken: string;
  refreshToken: string;
  user: AuthTokenResponse['user'];
}

export function getStoredSession(): StoredSession | null {
  try {
    const raw = localStorage.getItem(SESSION_STORAGE_KEY);
    return raw ? (JSON.parse(raw) as StoredSession) : null;
  } catch {
    return null;
  }
}

export function setStoredSession(session: StoredSession | null): void {
  if (!session) {
    localStorage.removeItem(SESSION_STORAGE_KEY);
    return;
  }
  localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
}

const baseURL = import.meta.env.VITE_API_BASE_URL ?? '';

export const apiClient = axios.create({
  baseURL,
  headers: {
    'Content-Type': 'application/json',
  },
});

let refreshInFlight: Promise<StoredSession | null> | null = null;
let onSessionExpiredCallback: (() => void) | null = null;

export function registerSessionExpiredHandler(handler: () => void): void {
  onSessionExpiredCallback = handler;
}

apiClient.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const session = getStoredSession();
  if (session?.accessToken && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${session.accessToken}`;
  }
  return config;
});

interface RetryableConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as RetryableConfig | undefined;
    const isAuthPublicCall = originalRequest?.url?.includes('/api/auth/login')
      || originalRequest?.url?.includes('/api/auth/refresh')
      || originalRequest?.url?.includes('/api/auth/register')
      || originalRequest?.url?.includes('/api/auth/tenants/register');

    if (error.response?.status === 401 && originalRequest && !originalRequest._retry && !isAuthPublicCall) {
      originalRequest._retry = true;
      const current = getStoredSession();
      if (!current?.refreshToken) {
        setAuthExpiredNotice();
        setStoredSession(null);
        onSessionExpiredCallback?.();
        return Promise.reject(error);
      }

      if (!refreshInFlight) {
        refreshInFlight = axios
          .post<AuthTokenResponse>(`${baseURL}/api/auth/refresh`, {
            refreshToken: current.refreshToken,
          })
          .then((res) => {
            const nextSession: StoredSession = {
              accessToken: res.data.accessToken,
              refreshToken: res.data.refreshToken,
              user: res.data.user,
            };
            setStoredSession(nextSession);
            return nextSession;
          })
          .catch(() => {
            setAuthExpiredNotice();
            setStoredSession(null);
            onSessionExpiredCallback?.();
            return null;
          })
          .finally(() => {
            refreshInFlight = null;
          });
      }

      const refreshed = await refreshInFlight;
      if (refreshed) {
        originalRequest.headers.Authorization = `Bearer ${refreshed.accessToken}`;
        return apiClient(originalRequest).catch((retryError) => {
          if (axios.isAxiosError(retryError) && retryError.response?.status === 401) {
            setAuthExpiredNotice();
            setStoredSession(null);
            onSessionExpiredCallback?.();
          }
          return Promise.reject(retryError);
        });
      }
    }

    return Promise.reject(error);
  },
);

export function extractApiError(error: unknown, fallback = 'Request failed'): string {
  if (axios.isAxiosError(error)) {
    const data = error.response?.data as Partial<ErrorResponse> | undefined;
    if (data?.message) {
      return data.message;
    }
    if (error.message) {
      return error.message;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return fallback;
}
