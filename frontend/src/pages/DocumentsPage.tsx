import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Download, FileText, Search, Trash2, Upload } from 'lucide-react';
import { documentApi, ragApi, rbacApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';
import { extractApiError } from '../lib/apiClient';
import type { SimilarChunkResponse } from '../types/api';

const DEFAULT_ROLES = ['ADMIN', 'EMPLOYEE', 'SUPPORT_AGENT'];

export const DocumentsPage: React.FC = () => {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();

  const canUpload = hasPermission('DOCUMENT_UPLOAD');
  const canRead = hasPermission('DOCUMENT_READ');
  const canDelete = hasPermission('DOCUMENT_DELETE');
  const canSearch = hasPermission('RAG_SEARCH');
  const canManageRoles = hasPermission('ROLE_MANAGE');

  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [selectedRoles, setSelectedRoles] = useState<string[]>(DEFAULT_ROLES);
  const [uploadError, setUploadError] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<SimilarChunkResponse[]>([]);
  const [searching, setSearching] = useState(false);

  const { data: documents = [], isLoading } = useQuery({
    queryKey: ['documents'],
    queryFn: documentApi.list,
    enabled: canRead,
  });

  const { data: tenantRoles = [] } = useQuery({
    queryKey: ['rbac', 'roles'],
    queryFn: rbacApi.listRoles,
    enabled: canUpload && canManageRoles,
  });

  const availableRoleNames = tenantRoles.length > 0
    ? tenantRoles.filter((r) => r.active).map((r) => r.name)
    : DEFAULT_ROLES;

  const uploadMutation = useMutation({
    mutationFn: () => documentApi.upload(selectedFile!, selectedRoles),
    onSuccess: () => {
      setSelectedFile(null);
      setUploadError(null);
      queryClient.invalidateQueries({ queryKey: ['documents'] });
    },
    onError: (err) => setUploadError(extractApiError(err, 'Upload failed')),
  });

  const deleteMutation = useMutation({
    mutationFn: documentApi.delete,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['documents'] }),
  });

  const toggleRole = (role: string) => {
    setSelectedRoles((prev) =>
      prev.includes(role) ? prev.filter((r) => r !== role) : [...prev, role],
    );
  };

  const handleUpload = (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedFile) return;
    uploadMutation.mutate();
  };

  const handleSearch = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!searchQuery.trim()) return;
    setSearching(true);
    try {
      const results = await ragApi.searchVectors(searchQuery.trim(), 5);
      setSearchResults(results);
    } finally {
      setSearching(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-white">Company Knowledge Base</h2>
        <p className="text-sm text-slate-400">
          Tenant-isolated PDF &amp; DOCX repository backed by SILO object storage and PGVector.
        </p>
      </div>

      {canUpload && (
        <form onSubmit={handleUpload} className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div>
              <h3 className="text-sm font-semibold text-white">Upload Document</h3>
              <p className="text-xs text-slate-400">Choose a PDF or DOCX and select which roles can read it.</p>
            </div>
            <input
              type="file"
              accept=".pdf,.docx"
              onChange={(e) => setSelectedFile(e.target.files?.[0] ?? null)}
              className="text-xs text-slate-300 file:mr-3 file:rounded-lg file:border-0 file:bg-indigo-600 file:px-3 file:py-1.5 file:text-xs file:font-semibold file:text-white hover:file:bg-indigo-500"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <span className="text-xs font-medium text-slate-400">Allowed roles:</span>
            {availableRoleNames.map((role) => (
              <label
                key={role}
                className="flex cursor-pointer items-center gap-1.5 rounded-md border border-slate-700 bg-slate-950 px-2.5 py-1 text-xs text-slate-200"
              >
                <input
                  type="checkbox"
                  checked={selectedRoles.includes(role)}
                  onChange={() => toggleRole(role)}
                  className="accent-indigo-500"
                />
                {role}
              </label>
            ))}
          </div>

          {uploadError && <p className="text-xs text-rose-400">{uploadError}</p>}

          <button
            type="submit"
            disabled={!selectedFile || uploadMutation.isPending}
            className="inline-flex items-center gap-2 rounded-lg bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-500 disabled:opacity-50"
          >
            <Upload className="h-3.5 w-3.5" />
            {uploadMutation.isPending ? 'Uploading...' : 'Upload Document'}
          </button>
        </form>
      )}

      {canRead && (
        <div className="overflow-hidden rounded-xl border border-slate-800 bg-slate-900/70">
          <div className="border-b border-slate-800 px-5 py-3">
            <h3 className="text-sm font-semibold text-white">Authorized Documents</h3>
          </div>
          {isLoading ? (
            <p className="p-5 text-xs text-slate-400">Loading documents...</p>
          ) : documents.length === 0 ? (
            <p className="p-5 text-xs text-slate-400">No documents available for your roles.</p>
          ) : (
            <table className="w-full text-left text-xs">
              <thead className="border-b border-slate-800 bg-slate-950/60 text-slate-400">
                <tr>
                  <th className="px-4 py-3 font-medium">File Name</th>
                  <th className="px-4 py-3 font-medium">Access Roles</th>
                  <th className="px-4 py-3 font-medium">Size</th>
                  <th className="px-4 py-3 font-medium">Uploaded</th>
                  <th className="px-4 py-3 text-right font-medium">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800">
                {documents.map((doc) => (
                  <tr key={doc.id} className="hover:bg-slate-800/40">
                    <td className="px-4 py-3 font-medium text-white">
                      <span className="inline-flex items-center gap-2">
                        <FileText className="h-4 w-4 text-indigo-400" />
                        {doc.originalFileName}
                      </span>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex flex-wrap gap-1">
                        {doc.allowedRoles.map((r) => (
                          <span key={r} className="rounded bg-slate-800 px-1.5 py-0.5 text-[10px] text-indigo-300">
                            {r}
                          </span>
                        ))}
                      </div>
                    </td>
                    <td className="px-4 py-3 text-slate-400">{Math.max(1, Math.round(doc.fileSize / 1024))} KB</td>
                    <td className="px-4 py-3 text-slate-400">{new Date(doc.uploadedAt).toLocaleString()}</td>
                    <td className="px-4 py-3 text-right space-x-2">
                      <button
                        type="button"
                        onClick={() => documentApi.download(doc.id, doc.originalFileName)}
                        className="inline-flex items-center gap-1 rounded border border-slate-700 px-2.5 py-1 text-slate-200 hover:bg-slate-800"
                      >
                        <Download className="h-3 w-3" /> Download
                      </button>
                      {canDelete && (
                        <button
                          type="button"
                          onClick={() => deleteMutation.mutate(doc.id)}
                          className="inline-flex items-center gap-1 rounded border border-rose-500/30 px-2.5 py-1 text-rose-300 hover:bg-rose-950/60"
                        >
                          <Trash2 className="h-3 w-3" /> Delete
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      {canSearch && (
        <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 space-y-4">
          <h3 className="text-sm font-semibold text-white">Semantic Vector Search</h3>
          <form onSubmit={handleSearch} className="flex gap-2">
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search knowledge chunks semantically..."
              className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-indigo-500 focus:outline-none"
            />
            <button
              type="submit"
              disabled={searching}
              className="inline-flex items-center gap-2 rounded-lg bg-slate-800 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-700"
            >
              <Search className="h-3.5 w-3.5" />
              {searching ? 'Searching...' : 'Search'}
            </button>
          </form>

          {searchResults.length > 0 && (
            <div className="space-y-2">
              {searchResults.map((chunk) => (
                <div key={chunk.id} className="rounded-lg border border-slate-800 bg-slate-950 p-3 text-xs">
                  <div className="flex items-center justify-between text-indigo-300">
                    <span className="font-semibold">{chunk.originalFileName}</span>
                    <span>
                      Page {chunk.pageNumber ?? '?'} · Score {chunk.score?.toFixed(3) ?? '—'}
                    </span>
                  </div>
                  <p className="mt-1.5 text-slate-300">{chunk.content}</p>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
