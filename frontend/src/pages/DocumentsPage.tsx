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
        <h2 className="text-xl font-bold text-[#172B4D]">Company Knowledge Base</h2>
        <p className="text-sm text-[#626F86]">
          Tenant-isolated PDF &amp; DOCX repository backed by SILO object storage and PGVector.
        </p>
      </div>

      {canUpload && (
        <form onSubmit={handleUpload} className="jira-card space-y-4 rounded-lg border border-[#DFE1E6] bg-white p-5">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div>
              <h3 className="text-sm font-semibold text-[#172B4D]">Upload Document</h3>
              <p className="text-xs text-[#626F86]">Choose a PDF or DOCX and select which roles can read it.</p>
            </div>
            <input
              type="file"
              accept=".pdf,.docx"
              onChange={(e) => setSelectedFile(e.target.files?.[0] ?? null)}
              className="text-xs text-[#626F86] file:mr-3 file:cursor-pointer file:rounded-md file:border-0 file:bg-[#0052CC] file:px-3 file:py-1.5 file:text-xs file:font-semibold file:text-white file:transition-colors file:duration-200 hover:file:bg-[#0747A6]"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <span className="text-xs font-medium text-[#626F86]">Allowed roles:</span>
            {availableRoleNames.map((role) => (
              <label
                key={role}
                className="flex cursor-pointer items-center gap-1.5 rounded border border-[#DFE1E6] bg-[#FAFBFC] px-2.5 py-1 text-xs font-medium text-[#172B4D] transition-colors duration-200 hover:border-[#B3D4FF] hover:bg-[#E9F2FF]/60"
              >
                <input
                  type="checkbox"
                  checked={selectedRoles.includes(role)}
                  onChange={() => toggleRole(role)}
                  className="accent-[#0052CC]"
                />
                {role}
              </label>
            ))}
          </div>

          {uploadError && (
            <p className="rounded border border-[#FFBDAD] bg-[#FFEBE6] px-3 py-1.5 text-xs text-[#DE350B]">
              {uploadError}
            </p>
          )}

          <button
            type="submit"
            disabled={!selectedFile || uploadMutation.isPending}
            className="jira-btn-primary inline-flex items-center gap-2 rounded-md px-4 py-2 text-xs font-semibold"
          >
            <Upload className="h-3.5 w-3.5" />
            {uploadMutation.isPending ? 'Uploading...' : 'Upload Document'}
          </button>
        </form>
      )}

      {canRead && (
        <div className="jira-card overflow-hidden rounded-lg border border-[#DFE1E6] bg-white">
          <div className="border-b border-[#DFE1E6] bg-[#F4F5F7] px-5 py-3">
            <h3 className="text-sm font-semibold text-[#172B4D]">Authorized Documents</h3>
          </div>
          {isLoading ? (
            <p className="p-5 text-xs text-[#626F86]">Loading documents...</p>
          ) : documents.length === 0 ? (
            <p className="p-5 text-xs text-[#626F86]">No documents available for your roles.</p>
          ) : (
            <table className="w-full text-left text-xs">
              <thead className="border-b border-[#DFE1E6] bg-[#FAFBFC] text-[#626F86]">
                <tr>
                  <th className="px-4 py-3 font-semibold">File Name</th>
                  <th className="px-4 py-3 font-semibold">Access Roles</th>
                  <th className="px-4 py-3 font-semibold">Size</th>
                  <th className="px-4 py-3 font-semibold">Uploaded</th>
                  <th className="px-4 py-3 text-right font-semibold">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#DFE1E6]">
                {documents.map((doc) => (
                  <tr key={doc.id} className="transition-colors duration-200 hover:bg-[#E9F2FF]/45">
                    <td className="px-4 py-3 font-medium text-[#172B4D]">
                      <span className="inline-flex items-center gap-2">
                        <FileText className="h-4 w-4 text-[#0052CC]" />
                        {doc.originalFileName}
                      </span>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex flex-wrap gap-1">
                        {doc.allowedRoles.map((r) => (
                          <span
                            key={r}
                            className="rounded border border-[#B3D4FF] bg-[#E9F2FF] px-1.5 py-0.5 text-[10px] font-semibold text-[#0052CC]"
                          >
                            {r}
                          </span>
                        ))}
                      </div>
                    </td>
                    <td className="px-4 py-3 text-[#626F86]">{Math.max(1, Math.round(doc.fileSize / 1024))} KB</td>
                    <td className="px-4 py-3 text-[#626F86]">{new Date(doc.uploadedAt).toLocaleString()}</td>
                    <td className="space-x-2 px-4 py-3 text-right">
                      <button
                        type="button"
                        onClick={() => documentApi.download(doc.id, doc.originalFileName)}
                        className="jira-btn-secondary inline-flex items-center gap-1 rounded-md px-2.5 py-1 font-medium"
                      >
                        <Download className="h-3 w-3" /> Download
                      </button>
                      {canDelete && (
                        <button
                          type="button"
                          onClick={() => deleteMutation.mutate(doc.id)}
                          className="jira-btn-danger inline-flex items-center gap-1 rounded-md px-2.5 py-1 font-medium"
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
        <div className="jira-card space-y-4 rounded-lg border border-[#DFE1E6] bg-white p-5">
          <h3 className="text-sm font-semibold text-[#172B4D]">Semantic Vector Search</h3>
          <form onSubmit={handleSearch} className="flex gap-2">
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search knowledge chunks semantically..."
              className="flex-1 rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <button
              type="submit"
              disabled={searching}
              className="jira-btn-secondary inline-flex items-center gap-2 rounded-md px-4 py-2 text-xs font-semibold"
            >
              <Search className="h-3.5 w-3.5" />
              {searching ? 'Searching...' : 'Search'}
            </button>
          </form>

          {searchResults.length > 0 && (
            <div className="space-y-2">
              {searchResults.map((chunk) => (
                <div
                  key={chunk.id}
                  className="rounded-md border border-[#DFE1E6] bg-[#FAFBFC] p-3 text-xs transition-colors duration-200 hover:border-[#B3D4FF] hover:bg-white"
                >
                  <div className="flex items-center justify-between text-[#0052CC]">
                    <span className="font-semibold">{chunk.originalFileName}</span>
                    <span className="text-[#626F86]">
                      Page {chunk.pageNumber ?? '?'} · Score {chunk.score?.toFixed(3) ?? '—'}
                    </span>
                  </div>
                  <p className="mt-1.5 text-[#172B4D]">{chunk.content}</p>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
