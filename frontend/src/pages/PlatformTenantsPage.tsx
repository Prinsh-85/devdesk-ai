import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { platformApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';
import { extractApiError } from '../lib/apiClient';
import type { TenantStatus } from '../types/api';

export const PlatformTenantsPage: React.FC = () => {
  const queryClient = useQueryClient();
  const { user, hasPermission } = useAuth();

  const canManageTenants = hasPermission('TENANT_MANAGE');
  const canReadAnalytics = hasPermission('PLATFORM_ANALYTICS_READ');
  const canManageAdmins = hasPermission('PLATFORM_ADMIN_MANAGE');
  const canViewSettings = hasPermission('PLATFORM_SETTINGS_MANAGE');

  const [companyName, setCompanyName] = useState('');
  const [companySlug, setCompanySlug] = useState('');
  const [adminFullName, setAdminFullName] = useState('');
  const [adminEmail, setAdminEmail] = useState('');
  const [adminPassword, setAdminPassword] = useState('');
  const [tenantFeedback, setTenantFeedback] = useState<string | null>(null);
  const [tenantError, setTenantError] = useState<string | null>(null);

  const [opName, setOpName] = useState('');
  const [opEmail, setOpEmail] = useState('');
  const [opPassword, setOpPassword] = useState('');
  const [opError, setOpError] = useState<string | null>(null);
  const [opFeedback, setOpFeedback] = useState<string | null>(null);

  const { data: tenants = [], isLoading: loadingTenants } = useQuery({
    queryKey: ['platform', 'tenants'],
    queryFn: platformApi.listTenants,
    enabled: canManageTenants,
  });

  const { data: analytics } = useQuery({
    queryKey: ['platform', 'analytics'],
    queryFn: platformApi.analytics,
    enabled: canReadAnalytics,
  });

  const { data: admins = [], isLoading: loadingAdmins } = useQuery({
    queryKey: ['platform', 'admins'],
    queryFn: platformApi.listAdmins,
    enabled: canManageAdmins,
  });

  const { data: settings } = useQuery({
    queryKey: ['platform', 'settings'],
    queryFn: platformApi.settings,
    enabled: canViewSettings,
  });

  const statusMutation = useMutation({
    mutationFn: ({ tenantId, status }: { tenantId: string; status: TenantStatus }) =>
      platformApi.updateTenantStatus(tenantId, status),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['platform', 'tenants'] });
      queryClient.invalidateQueries({ queryKey: ['platform', 'analytics'] });
    },
  });

  const createTenantMutation = useMutation({
    mutationFn: () =>
      platformApi.createTenant({
        companyName: companyName.trim(),
        companySlug: companySlug.trim(),
        adminFullName: adminFullName.trim(),
        adminEmail: adminEmail.trim(),
        adminPassword,
      }),
    onSuccess: (created) => {
      setTenantError(null);
      setTenantFeedback(`Onboarded company '${created.name}' (${created.slug}).`);
      setCompanyName('');
      setCompanySlug('');
      setAdminFullName('');
      setAdminEmail('');
      setAdminPassword('');
      queryClient.invalidateQueries({ queryKey: ['platform', 'tenants'] });
      queryClient.invalidateQueries({ queryKey: ['platform', 'analytics'] });
    },
    onError: (err) => {
      setTenantFeedback(null);
      setTenantError(extractApiError(err));
    },
  });

  const createAdminMutation = useMutation({
    mutationFn: () =>
      platformApi.createAdmin({
        fullName: opName.trim(),
        email: opEmail.trim(),
        password: opPassword,
      }),
    onSuccess: (created) => {
      setOpError(null);
      setOpFeedback(`Created platform SUPER_ADMIN '${created.email}'.`);
      setOpName('');
      setOpEmail('');
      setOpPassword('');
      queryClient.invalidateQueries({ queryKey: ['platform', 'admins'] });
      queryClient.invalidateQueries({ queryKey: ['platform', 'analytics'] });
    },
    onError: (err) => {
      setOpFeedback(null);
      setOpError(extractApiError(err));
    },
  });

  const adminStatusMutation = useMutation({
    mutationFn: ({ userId, enabled }: { userId: string; enabled: boolean }) =>
      platformApi.updateAdminStatus(userId, enabled),
    onSuccess: () => {
      setOpError(null);
      queryClient.invalidateQueries({ queryKey: ['platform', 'admins'] });
      queryClient.invalidateQueries({ queryKey: ['platform', 'analytics'] });
    },
    onError: (err) => setOpError(extractApiError(err)),
  });

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-white">Platform Governance</h2>
        <p className="text-sm text-slate-400">
          Privacy-isolated SUPER_ADMIN console. Customer employee details, documents, chats, and tickets remain strictly inaccessible.
        </p>
      </div>

      {canReadAnalytics && analytics && (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
            <p className="text-xs text-slate-400">Company Tenants</p>
            <p className="mt-1 text-2xl font-bold text-white">{analytics.totalCompanyTenants}</p>
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
            <p className="text-xs text-slate-400">Active Companies</p>
            <p className="mt-1 text-2xl font-bold text-emerald-400">{analytics.activeCompanyTenants}</p>
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
            <p className="text-xs text-slate-400">Suspended Companies</p>
            <p className="mt-1 text-2xl font-bold text-rose-400">{analytics.suspendedCompanyTenants}</p>
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
            <p className="text-xs text-slate-400">Total Users (Count Only)</p>
            <p className="mt-1 text-2xl font-bold text-indigo-400">{analytics.totalCompanyUsersCount}</p>
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
            <p className="text-xs text-slate-400">Platform Operators</p>
            <p className="mt-1 text-2xl font-bold text-slate-100">{analytics.totalPlatformOperators}</p>
          </div>
        </div>
      )}

      {canManageTenants && (
        <div className="grid gap-6 lg:grid-cols-3">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              createTenantMutation.mutate();
            }}
            className="space-y-3 rounded-xl border border-slate-800 bg-slate-900/70 p-5"
          >
            <h3 className="text-sm font-semibold text-white">Onboard Company Tenant</h3>
            <p className="text-xs text-slate-400">Creates a new isolated company workspace and initial company admin.</p>

            {tenantError && <p className="rounded bg-rose-950/60 p-2 text-xs text-rose-300">{tenantError}</p>}
            {tenantFeedback && <p className="rounded bg-emerald-950/60 p-2 text-xs text-emerald-300">{tenantFeedback}</p>}

            <input
              type="text"
              placeholder="Company Name (e.g. Acme Corp)"
              value={companyName}
              onChange={(e) => setCompanyName(e.target.value)}
              required
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <input
              type="text"
              placeholder="Company Slug (e.g. acme-corp)"
              value={companySlug}
              onChange={(e) => setCompanySlug(e.target.value)}
              required
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <input
              type="text"
              placeholder="Initial Admin Name"
              value={adminFullName}
              onChange={(e) => setAdminFullName(e.target.value)}
              required
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <input
              type="email"
              placeholder="Initial Admin Email"
              value={adminEmail}
              onChange={(e) => setAdminEmail(e.target.value)}
              required
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <input
              type="password"
              placeholder="Initial Admin Password (min 8 chars)"
              value={adminPassword}
              onChange={(e) => setAdminPassword(e.target.value)}
              required
              minLength={8}
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <button
              type="submit"
              disabled={createTenantMutation.isPending}
              className="w-full rounded-lg bg-indigo-600 px-3 py-2 text-xs font-semibold text-white hover:bg-indigo-500 disabled:opacity-50"
            >
              {createTenantMutation.isPending ? 'Creating...' : 'Create Company Tenant'}
            </button>
          </form>

          <div className="overflow-hidden rounded-xl border border-slate-800 bg-slate-900/70 lg:col-span-2">
            {loadingTenants ? (
              <p className="p-5 text-xs text-slate-400">Loading tenants...</p>
            ) : (
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-800 bg-slate-950/60 text-slate-400">
                  <tr>
                    <th className="px-4 py-3 font-medium">Company</th>
                    <th className="px-4 py-3 font-medium">Slug</th>
                    <th className="px-4 py-3 font-medium">Status</th>
                    <th className="px-4 py-3 text-right font-medium">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800">
                  {tenants.map((t) => (
                    <tr key={t.id}>
                      <td className="px-4 py-3 font-medium text-white">{t.name}</td>
                      <td className="px-4 py-3 font-mono text-slate-300">{t.slug}</td>
                      <td className="px-4 py-3">
                        <span
                          className={`rounded px-2 py-0.5 text-[11px] font-semibold ${
                            t.status === 'ACTIVE'
                              ? 'bg-emerald-950/60 text-emerald-300'
                              : 'bg-rose-950/60 text-rose-300'
                          }`}
                        >
                          {t.status}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right">
                        {!t.systemPlatform && (
                          <button
                            type="button"
                            onClick={() =>
                              statusMutation.mutate({
                                tenantId: t.id,
                                status: t.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE',
                              })
                            }
                            className="rounded border border-slate-700 px-2.5 py-1 text-slate-200 hover:bg-slate-800"
                          >
                            {t.status === 'ACTIVE' ? 'Suspend' : 'Activate'}
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        </div>
      )}

      {canManageAdmins && (
        <div className="grid gap-6 lg:grid-cols-3">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              createAdminMutation.mutate();
            }}
            className="space-y-3 rounded-xl border border-slate-800 bg-slate-900/70 p-5"
          >
            <h3 className="text-sm font-semibold text-white">Add Platform SUPER_ADMIN</h3>
            <p className="text-xs text-slate-400">
              Scoped strictly to the internal platform tenant. Does not grant access to company employee records.
            </p>

            {opError && <p className="rounded bg-rose-950/60 p-2 text-xs text-rose-300">{opError}</p>}
            {opFeedback && <p className="rounded bg-emerald-950/60 p-2 text-xs text-emerald-300">{opFeedback}</p>}

            <input
              type="text"
              placeholder="Operator Full Name"
              value={opName}
              onChange={(e) => setOpName(e.target.value)}
              required
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <input
              type="email"
              placeholder="Operator Email"
              value={opEmail}
              onChange={(e) => setOpEmail(e.target.value)}
              required
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <input
              type="password"
              placeholder="Password (min 8 chars)"
              value={opPassword}
              onChange={(e) => setOpPassword(e.target.value)}
              required
              minLength={8}
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <button
              type="submit"
              disabled={createAdminMutation.isPending}
              className="w-full rounded-lg bg-indigo-600 px-3 py-2 text-xs font-semibold text-white hover:bg-indigo-500 disabled:opacity-50"
            >
              {createAdminMutation.isPending ? 'Adding...' : 'Create SUPER_ADMIN'}
            </button>
          </form>

          <div className="overflow-hidden rounded-xl border border-slate-800 bg-slate-900/70 lg:col-span-2">
            <div className="border-b border-slate-800 bg-slate-950/60 px-4 py-3">
              <h3 className="text-xs font-semibold text-slate-200">Platform Operators (Internal Tenant Only)</h3>
            </div>
            {loadingAdmins ? (
              <p className="p-5 text-xs text-slate-400">Loading platform operators...</p>
            ) : (
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-800 text-slate-400">
                  <tr>
                    <th className="px-4 py-3 font-medium">Name</th>
                    <th className="px-4 py-3 font-medium">Email</th>
                    <th className="px-4 py-3 font-medium">Status</th>
                    <th className="px-4 py-3 text-right font-medium">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800">
                  {admins.map((op) => (
                    <tr key={op.id}>
                      <td className="px-4 py-3 font-medium text-white">{op.fullName}</td>
                      <td className="px-4 py-3 font-mono text-slate-300">{op.email}</td>
                      <td className="px-4 py-3">
                        <span
                          className={`rounded px-2 py-0.5 text-[11px] font-semibold ${
                            op.enabled
                              ? 'bg-emerald-950/60 text-emerald-300'
                              : 'bg-rose-950/60 text-rose-300'
                          }`}
                        >
                          {op.enabled ? 'ACTIVE' : 'DISABLED'}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right">
                        {op.id !== user?.id && (
                          <button
                            type="button"
                            onClick={() =>
                              adminStatusMutation.mutate({ userId: op.id, enabled: !op.enabled })
                            }
                            className="rounded border border-slate-700 px-2.5 py-1 text-slate-200 hover:bg-slate-800"
                          >
                            {op.enabled ? 'Disable' : 'Enable'}
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        </div>
      )}

      {canViewSettings && settings && (
        <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
          <h3 className="text-sm font-semibold text-white">Platform Security &amp; Isolation Settings</h3>
          <div className="mt-3 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
            <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
              <p className="text-slate-400">JWT Signing / Issuer</p>
              <p className="mt-1 font-mono text-slate-100">
                {settings.jwtSigningAlgorithm} · {settings.jwtIssuer}
              </p>
            </div>
            <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
              <p className="text-slate-400">Token TTL (Access / Refresh)</p>
              <p className="mt-1 font-mono text-slate-100">
                {settings.accessTokenTtlSeconds}s / {settings.refreshTokenTtlSeconds}s
              </p>
            </div>
            <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
              <p className="text-slate-400">Tenant Isolation</p>
              <p className="mt-1 font-mono text-slate-100">{settings.tenantIsolationModel}</p>
            </div>
            <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
              <p className="text-slate-400">Dynamic RBAC</p>
              <p className="mt-1 font-mono text-emerald-300">
                {settings.dynamicRbacEnabled ? 'DATABASE_DRIVEN' : 'STATIC'}
              </p>
            </div>
          </div>
          <div className="mt-4 flex flex-wrap gap-2">
            {settings.platformPermissions.map((perm) => (
              <span
                key={perm.id}
                title={perm.description}
                className="rounded border border-indigo-800/60 bg-indigo-950/40 px-2.5 py-1 font-mono text-[11px] text-indigo-200"
              >
                {perm.name}
              </span>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
