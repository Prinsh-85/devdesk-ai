import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Bot, MessageSquarePlus, Send, ThumbsDown, ThumbsUp, Trash2 } from 'lucide-react';
import { documentApi, ragApi } from '../api/devdeskApi';
import { useAuth } from '../auth/AuthContext';
import { extractApiError } from '../lib/apiClient';
import type { ChatMessageResponse, CitationResponse } from '../types/api';

export const RagChatPage: React.FC = () => {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();

  const [activeSessionId, setActiveSessionId] = useState<string | null>(null);
  const [question, setQuestion] = useState('');
  const [selectedDocId, setSelectedDocId] = useState<string>('');
  const [topK, setTopK] = useState<number>(5);
  const [error, setError] = useState<string | null>(null);

  const { data: sessions = [] } = useQuery({
    queryKey: ['rag', 'sessions'],
    queryFn: ragApi.listSessions,
  });

  const { data: documents = [] } = useQuery({
    queryKey: ['documents'],
    queryFn: documentApi.list,
    enabled: hasPermission('DOCUMENT_READ'),
  });

  const { data: sessionDetail, isFetching: loadingDetail } = useQuery({
    queryKey: ['rag', 'session', activeSessionId],
    queryFn: () => ragApi.getSession(activeSessionId!),
    enabled: Boolean(activeSessionId),
  });

  const askMutation = useMutation({
    mutationFn: () =>
      ragApi.ask({
        question: question.trim(),
        sessionId: activeSessionId,
        topK,
        documentId: selectedDocId || null,
      }),
    onSuccess: (res) => {
      setQuestion('');
      setError(null);
      setActiveSessionId(res.sessionId);
      queryClient.invalidateQueries({ queryKey: ['rag', 'sessions'] });
      queryClient.invalidateQueries({ queryKey: ['rag', 'session', res.sessionId] });
    },
    onError: (err) => setError(extractApiError(err, 'Failed to ask DevDesk AI')),
  });

  const deleteSessionMutation = useMutation({
    mutationFn: ragApi.deleteSession,
    onSuccess: (_, deletedId) => {
      if (activeSessionId === deletedId) {
        setActiveSessionId(null);
      }
      queryClient.invalidateQueries({ queryKey: ['rag', 'sessions'] });
    },
  });

  const feedbackMutation = useMutation({
    mutationFn: ({ messageId, feedback }: { messageId: string; feedback: 1 | -1 }) =>
      ragApi.submitFeedback(messageId, feedback),
    onSuccess: () => {
      if (activeSessionId) {
        queryClient.invalidateQueries({ queryKey: ['rag', 'session', activeSessionId] });
      }
    },
  });

  const handleAsk = (e: React.FormEvent) => {
    e.preventDefault();
    if (!question.trim()) return;
    askMutation.mutate();
  };

  return (
    <div className="grid h-[calc(100vh-4rem)] gap-4 lg:grid-cols-[260px_1fr]">
      <div className="jira-card flex flex-col rounded-lg border border-[#DFE1E6] bg-[#F4F5F7] p-3">
        <button
          type="button"
          onClick={() => setActiveSessionId(null)}
          className="jira-btn-primary mb-3 flex items-center justify-center gap-2 rounded-md px-3 py-2 text-xs font-semibold"
        >
          <MessageSquarePlus className="h-4 w-4" />
          New Conversation
        </button>
        <div className="flex-1 space-y-1 overflow-y-auto">
          {sessions.map((s) => (
            <div
              key={s.id}
              className={`group flex items-center justify-between rounded-md px-2.5 py-2 text-xs transition-all duration-200 ${
                activeSessionId === s.id
                  ? 'border border-[#B3D4FF] bg-[#E9F2FF] font-semibold text-[#0052CC]'
                  : 'text-[#172B4D] hover:bg-[#E9F2FF]/70 hover:text-[#0052CC]'
              }`}
            >
              <button
                type="button"
                onClick={() => setActiveSessionId(s.id)}
                className="flex-1 truncate text-left"
                title={s.title}
              >
                {s.title}
              </button>
              <button
                type="button"
                onClick={() => deleteSessionMutation.mutate(s.id)}
                className="ml-2 hidden rounded p-1 text-[#626F86] transition-colors duration-200 hover:bg-[#FFEBE6] hover:text-[#DE350B] group-hover:block"
                aria-label="Delete session"
              >
                <Trash2 className="h-3.5 w-3.5" />
              </button>
            </div>
          ))}
          {sessions.length === 0 && (
            <p className="px-2 py-4 text-center text-xs text-[#626F86]">No chat sessions yet</p>
          )}
        </div>
      </div>

      <div className="jira-card flex flex-col rounded-lg border border-[#DFE1E6] bg-white">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#DFE1E6] bg-[#F4F5F7] px-5 py-3">
          <div className="flex items-center gap-2">
            <Bot className="h-5 w-5 text-[#0052CC]" />
            <h2 className="text-sm font-semibold text-[#172B4D]">DevDesk AI Knowledge Assistant</h2>
          </div>
          <div className="flex items-center gap-2">
            <select
              value={selectedDocId}
              onChange={(e) => setSelectedDocId(e.target.value)}
              className="rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] transition-colors duration-200 hover:border-[#0052CC] focus:border-[#0C66E4] focus:outline-none"
            >
              <option value="">All authorized documents</option>
              {documents.map((doc) => (
                <option key={doc.id} value={doc.id}>
                  {doc.originalFileName}
                </option>
              ))}
            </select>
            <select
              value={topK}
              onChange={(e) => setTopK(Number(e.target.value))}
              className="rounded-md border border-[#DFE1E6] bg-white px-2.5 py-1.5 text-xs text-[#172B4D] transition-colors duration-200 hover:border-[#0052CC] focus:border-[#0C66E4] focus:outline-none"
            >
              <option value={3}>Top 3</option>
              <option value={5}>Top 5</option>
              <option value={8}>Top 8</option>
            </select>
          </div>
        </div>

        <div className="flex-1 space-y-4 overflow-y-auto bg-white p-5">
          {!activeSessionId && (
            <div className="flex h-full flex-col items-center justify-center text-center text-[#626F86]">
              <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-xl bg-[#E9F2FF] text-[#0052CC]">
                <Bot className="h-7 w-7" />
              </div>
              <p className="text-sm font-semibold text-[#172B4D]">
                Ask questions grounded strictly in your company&apos;s knowledge base
              </p>
              <p className="mt-1 max-w-md text-xs text-[#626F86]">
                Retrieval enforces tenant and role access scopes automatically before context reaches Groq LLM.
              </p>
            </div>
          )}

          {loadingDetail && activeSessionId && (
            <p className="text-xs text-[#626F86]">Loading conversation...</p>
          )}

          {sessionDetail?.messages.map((msg: ChatMessageResponse) => (
            <div
              key={msg.id}
              className={`rounded-lg p-4 ${
                msg.role === 'USER'
                  ? 'ml-auto max-w-2xl border border-[#B3D4FF] bg-[#E9F2FF] text-[#172B4D]'
                  : 'max-w-3xl border border-[#DFE1E6] bg-[#F4F5F7]/70 text-[#172B4D]'
              }`}
            >
              <div className="mb-1 flex items-center justify-between text-[11px] text-[#626F86]">
                <span className="font-semibold uppercase tracking-wider">{msg.role}</span>
                {msg.model && <span className="font-mono">{msg.model}</span>}
              </div>
              <p className="whitespace-pre-wrap text-sm leading-relaxed text-[#172B4D]">{msg.content}</p>

              {msg.citations?.length > 0 && (
                <div className="mt-3 space-y-2 border-t border-[#DFE1E6] pt-3">
                  <p className="text-[11px] font-semibold uppercase tracking-wider text-[#626F86]">
                    Sources ({msg.citations.length})
                  </p>
                  <div className="grid gap-2 sm:grid-cols-2">
                    {msg.citations.map((c: CitationResponse, idx: number) => (
                      <div
                        key={`${c.documentId}-${c.chunkIndex}-${idx}`}
                        className="rounded-md border border-[#DFE1E6] bg-white p-2.5 text-xs transition-all duration-200 hover:border-[#B3D4FF] hover:shadow-xs"
                      >
                        <div className="flex items-center justify-between font-medium text-[#0052CC]">
                          <span className="truncate">{c.originalFileName}</span>
                          <span>{c.pageNumber ? `p.${c.pageNumber}` : ''}</span>
                        </div>
                        <p className="mt-1 line-clamp-2 text-[11px] text-[#626F86]">{c.excerpt}</p>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              {msg.role === 'ASSISTANT' && (
                <div className="mt-3 flex items-center gap-2 text-xs text-[#626F86]">
                  <button
                    type="button"
                    onClick={() => feedbackMutation.mutate({ messageId: msg.id, feedback: 1 })}
                    className={`rounded p-1.5 transition-all duration-200 hover:bg-[#E3FCEF] hover:text-[#00875A] ${
                      msg.feedback === 1 ? 'bg-[#E3FCEF] text-[#00875A]' : 'text-[#626F86]'
                    }`}
                    title="Helpful"
                  >
                    <ThumbsUp className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    onClick={() => feedbackMutation.mutate({ messageId: msg.id, feedback: -1 })}
                    className={`rounded p-1.5 transition-all duration-200 hover:bg-[#FFEBE6] hover:text-[#DE350B] ${
                      msg.feedback === -1 ? 'bg-[#FFEBE6] text-[#DE350B]' : 'text-[#626F86]'
                    }`}
                    title="Not helpful"
                  >
                    <ThumbsDown className="h-3.5 w-3.5" />
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>

        <form onSubmit={handleAsk} className="border-t border-[#DFE1E6] bg-[#FAFBFC] p-4">
          {error && <p className="mb-2 text-xs font-medium text-[#DE350B]">{error}</p>}
          <div className="flex gap-2">
            <input
              type="text"
              value={question}
              onChange={(e) => setQuestion(e.target.value)}
              placeholder="Ask a question about onboarding, policies, IT runbooks..."
              className="flex-1 rounded-md border border-[#DFE1E6] bg-white px-3.5 py-2.5 text-sm text-[#172B4D] placeholder:text-[#626F86] focus:border-[#0C66E4] focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20"
            />
            <button
              type="submit"
              disabled={askMutation.isPending || !question.trim()}
              className="jira-btn-primary flex items-center gap-2 rounded-md px-4 py-2.5 text-sm font-semibold"
            >
              <Send className="h-4 w-4" />
              {askMutation.isPending ? 'Thinking...' : 'Ask'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
