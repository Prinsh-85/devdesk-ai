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
      <div className="flex flex-col rounded-xl border border-slate-800 bg-slate-900/70 p-3">
        <button
          type="button"
          onClick={() => setActiveSessionId(null)}
          className="mb-3 flex items-center justify-center gap-2 rounded-lg bg-indigo-600 px-3 py-2 text-xs font-semibold text-white transition hover:bg-indigo-500"
        >
          <MessageSquarePlus className="h-4 w-4" />
          New Conversation
        </button>
        <div className="flex-1 space-y-1 overflow-y-auto">
          {sessions.map((s) => (
            <div
              key={s.id}
              className={`group flex items-center justify-between rounded-lg px-2.5 py-2 text-xs transition ${
                activeSessionId === s.id
                  ? 'bg-indigo-600/20 text-indigo-200'
                  : 'text-slate-300 hover:bg-slate-800'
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
                className="ml-2 hidden text-slate-500 hover:text-rose-400 group-hover:block"
                aria-label="Delete session"
              >
                <Trash2 className="h-3.5 w-3.5" />
              </button>
            </div>
          ))}
          {sessions.length === 0 && (
            <p className="px-2 py-4 text-center text-xs text-slate-500">No chat sessions yet</p>
          )}
        </div>
      </div>

      <div className="flex flex-col rounded-xl border border-slate-800 bg-slate-900/70">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 px-5 py-3">
          <div className="flex items-center gap-2">
            <Bot className="h-5 w-5 text-indigo-400" />
            <h2 className="text-sm font-semibold text-white">DevDesk AI Knowledge Assistant</h2>
          </div>
          <div className="flex items-center gap-2">
            <select
              value={selectedDocId}
              onChange={(e) => setSelectedDocId(e.target.value)}
              className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-200"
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
              className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-200"
            >
              <option value={3}>Top 3</option>
              <option value={5}>Top 5</option>
              <option value={8}>Top 8</option>
            </select>
          </div>
        </div>

        <div className="flex-1 space-y-4 overflow-y-auto p-5">
          {!activeSessionId && (
            <div className="flex h-full flex-col items-center justify-center text-center text-slate-400">
              <Bot className="mb-3 h-10 w-10 text-indigo-400/70" />
              <p className="text-sm font-medium text-slate-200">
                Ask questions grounded strictly in your company&apos;s knowledge base
              </p>
              <p className="mt-1 max-w-md text-xs text-slate-500">
                Retrieval enforces tenant and role access scopes automatically before context reaches Groq LLM.
              </p>
            </div>
          )}

          {loadingDetail && activeSessionId && (
            <p className="text-xs text-slate-400">Loading conversation...</p>
          )}

          {sessionDetail?.messages.map((msg: ChatMessageResponse) => (
            <div
              key={msg.id}
              className={`rounded-xl p-4 ${
                msg.role === 'USER'
                  ? 'ml-auto max-w-2xl bg-indigo-600/20 text-indigo-100 ring-1 ring-indigo-500/30'
                  : 'max-w-3xl border border-slate-800 bg-slate-950/80 text-slate-100'
              }`}
            >
              <div className="mb-1 flex items-center justify-between text-[11px] text-slate-400">
                <span className="font-semibold uppercase tracking-wider">{msg.role}</span>
                {msg.model && <span className="font-mono">{msg.model}</span>}
              </div>
              <p className="whitespace-pre-wrap text-sm leading-relaxed">{msg.content}</p>

              {msg.citations?.length > 0 && (
                <div className="mt-3 space-y-2 border-t border-slate-800 pt-3">
                  <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
                    Sources ({msg.citations.length})
                  </p>
                  <div className="grid gap-2 sm:grid-cols-2">
                    {msg.citations.map((c: CitationResponse, idx: number) => (
                      <div
                        key={`${c.documentId}-${c.chunkIndex}-${idx}`}
                        className="rounded-lg border border-slate-800 bg-slate-900 p-2.5 text-xs"
                      >
                        <div className="flex items-center justify-between font-medium text-indigo-300">
                          <span className="truncate">{c.originalFileName}</span>
                          <span>{c.pageNumber ? `p.${c.pageNumber}` : ''}</span>
                        </div>
                        <p className="mt-1 line-clamp-2 text-[11px] text-slate-400">{c.excerpt}</p>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              {msg.role === 'ASSISTANT' && (
                <div className="mt-3 flex items-center gap-2 text-xs text-slate-400">
                  <button
                    type="button"
                    onClick={() => feedbackMutation.mutate({ messageId: msg.id, feedback: 1 })}
                    className={`rounded p-1 hover:bg-slate-800 ${
                      msg.feedback === 1 ? 'text-emerald-400' : 'text-slate-400'
                    }`}
                    title="Helpful"
                  >
                    <ThumbsUp className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    onClick={() => feedbackMutation.mutate({ messageId: msg.id, feedback: -1 })}
                    className={`rounded p-1 hover:bg-slate-800 ${
                      msg.feedback === -1 ? 'text-rose-400' : 'text-slate-400'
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

        <form onSubmit={handleAsk} className="border-t border-slate-800 p-4">
          {error && <p className="mb-2 text-xs text-rose-400">{error}</p>}
          <div className="flex gap-2">
            <input
              type="text"
              value={question}
              onChange={(e) => setQuestion(e.target.value)}
              placeholder="Ask a question about onboarding, policies, IT runbooks..."
              className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3.5 py-2.5 text-sm text-white focus:border-indigo-500 focus:outline-none"
            />
            <button
              type="submit"
              disabled={askMutation.isPending || !question.trim()}
              className="flex items-center gap-2 rounded-lg bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-indigo-500 disabled:opacity-50"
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
