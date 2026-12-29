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
        <h2 className="text-xl font-bold text-white">Dynamic Roles &amp; User Access Control</h2>
        <p className="text-sm text-slate-400">
          Database-driven roles and permissions. Role or permission changes bump tokenVersion to invalidate stale JWTs.
        </p>
      </div>

      {feedbackMsg && (
        <div className="rounded-lg border border-emerald-500/40 bg-emerald-950/40 px-4 py-2 text-xs text-emerald-200">
          {feedbackMsg}
        </div>
      )}
      {(errorMsg || queryError) && (
        <div className="rounded-lg border border-rose-500/40 bg-rose-950/40 px-4 py-2 text-xs text-rose-200">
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
            className="space-y-4 rounded-xl border border-slate-800 bg-slate-900/70 p-5"
          >
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-sm font-semibold text-white">
                {editingRole ? `Update Role: ${editingRole.name}` : 'Create Custom Role'}
              </h3>
              {editingRole && (
                <button
                  type="button"
                  onClick={cancelEditingRole}
                  className="text-xs text-slate-400 hover:text-white"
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
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white disabled:opacity-60"
            />
            <input
              type="text"
              placeholder="Role description"
              value={roleDescription}
              onChange={(e) => setRoleDescription(e.target.value)}
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white"
            />
            <div>
              <p className="mb-2 text-xs font-medium text-slate-400">Permissions</p>
              {loadingPerms && <p className="text-xs text-slate-400">Loading permissions...</p>}
              <div className="grid max-h-48 gap-1.5 overflow-y-auto sm:grid-cols-2">
                {permissions.map((p) => (
                  <label
                    key={p.id}
                    className="flex items-center gap-2 rounded border border-slate-800 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-200"
                  >
                    <input
                      type="checkbox"
                      checked={rolePerms.includes(p.name)}
                      onChange={() => toggleNewRolePerm(p.name)}
                      className="accent-indigo-500"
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
                className="rounded-lg bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-500 disabled:opacity-50"
              >
                {editingRole
                  ? (updateRoleMutation.isPending ? 'Updating...' : 'Update Role Permissions')
                  : (createRoleMutation.isPending ? 'Creating...' : 'Create Role')}
              </button>
              {editingRole && (
                <button
                  type="button"
                  onClick={cancelEditingRole}
                  className="rounded-lg border border-slate-700 px-4 py-2 text-xs font-medium text-slate-300 hover:bg-slate-800"
                >
                  Cancel
                </button>
              )}
            </div>
          </form>

          <div className="space-y-3 rounded-xl border border-slate-800 bg-slate-900/70 p-5">
            <h3 className="text-sm font-semibold text-white">Tenant Roles</h3>
            {loadingRoles && <p className="text-xs text-slate-400">Loading roles...</p>}
            {!loadingRoles && roles.length === 0 && (
              <p className="text-xs text-slate-400">No roles loaded.</p>
            )}
            <div className="space-y-2.5">
              {roles.map((r) => (
                <div key={r.id} className="rounded-lg border border-slate-800 bg-slate-950/70 p-3 text-xs">
                  <div className="flex items-center justify-between">
                    <span className="font-semibold text-white">
                      {r.name}{' '}
                      <span className={`ml-1 text-[10px] ${r.active ? 'text-emerald-400' : 'text-rose-400'}`}>
                        ({r.active ? 'ACTIVE' : 'INACTIVE'})
                      </span>
                    </span>
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => startEditingRole(r)}
                        className="rounded border border-indigo-500/40 px-2 py-0.5 text-[11px] text-indigo-300 hover:bg-indigo-950/50"
                      >
                        Edit Permissions
                      </button>
                      {r.active && !r.systemProtected && (
                        <button
                          type="button"
                          onClick={() => deactivateRoleMutation.mutate(r.id)}
                          className="rounded border border-rose-500/30 px-2 py-0.5 text-[11px] text-rose-300 hover:bg-rose-950/50"
                        >
                          Deactivate
                        </button>
                      )}
                      {!r.active && (
                        <>
                          <button
                            type="button"
                            onClick={() => activateRoleMutation.mutate(r.id)}
                            className="rounded border border-emerald-500/40 px-2 py-0.5 text-[11px] text-emerald-300 hover:bg-emerald-950/50"
                          >
                            Activate
                          </button>
                          {isAdmin && !r.systemProtected && (
                            <button
                              type="button"
                              disabled={deleteRoleMutation.isPending}
                              onClick={() => deleteRoleMutation.mutate(r.id)}
                              className="rounded border border-rose-500/40 bg-rose-950/40 px-2 py-0.5 text-[11px] text-rose-300 hover:bg-rose-950/70 disabled:opacity-50"
                            >
                              Delete
                            </button>
                          )}
                        </>
                      )}
                    </div>
                  </div>
                  <p className="mt-1 text-slate-400">{r.description}</p>
                  <div className="mt-2 flex flex-wrap gap-1">
                    {r.permissions.map((perm) => (
                      <span key={perm} className="rounded bg-slate-800 px-1.5 py-0.5 font-mono text-[10px] text-slate-300">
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
        <div className="overflow-hidden rounded-xl border border-slate-800 bg-slate-900/70">
          <div className="border-b border-slate-800 px-5 py-3">
            <h3 className="text-sm font-semibold text-white">Company Users</h3>
          </div>
          {loadingUsers && <p className="p-4 text-xs text-slate-400">Loading users...</p>}
          <div className="divide-y divide-slate-800">
            {users.map((u) => {
              const currentSelection = userRoleEdits[u.id] ?? u.roles;
              return (
                <div key={u.id} className="flex flex-wrap items-center justify-between gap-4 p-4 text-xs">
                  <div>
                    <p className="text-sm font-semibold text-white">{u.fullName}</p>
                    <p className="text-slate-400">{u.email}</p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {roles
                      .filter((r) => r.active)
                      .map((r) => (
                        <label
                          key={r.id}
                          className="flex items-center gap-1 rounded border border-slate-700 bg-slate-950 px-2 py-1 text-slate-200"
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
                            className="accent-indigo-500"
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
                      className="rounded bg-indigo-600 px-2.5 py-1 font-semibold text-white hover:bg-indigo-500"
                    >
                      Save Roles
                    </button>
                    <button
                      type="button"
                      onClick={() => toggleStatusMutation.mutate({ userId: u.id, enabled: !u.enabled })}
                      className={`rounded border px-2.5 py-1 font-medium ${
                        u.enabled
                          ? 'border-rose-500/30 text-rose-300 hover:bg-rose-950/50'
                          : 'border-emerald-500/30 text-emerald-300 hover:bg-emerald-950/50'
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
