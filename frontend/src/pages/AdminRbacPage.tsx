import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { rbacApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';
import { extractApiError } from '../lib/apiClient';
import type { RoleResponse } from '../types/api';

const DEFAULT_CREATE_PERMS = ['DOCUMENT_READ', 'RAG_CHAT', 'RAG_SEARCH'];

export const AdminRbacPage: React.FC = () => {
  const { hasPermission, hasRole } = useAuth();
  const queryClient = useQueryClient();

  const isAdmin = hasRole('ADMIN');
  const canManageRoles = hasPermission('ROLE_MANAGE');
  const canManageUsers = hasPermission('USER_MANAGE');

  const [editingRole, setEditingRole] = useState<RoleResponse | null>(null);
  const [roleName, setRoleName] = useState('');
  const [roleDescription, setRoleDescription] = useState('');
  const [rolePerms, setRolePerms] = useState<string[]>(DEFAULT_CREATE_PERMS);
  const [userRoleEdits, setUserRoleEdits] = useState<Record<string, string[]>>({});
  const [feedbackMsg, setFeedbackMsg] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const {
    data: permissions = [],
    isLoading: loadingPerms,
    error: permsError,
  } = useQuery({
    queryKey: ['rbac', 'permissions'],
    queryFn: rbacApi.listPermissions,
    enabled: canManageRoles,
  });

  const {
    data: roles = [],
    isLoading: loadingRoles,
    error: rolesError,
  } = useQuery({
    queryKey: ['rbac', 'roles'],
    queryFn: rbacApi.listRoles,
    enabled: canManageRoles,
  });

  const {
    data: users = [],
    isLoading: loadingUsers,
    error: usersError,
  } = useQuery({
    queryKey: ['rbac', 'users'],
    queryFn: rbacApi.listUsers,
    enabled: canManageUsers,
  });

  const queryError = permsError ?? rolesError ?? usersError;

  const createRoleMutation = useMutation({
    mutationFn: () =>
      rbacApi.createRole({
        name: roleName.trim().toUpperCase(),
        description: roleDescription.trim(),
        permissionNames: rolePerms,
      }),
    onSuccess: (created) => {
      setRoleName('');
      setRoleDescription('');
      setRolePerms(DEFAULT_CREATE_PERMS);
      setErrorMsg(null);
      setFeedbackMsg(`Created role ${created.name}`);
      queryClient.invalidateQueries({ queryKey: ['rbac', 'roles'] });
    },
    onError: (err) => setErrorMsg(extractApiError(err)),
  });

  const updateRoleMutation = useMutation({
    mutationFn: () =>
      rbacApi.updateRole(editingRole!.id, {
        name: roleName.trim().toUpperCase(),
        description: roleDescription.trim(),
        permissionNames: rolePerms,
      }),
    onSuccess: (updated) => {
      setEditingRole(null);
      setRoleName('');
      setRoleDescription('');
      setRolePerms(DEFAULT_CREATE_PERMS);
      setErrorMsg(null);
      setFeedbackMsg(`Updated role ${updated.name} (existing holders must re-authenticate)`);
      queryClient.invalidateQueries({ queryKey: ['rbac', 'roles'] });
      queryClient.invalidateQueries({ queryKey: ['rbac', 'users'] });
    },
    onError: (err) => setErrorMsg(extractApiError(err)),
  });

  const startEditingRole = (role: RoleResponse) => {
    setEditingRole(role);
    setRoleName(role.name);
    setRoleDescription(role.description ?? '');
    setRolePerms(role.permissions);
    setErrorMsg(null);
    setFeedbackMsg(null);
  };

  const cancelEditingRole = () => {
    setEditingRole(null);
    setRoleName('');
    setRoleDescription('');
    setRolePerms(DEFAULT_CREATE_PERMS);
  };

  const deactivateRoleMutation = useMutation({
    mutationFn: rbacApi.deactivateRole,
    onSuccess: (updated) => {
      setErrorMsg(null);
      setFeedbackMsg(`Deactivated role ${updated.name}`);
      queryClient.invalidateQueries({ queryKey: ['rbac', 'roles'] });
    },
    onError: (err) => setErrorMsg(extractApiError(err)),
  });

  const activateRoleMutation = useMutation({
    mutationFn: rbacApi.activateRole,
    onSuccess: (updated) => {
      setErrorMsg(null);
      setFeedbackMsg(`Activated role ${updated.name}`);
      queryClient.invalidateQueries({ queryKey: ['rbac', 'roles'] });
    },
    onError: (err) => setErrorMsg(extractApiError(err)),
  });

  const deleteRoleMutation = useMutation({
    mutationFn: rbacApi.deleteRole,
    onSuccess: (_, deletedId) => {
      if (editingRole?.id === deletedId) {
        cancelEditingRole();
      }
      setErrorMsg(null);
      setFeedbackMsg('Deleted deactivated role');
      queryClient.invalidateQueries({ queryKey: ['rbac', 'roles'] });
      queryClient.invalidateQueries({ queryKey: ['rbac', 'users'] });
    },
    onError: (err) => setErrorMsg(extractApiError(err)),
  });

  const assignRolesMutation = useMutation({
    mutationFn: ({ userId, roleIds }: { userId: string; roleIds: string[] }) =>
      rbacApi.assignUserRoles(userId, roleIds),
    onSuccess: (updated) => {
      setErrorMsg(null);
      setFeedbackMsg(`Updated roles for ${updated.email} (tokenVersion=${updated.tokenVersion})`);
      queryClient.invalidateQueries({ queryKey: ['rbac', 'users'] });
    },
    onError: (err) => setErrorMsg(extractApiError(err)),
  });

  const toggleStatusMutation = useMutation({
    mutationFn: ({ userId, enabled }: { userId: string; enabled: boolean }) =>
      rbacApi.updateUserStatus(userId, enabled),
    onSuccess: (updated) => {
      setErrorMsg(null);
      setFeedbackMsg(`${updated.email} is now ${updated.enabled ? 'enabled' : 'disabled'}`);
      queryClient.invalidateQueries({ queryKey: ['rbac', 'users'] });
    },
    onError: (err) => setErrorMsg(extractApiError(err)),
  });

  const toggleNewRolePerm = (perm: string) => {
    setRolePerms((prev) => (prev.includes(perm) ? prev.filter((p) => p !== perm) : [...prev, perm]));
  };

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-[#172B4D]">Dynamic Roles &amp; User Access Control</h2>
        <p className="text-sm text-[#626F86]">
          Database-driven roles and permissions. Role or permission changes bump tokenVersion to invalidate stale JWTs.
        </p>
      </div>

      {feedbackMsg && (
        <div className="rounded-md border border-[#ABF5D1] bg-[#E3FCEF] px-4 py-2 text-xs font-medium text-[#00875A]">
          {feedbackMsg}
        </div>
      )}
      {(errorMsg || queryError) && (
        <div className="rounded-md border border-[#FFBDAD] bg-[#FFEBE6] px-4 py-2 text-xs font-medium text-[#DE350B]">
          {errorMsg ?? extractApiError(queryError, 'Failed to load RBAC data')}
        </div>
      )}

      {canManageRoles && (
        <div className="grid gap-6 lg:grid-cols-2">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (editingRole) {
                updateRoleMutation.mutate();
              } else {
                createRoleMutation.mutate();
              }
            }}
            className="jira-card space-y-4 rounded-lg border border-[#DFE1E6] bg-white p-5"
          >
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-sm font-semibold text-[#172B4D]">
                {editingRole ? `Update Role: ${editingRole.name}` : 'Create Custom Role'}
              </h3>
              {editingRole && (
                <button
                  type="button"
                  onClick={cancelEditingRole}
                  className="rounded px-2 py-0.5 text-xs font-medium text-[#0052CC] transition-colors duration-200 hover:bg-[#E9F2FF]"
                >
                  Cancel
                </button>
              )}
            </div>
            <input
              type="text"
              required
              disabled={Boolean(editingRole?.systemProtected)}
              placeholder="Role name (e.g. HR_MANAGER)"
              value={roleName}
              onChange={(e) => setRoleName(e.target.value.toUpperCase())}
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20 disabled:opacity-60"
            />
            <input
              type="text"
              placeholder="Role description"
              value={roleDescription}
              onChange={(e) => setRoleDescription(e.target.value)}
              className="w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <div>
              <p className="mb-2 text-xs font-semibold text-[#172B4D]">Permissions</p>
              {loadingPerms && <p className="text-xs text-[#626F86]">Loading permissions...</p>}
              <div className="grid max-h-48 gap-1.5 overflow-y-auto sm:grid-cols-2">
                {permissions.map((p) => (
                  <label
                    key={p.id}
                    className="flex cursor-pointer items-center gap-2 rounded border border-[#DFE1E6] bg-[#FAFBFC] px-2.5 py-1.5 text-xs text-[#172B4D] transition-colors duration-200 hover:border-[#B3D4FF] hover:bg-[#E9F2FF]/50"
                  >
                    <input
                      type="checkbox"
                      checked={rolePerms.includes(p.name)}
                      onChange={() => toggleNewRolePerm(p.name)}
                      className="accent-[#0052CC]"
                    />
                    <span className="truncate font-mono">{p.name}</span>
                  </label>
                ))}
              </div>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="submit"
                disabled={createRoleMutation.isPending || updateRoleMutation.isPending}
                className="jira-btn-primary rounded-md px-4 py-2 text-xs font-semibold"
              >
                {editingRole
                  ? (updateRoleMutation.isPending ? 'Updating...' : 'Update Role Permissions')
                  : (createRoleMutation.isPending ? 'Creating...' : 'Create Role')}
              </button>
              {editingRole && (
                <button
                  type="button"
                  onClick={cancelEditingRole}
                  className="jira-btn-secondary rounded-md px-4 py-2 text-xs font-semibold"
                >
                  Cancel
                </button>
              )}
            </div>
          </form>

          <div className="jira-card space-y-3 rounded-lg border border-[#DFE1E6] bg-white p-5">
            <h3 className="text-sm font-semibold text-[#172B4D]">Tenant Roles</h3>
            {loadingRoles && <p className="text-xs text-[#626F86]">Loading roles...</p>}
            {!loadingRoles && roles.length === 0 && (
              <p className="text-xs text-[#626F86]">No roles loaded.</p>
            )}
            <div className="space-y-2.5">
              {roles.map((r) => (
                <div
                  key={r.id}
                  className="rounded-md border border-[#DFE1E6] bg-[#F4F5F7]/70 p-3 text-xs transition-colors duration-200 hover:border-[#B3D4FF] hover:bg-[#FAFBFC]"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-semibold text-[#172B4D]">
                      {r.name}{' '}
                      <span
                        className={`ml-1 rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                          r.active
                            ? 'bg-[#E3FCEF] text-[#00875A]'
                            : 'bg-[#FFEBE6] text-[#DE350B]'
                        }`}
                      >
                        {r.active ? 'ACTIVE' : 'INACTIVE'}
                      </span>
                    </span>
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => startEditingRole(r)}
                        className="jira-btn-secondary rounded px-2 py-0.5 text-[11px] font-semibold"
                      >
                        Edit Permissions
                      </button>
                      {r.active && !r.systemProtected && (
                        <button
                          type="button"
                          onClick={() => deactivateRoleMutation.mutate(r.id)}
                          className="jira-btn-danger rounded px-2 py-0.5 text-[11px] font-semibold"
                        >
                          Deactivate
                        </button>
                      )}
                      {!r.active && (
                        <>
                          <button
                            type="button"
                            onClick={() => activateRoleMutation.mutate(r.id)}
                            className="rounded border border-[#ABF5D1] bg-[#E3FCEF] px-2 py-0.5 text-[11px] font-semibold text-[#00875A] transition-all duration-200 hover:border-[#00875A] hover:bg-[#ABF5D1] active:bg-[#79F2C0]"
                          >
                            Activate
                          </button>
                          {isAdmin && !r.systemProtected && (
                            <button
                              type="button"
                              disabled={deleteRoleMutation.isPending}
                              onClick={() => deleteRoleMutation.mutate(r.id)}
                              className="jira-btn-danger rounded px-2 py-0.5 text-[11px] font-semibold"
                            >
                              Delete
                            </button>
                          )}
                        </>
                      )}
                    </div>
                  </div>
                  <p className="mt-1 text-[#626F86]">{r.description}</p>
                  <div className="mt-2 flex flex-wrap gap-1">
                    {r.permissions.map((perm) => (
                      <span
                        key={perm}
                        className="rounded border border-[#DFE1E6] bg-white px-1.5 py-0.5 font-mono text-[10px] text-[#172B4D]"
                      >
                        {perm}
                      </span>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {canManageUsers && (
        <div className="jira-card overflow-hidden rounded-lg border border-[#DFE1E6] bg-white">
          <div className="border-b border-[#DFE1E6] bg-[#F4F5F7] px-5 py-3">
            <h3 className="text-sm font-semibold text-[#172B4D]">Company Users</h3>
          </div>
          {loadingUsers && <p className="p-4 text-xs text-[#626F86]">Loading users...</p>}
          <div className="divide-y divide-[#DFE1E6]">
            {users.map((u) => {
              const currentSelection = userRoleEdits[u.id] ?? u.roles;
              return (
                <div
                  key={u.id}
                  className="flex flex-wrap items-center justify-between gap-4 p-4 text-xs transition-colors duration-200 hover:bg-[#FAFBFC]"
                >
                  <div>
                    <p className="text-sm font-semibold text-[#172B4D]">{u.fullName}</p>
                    <p className="text-[#626F86]">{u.email}</p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {roles
                      .filter((r) => r.active)
                      .map((r) => (
                        <label
                          key={r.id}
                          className="flex cursor-pointer items-center gap-1.5 rounded border border-[#DFE1E6] bg-[#FAFBFC] px-2 py-1 text-[#172B4D] transition-colors duration-200 hover:border-[#B3D4FF] hover:bg-[#E9F2FF]/60"
                        >
                          <input
                            type="checkbox"
                            checked={currentSelection.includes(r.name)}
                            onChange={() => {
                              const next = currentSelection.includes(r.name)
                                ? currentSelection.filter((x) => x !== r.name)
                                : [...currentSelection, r.name];
                              setUserRoleEdits((prev) => ({ ...prev, [u.id]: next }));
                            }}
                            className="accent-[#0052CC]"
                          />
                          {r.name}
                        </label>
                      ))}
                    <button
                      type="button"
                      onClick={() => {
                        const roleIds = roles
                          .filter((r) => r.active && currentSelection.includes(r.name))
                          .map((r) => r.id);
                        assignRolesMutation.mutate({ userId: u.id, roleIds });
                      }}
                      className="jira-btn-primary rounded-md px-2.5 py-1 font-semibold"
                    >
                      Save Roles
                    </button>
                    <button
                      type="button"
                      onClick={() => toggleStatusMutation.mutate({ userId: u.id, enabled: !u.enabled })}
                      className={`rounded-md border px-2.5 py-1 font-semibold transition-all duration-200 ${
                        u.enabled
                          ? 'jira-btn-danger'
                          : 'border-[#ABF5D1] bg-[#E3FCEF] text-[#00875A] hover:border-[#00875A] hover:bg-[#ABF5D1] active:bg-[#79F2C0]'
                      }`}
                    >
                      {u.enabled ? 'Disable' : 'Enable'}
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
};
