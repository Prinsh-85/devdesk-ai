import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Building2, KeyRound, UserPlus } from 'lucide-react';
import { useAuth } from '../auth/AuthContext';
import { consumeAuthExpiredNotice, extractApiError } from '../lib/apiClient';

type AuthTab = 'login' | 'tenant' | 'employee';

const INPUT_CLASS =
  'w-full rounded-md border border-[#DFE1E6] bg-[#FAFBFC] px-3 py-2 text-sm text-[#172B4D] placeholder:text-[#626F86]/70 transition focus:border-[#0C66E4] focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#0C66E4]/20';

export const LoginPage: React.FC = () => {
  const [tab, setTab] = useState<AuthTab>('login');
  const [notice, setNotice] = useState<string | null>(() => consumeAuthExpiredNotice());
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  const [companyName, setCompanyName] = useState('');
  const [companySlug, setCompanySlug] = useState('');
  const [adminFullName, setAdminFullName] = useState('');
  const [adminEmail, setAdminEmail] = useState('');
  const [adminPassword, setAdminPassword] = useState('');

  const [tenantSlug, setTenantSlug] = useState('');
  const [fullName, setFullName] = useState('');

  const { login, registerTenant, registerEmployee } = useAuth();
  const navigate = useNavigate();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setNotice(null);
    setError(null);
    setSubmitting(true);
    try {
      if (tab === 'login') {
        await login({ email, password });
      } else if (tab === 'tenant') {
        await registerTenant({
          companyName,
          companySlug,
          adminFullName,
          adminEmail,
          adminPassword,
        });
      } else {
        await registerEmployee({
          tenantSlug,
          fullName,
          email,
          password,
        });
      }
      navigate('/');
    } catch (err) {
      setError(extractApiError(err, 'Authentication failed'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-[#F4F5F7] px-4 py-12">
      <div className="w-full max-w-md rounded-lg border border-[#DFE1E6] bg-white p-7 jira-card">
        <div className="mb-6 text-center">
          <div className="mx-auto mb-3 flex h-11 w-11 items-center justify-center rounded-lg bg-[#0052CC] text-lg font-bold text-white shadow-xs">
            D
          </div>
          <h1 className="text-2xl font-bold tracking-tight text-[#172B4D]">DevDesk AI</h1>
          <p className="mt-1 text-sm text-[#626F86]">
            Multi-Tenant Enterprise Knowledge Base &amp; Support Desk
          </p>
        </div>

        <div className="mb-6 grid grid-cols-3 gap-1 rounded-md border border-[#DFE1E6] bg-[#F4F5F7] p-1">
          <button
            type="button"
            onClick={() => {
              setTab('login');
              setError(null);
            }}
            className={`flex items-center justify-center gap-1.5 rounded py-2 text-xs font-semibold transition-all duration-200 ${
              tab === 'login'
                ? 'bg-[#0052CC] text-white shadow-xs'
                : 'text-[#626F86] hover:bg-[#E9F2FF] hover:text-[#0052CC] active:bg-[#CCE0FF]'
            }`}
          >
            <KeyRound className="h-3.5 w-3.5" /> Sign In
          </button>
          <button
            type="button"
            onClick={() => {
              setTab('tenant');
              setError(null);
            }}
            className={`flex items-center justify-center gap-1.5 rounded py-2 text-xs font-semibold transition-all duration-200 ${
              tab === 'tenant'
                ? 'bg-[#0052CC] text-white shadow-xs'
                : 'text-[#626F86] hover:bg-[#E9F2FF] hover:text-[#0052CC] active:bg-[#CCE0FF]'
            }`}
          >
            <Building2 className="h-3.5 w-3.5" /> New Company
          </button>
          <button
            type="button"
            onClick={() => {
              setTab('employee');
              setError(null);
            }}
            className={`flex items-center justify-center gap-1.5 rounded py-2 text-xs font-semibold transition-all duration-200 ${
              tab === 'employee'
                ? 'bg-[#0052CC] text-white shadow-xs'
                : 'text-[#626F86] hover:bg-[#E9F2FF] hover:text-[#0052CC] active:bg-[#CCE0FF]'
            }`}
          >
            <UserPlus className="h-3.5 w-3.5" /> Join Team
          </button>
        </div>

        {notice && (
          <div className="mb-4 rounded-md border border-[#FFE380] bg-[#FFFAE6] px-3.5 py-2.5 text-xs font-medium text-[#172B4D]">
            {notice}
          </div>
        )}

        {error && (
          <div className="mb-4 rounded-md border border-[#FFBDAD] bg-[#FFEBE6] px-3.5 py-2.5 text-xs font-medium text-[#DE350B]">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          {tab === 'login' && (
            <>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Work Email</label>
                <input
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@company.com"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Password</label>
                <input
                  type="password"
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••"
                  className={INPUT_CLASS}
                />
              </div>
            </>
          )}

          {tab === 'tenant' && (
            <>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Company Name</label>
                <input
                  type="text"
                  required
                  value={companyName}
                  onChange={(e) => setCompanyName(e.target.value)}
                  placeholder="Acme Corporation"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Company Slug</label>
                <input
                  type="text"
                  required
                  value={companySlug}
                  onChange={(e) => setCompanySlug(e.target.value.toLowerCase())}
                  placeholder="acme-corp"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Admin Full Name</label>
                <input
                  type="text"
                  required
                  value={adminFullName}
                  onChange={(e) => setAdminFullName(e.target.value)}
                  placeholder="Jane Doe"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Admin Email</label>
                <input
                  type="email"
                  required
                  value={adminEmail}
                  onChange={(e) => setAdminEmail(e.target.value)}
                  placeholder="admin@acme.com"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Admin Password (8+ chars)</label>
                <input
                  type="password"
                  required
                  minLength={8}
                  value={adminPassword}
                  onChange={(e) => setAdminPassword(e.target.value)}
                  className={INPUT_CLASS}
                />
              </div>
            </>
          )}

          {tab === 'employee' && (
            <>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Company Slug</label>
                <input
                  type="text"
                  required
                  value={tenantSlug}
                  onChange={(e) => setTenantSlug(e.target.value.toLowerCase())}
                  placeholder="acme-corp"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Full Name</label>
                <input
                  type="text"
                  required
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  placeholder="John Smith"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Work Email</label>
                <input
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="john@acme.com"
                  className={INPUT_CLASS}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-[#172B4D]">Password (8+ chars)</label>
                <input
                  type="password"
                  required
                  minLength={8}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className={INPUT_CLASS}
                />
              </div>
            </>
          )}

          <button
            type="submit"
            disabled={submitting}
            className="jira-btn-primary w-full rounded-md py-2.5 text-sm font-semibold"
          >
            {submitting
              ? 'Authenticating...'
              : tab === 'login'
                ? 'Sign In'
                : tab === 'tenant'
                  ? 'Create Company Workspace'
                  : 'Create Employee Account'}
          </button>
        </form>
      </div>
    </div>
  );
};
