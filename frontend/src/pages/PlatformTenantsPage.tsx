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
        <h2 className="text-xl font-bold text-[#172B4D]">Platform Governance</h2>
        <p className="text-sm text-[#626F86]">
          Privacy-isolated SUPER_ADMIN console. Customer employee details, documents, chats, and tickets remain strictly inaccessible.
        </p>
      </div>

      {canReadAnalytics && analytics && (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
          <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-4">
            <p className="text-xs font-medium text-[#626F86]">Company Tenants</p>
            <p className="mt-1 text-2xl font-bold text-[#172B4D]">{analytics.totalCompanyTenants}</p>
          </div>
          <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-4">
            <p className="text-xs font-medium text-[#626F86]">Active Companies</p>
            <p className="mt-1 text-2xl font-bold text-[#00875A]">{analytics.activeCompanyTenants}</p>
          </div>
          <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-4">
            <p className="text-xs font-medium text-[#626F86]">Suspended Companies</p>
            <p className="mt-1 text-2xl font-bold text-[#DE350B]">{analytics.suspendedCompanyTenants}</p>
          </div>
          <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-4">
            <p className="text-xs font-medium text-[#626F86]">Total Users (Count Only)</p>
            <p className="mt-1 text-2xl font-bold text-[#0052CC]">{analytics.totalCompanyUsersCount}</p>
          </div>
          <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-4">
            <p className="text-xs font-medium text-[#626F86]">Platform Operators</p>
            <p className="mt-1 text-2xl font-bold text-[#6554C0]">{analytics.totalPlatformOperators}</p>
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
            className="jira-card space-y-3 rounded-lg border border-[#DFE1E6] bg-white p-5"
          >
            <h3 className="text-sm font-semibold text-[#172B4D]">Onboard Company Tenant</h3>
            <p className="text-xs text-[#626F86]">Creates a new isolated company workspace and initial company admin.</p>

            {tenantError && (
              <p className="rounded border border-[#FFBDAD] bg-[#FFEBE6] p-2 text-xs text-[#DE350B]">{tenantError}</p>
            )}
            {tenantFeedback && (
              <p className="rounded border border-[#ABF5D1] bg-[#E3FCEF] p-2 text-xs text-[#00875A]">
                {tenantFeedback}
              </p>
            )}

            <input
              type="text"
              placeholder="Company Name (e.g. Acme Corp)"
              value={companyName}
              onChange={(e) => setCompanyName(e.target.value)}
              required
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <input
              type="text"
              placeholder="Company Slug (e.g. acme-corp)"
              value={companySlug}
              onChange={(e) => setCompanySlug(e.target.value)}
              required
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <input
              type="text"
              placeholder="Initial Admin Name"
              value={adminFullName}
              onChange={(e) => setAdminFullName(e.target.value)}
              required
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <input
              type="email"
              placeholder="Initial Admin Email"
              value={adminEmail}
              onChange={(e) => setAdminEmail(e.target.value)}
              required
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <input
              type="password"
              placeholder="Initial Admin Password (min 8 chars)"
              value={adminPassword}
              onChange={(e) => setAdminPassword(e.target.value)}
              required
              minLength={8}
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <button
              type="submit"
              disabled={createTenantMutation.isPending}
              className="jira-btn-primary w-full rounded-md px-3 py-2 text-xs font-semibold"
            >
              {createTenantMutation.isPending ? 'Creating...' : 'Create Company Tenant'}
            </button>
          </form>

          <div className="jira-card overflow-hidden rounded-lg border border-[#DFE1E6] bg-white lg:col-span-2">
            {loadingTenants ? (
              <p className="p-5 text-xs text-[#626F86]">Loading tenants...</p>
            ) : (
              <table className="w-full text-left text-xs">
                <thead className="border-b border-[#DFE1E6] bg-[#F4F5F7] text-[#626F86]">
                  <tr>
                    <th className="px-4 py-3 font-semibold">Company</th>
                    <th className="px-4 py-3 font-semibold">Slug</th>
                    <th className="px-4 py-3 font-semibold">Status</th>
                    <th className="px-4 py-3 text-right font-semibold">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#DFE1E6]">
                  {tenants.map((t) => (
                    <tr key={t.id} className="transition-colors duration-200 hover:bg-[#E9F2FF]/45">
                      <td className="px-4 py-3 font-medium text-[#172B4D]">{t.name}</td>
                      <td className="px-4 py-3 font-mono text-[#626F86]">{t.slug}</td>
                      <td className="px-4 py-3">
                        <span
                          className={`rounded px-2 py-0.5 text-[11px] font-semibold ${
                            t.status === 'ACTIVE'
                              ? 'bg-[#E3FCEF] text-[#00875A]'
                              : 'bg-[#FFEBE6] text-[#DE350B]'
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
                            className="jira-btn-secondary rounded-md px-2.5 py-1 font-semibold"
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
            className="jira-card space-y-3 rounded-lg border border-[#DFE1E6] bg-white p-5"
          >
            <h3 className="text-sm font-semibold text-[#172B4D]">Add Platform SUPER_ADMIN</h3>
            <p className="text-xs text-[#626F86]">
              Scoped strictly to the internal platform tenant. Does not grant access to company employee records.
            </p>

            {opError && (
              <p className="rounded border border-[#FFBDAD] bg-[#FFEBE6] p-2 text-xs text-[#DE350B]">{opError}</p>
            )}
            {opFeedback && (
              <p className="rounded border border-[#ABF5D1] bg-[#E3FCEF] p-2 text-xs text-[#00875A]">{opFeedback}</p>
            )}

            <input
              type="text"
              placeholder="Operator Full Name"
              value={opName}
              onChange={(e) => setOpName(e.target.value)}
              required
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <input
              type="email"
              placeholder="Operator Email"
              value={opEmail}
              onChange={(e) => setOpEmail(e.target.value)}
              required
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <input
              type="password"
              placeholder="Password (min 8 chars)"
              value={opPassword}
              onChange={(e) => setOpPassword(e.target.value)}
              required
              minLength={8}
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-xs text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <button
              type="submit"
              disabled={createAdminMutation.isPending}
              className="jira-btn-primary w-full rounded-md px-3 py-2 text-xs font-semibold"
            >
              {createAdminMutation.isPending ? 'Adding...' : 'Create SUPER_ADMIN'}
            </button>
          </form>

          <div className="jira-card overflow-hidden rounded-lg border border-[#DFE1E6] bg-white lg:col-span-2">
            <div className="border-b border-[#DFE1E6] bg-[#F4F5F7] px-4 py-3">
              <h3 className="text-xs font-semibold text-[#172B4D]">Platform Operators (Internal Tenant Only)</h3>
            </div>
            {loadingAdmins ? (
              <p className="p-5 text-xs text-[#626F86]">Loading platform operators...</p>
            ) : (
              <table className="w-full text-left text-xs">
                <thead className="border-b border-[#DFE1E6] bg-[#FAFBFC] text-[#626F86]">
                  <tr>
                    <th className="px-4 py-3 font-semibold">Name</th>
                    <th className="px-4 py-3 font-semibold">Email</th>
                    <th className="px-4 py-3 font-semibold">Status</th>
                    <th className="px-4 py-3 text-right font-semibold">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#DFE1E6]">
                  {admins.map((op) => (
                    <tr key={op.id} className="transition-colors duration-200 hover:bg-[#E9F2FF]/45">
                      <td className="px-4 py-3 font-medium text-[#172B4D]">{op.fullName}</td>
                      <td className="px-4 py-3 font-mono text-[#626F86]">{op.email}</td>
                      <td className="px-4 py-3">
                        <span
                          className={`rounded px-2 py-0.5 text-[11px] font-semibold ${
                            op.enabled
                              ? 'bg-[#E3FCEF] text-[#00875A]'
                              : 'bg-[#FFEBE6] text-[#DE350B]'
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
                            className="jira-btn-secondary rounded-md px-2.5 py-1 font-semibold"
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
        <div className="jira-card rounded-lg border border-[#DFE1E6] bg-white p-5">
          <h3 className="text-sm font-semibold text-[#172B4D]">Platform Security &amp; Isolation Settings</h3>
          <div className="mt-3 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
            <div className="rounded-md border border-[#DFE1E6] bg-[#F4F5F7] p-3">
              <p className="text-[#626F86]">JWT Signing / Issuer</p>
              <p className="mt-1 font-mono font-medium text-[#172B4D]">
                {settings.jwtSigningAlgorithm} · {settings.jwtIssuer}
              </p>
            </div>
            <div className="rounded-md border border-[#DFE1E6] bg-[#F4F5F7] p-3">
              <p className="text-[#626F86]">Token TTL (Access / Refresh)</p>
              <p className="mt-1 font-mono font-medium text-[#172B4D]">
                {settings.accessTokenTtlSeconds}s / {settings.refreshTokenTtlSeconds}s
              </p>
            </div>
            <div className="rounded-md border border-[#DFE1E6] bg-[#F4F5F7] p-3">
              <p className="text-[#626F86]">Tenant Isolation</p>
              <p className="mt-1 font-mono font-medium text-[#172B4D]">{settings.tenantIsolationModel}</p>
            </div>
            <div className="rounded-md border border-[#DFE1E6] bg-[#F4F5F7] p-3">
              <p className="text-[#626F86]">Dynamic RBAC</p>
              <p className="mt-1 font-mono font-semibold text-[#00875A]">
                {settings.dynamicRbacEnabled ? 'DATABASE_DRIVEN' : 'STATIC'}
              </p>
            </div>
          </div>
          <div className="mt-4 flex flex-wrap gap-2">
            {settings.platformPermissions.map((perm) => (
              <span
                key={perm.id}
                title={perm.description}
                className="cursor-help rounded border border-[#C0B6F2] bg-[#EAE6FF] px-2.5 py-1 font-mono text-[11px] font-medium text-[#6554C0] transition-colors duration-200 hover:border-[#6554C0] hover:bg-[#DFD8FD]"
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
