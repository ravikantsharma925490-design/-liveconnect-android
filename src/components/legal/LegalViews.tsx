import React, { useState } from 'react';
import { ShieldCheck, X, FileText, Lock, ArrowLeft, AlertTriangle, Trash2, CheckCircle2, ExternalLink } from 'lucide-react';
import { LEGAL_META, PRIVACY_SECTIONS, TERMS_SECTIONS } from '../../lib/legalData';
import { externalWebUrl } from '../../lib/apiConfig';
import { apiRequest } from '../../lib/api';

export function TermsAgreementModal({
  open,
  onClose,
  onAgree,
  onOpenLegal
}: {
  open: boolean;
  onClose: () => void;
  onAgree: () => void;
  onOpenLegal: (tab: 'terms' | 'privacy') => void;
}) {
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="relative w-full max-w-md rounded-2xl border border-slate-700/70 bg-slate-950 p-6 text-slate-100 shadow-2xl">
        <button
          type="button"
          onClick={onClose}
          aria-label="Close"
          className="absolute right-4 top-4 rounded-lg p-1.5 text-slate-400 hover:bg-slate-800 hover:text-white"
        >
          <X size={18} />
        </button>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-blue-500/15 text-blue-400">
          <ShieldCheck size={26} />
        </div>
        <h3 className="text-xl font-bold text-white">Please read and agree</h3>
        <p className="mt-2 text-sm leading-relaxed text-slate-300">
          Before continuing to {LEGAL_META.appName}, review our{' '}
          <button
            type="button"
            onClick={() => onOpenLegal('terms')}
            className="font-semibold text-blue-400 underline hover:text-blue-300"
          >
            Terms of Use
          </button>{' '}
          and{' '}
          <button
            type="button"
            onClick={() => onOpenLegal('privacy')}
            className="font-semibold text-blue-400 underline hover:text-blue-300"
          >
            Privacy Policy
          </button>
          .
        </p>
        <div className="mt-4 rounded-xl border border-slate-800 bg-slate-900/80 p-3.5 text-xs leading-relaxed text-slate-300">
          By continuing, you confirm you are <strong className="text-white">18 or older</strong>. Your phone number
          and age stay strictly private, and personal data is never sold.
        </div>
        <div className="mt-5 flex gap-2.5">
          <button
            type="button"
            onClick={onClose}
            className="flex-1 rounded-xl border border-slate-700 bg-slate-900 px-4 py-2.5 text-sm font-semibold text-slate-200 hover:bg-slate-800"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={onAgree}
            className="flex-1 rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-blue-500"
          >
            Agree and continue
          </button>
        </div>
      </div>
    </div>
  );
}

export function LegalModal({
  open,
  initialTab = 'terms',
  onClose,
  onNavigateFull
}: {
  open: boolean;
  initialTab?: 'terms' | 'privacy';
  onClose: () => void;
  onNavigateFull?: (path: '/terms' | '/privacy') => void;
}) {
  const [tab, setTab] = useState<'terms' | 'privacy'>(initialTab);
  React.useEffect(() => {
    setTab(initialTab);
  }, [initialTab, open]);

  if (!open) return null;
  const sections = tab === 'terms' ? TERMS_SECTIONS : PRIVACY_SECTIONS;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="flex max-h-[88vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-slate-700/70 bg-slate-950 text-slate-100 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 px-5 py-4">
          <div>
            <h3 className="text-lg font-bold text-white">Legal &amp; Safety</h3>
            <p className="text-xs text-slate-400">
              Last Updated: {LEGAL_META.lastUpdated} · 18+ Platform
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close legal modal"
            className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-800 hover:text-white"
          >
            <X size={18} />
          </button>
        </div>

        <div className="flex gap-2 border-b border-slate-800 bg-slate-900/50 px-5 py-2.5">
          <button
            type="button"
            onClick={() => setTab('terms')}
            className={`rounded-lg px-3.5 py-1.5 text-xs font-semibold ${
              tab === 'terms' ? 'bg-blue-600 text-white' : 'text-slate-300 hover:bg-slate-800'
            }`}
          >
            Terms of Use
          </button>
          <button
            type="button"
            onClick={() => setTab('privacy')}
            className={`rounded-lg px-3.5 py-1.5 text-xs font-semibold ${
              tab === 'privacy' ? 'bg-emerald-600 text-white' : 'text-slate-300 hover:bg-slate-800'
            }`}
          >
            Privacy Policy
          </button>
          {onNavigateFull && (
            <button
              type="button"
              onClick={() => {
                onClose();
                onNavigateFull(tab === 'terms' ? '/terms' : '/privacy');
              }}
              className="ml-auto flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-medium text-blue-400 hover:bg-slate-800"
            >
              Full Page <ExternalLink size={12} />
            </button>
          )}
        </div>

        <div className="lc-scroll space-y-3 overflow-y-auto p-5 text-sm">
          {sections.slice(0, 6).map((sec) => (
            <div key={sec.id} className="rounded-xl border border-slate-800 bg-slate-900/60 p-3.5">
              <div className="font-semibold text-white">
                {sec.number}. {sec.title}
              </div>
              <p className="mt-1 text-xs leading-relaxed text-slate-300">{sec.body}</p>
            </div>
          ))}
          <p className="text-xs text-slate-400">
            Support &amp; legal inquiries: <span className="text-blue-400">{LEGAL_META.supportEmail}</span>
          </p>
        </div>
      </div>
    </div>
  );
}

export function LegalDocumentPage({
  docType,
  onBack,
  onSwitchDoc
}: {
  docType: 'terms' | 'privacy';
  onBack: () => void;
  onSwitchDoc: (next: 'terms' | 'privacy') => void;
}) {
  const sections = docType === 'terms' ? TERMS_SECTIONS : PRIVACY_SECTIONS;

  return (
    <div className="min-h-screen bg-[#03050c] text-slate-100">
      <header className="sticky top-0 z-20 border-b border-slate-800 bg-[#070b18]/95 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-3.5">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={onBack}
              className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-800"
            >
              <ArrowLeft size={14} /> Back to App
            </button>
            <div className="flex items-center gap-2">
              {docType === 'terms' ? <FileText size={18} className="text-blue-400" /> : <Lock size={18} className="text-emerald-400" />}
              <h1 className="text-base font-bold sm:text-lg">
                {docType === 'terms' ? 'LiveConnect Terms of Use' : 'LiveConnect Privacy Policy'}
              </h1>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => onSwitchDoc('terms')}
              className={`rounded-lg px-3 py-1.5 text-xs font-semibold ${
                docType === 'terms' ? 'bg-blue-600 text-white' : 'bg-slate-900 text-slate-300'
              }`}
            >
              Terms (21)
            </button>
            <button
              type="button"
              onClick={() => onSwitchDoc('privacy')}
              className={`rounded-lg px-3 py-1.5 text-xs font-semibold ${
                docType === 'privacy' ? 'bg-emerald-600 text-white' : 'bg-slate-900 text-slate-300'
              }`}
            >
              Privacy (18)
            </button>
          </div>
        </div>
      </header>

      <div className="mx-auto grid max-w-6xl gap-6 px-4 py-6 lg:grid-cols-[260px_1fr]">
        <aside className="hidden lg:block">
          <div className="sticky top-20 rounded-2xl border border-slate-800 bg-slate-900/60 p-4">
            <div className="mb-2 text-xs font-bold uppercase tracking-wider text-slate-400">
              Table of Contents
            </div>
            <nav className="lc-scroll max-h-[70vh] space-y-1 overflow-y-auto text-xs">
              {sections.map((s) => (
                <a
                  key={s.id}
                  href={`#${s.id}`}
                  className="block rounded-lg px-2 py-1 text-slate-300 hover:bg-slate-800 hover:text-white"
                >
                  {s.number}. {s.title}
                </a>
              ))}
            </nav>
          </div>
        </aside>

        <main className="space-y-4">
          <div className="rounded-2xl border border-blue-500/20 bg-blue-950/20 p-4 text-xs text-slate-300">
            Last Updated: <strong className="text-white">{LEGAL_META.lastUpdated}</strong> · Support:{' '}
            <strong className="text-blue-300">{LEGAL_META.supportEmail}</strong> · Canonical:{' '}
            <span className="text-slate-400">{externalWebUrl(docType === 'terms' ? '/terms' : '/privacy')}</span>
          </div>

          {sections.map((s) => (
            <section key={s.id} id={s.id} className="rounded-2xl border border-slate-800 bg-slate-900/65 p-5">
              <h2 className="text-base font-bold text-white">
                {s.number}. {s.title}
              </h2>
              <p className="mt-2 text-sm leading-relaxed text-slate-300">{s.body}</p>
              {s.callout && (
                <div
                  className={`mt-3 rounded-xl border p-3 text-xs ${
                    s.callout.tone === 'danger'
                      ? 'border-red-500/30 bg-red-950/30 text-red-200'
                      : 'border-amber-500/30 bg-amber-950/30 text-amber-200'
                  }`}
                >
                  <div className="font-bold">{s.callout.title}</div>
                  <div className="mt-0.5">{s.callout.text}</div>
                </div>
              )}
            </section>
          ))}
        </main>
      </div>
    </div>
  );
}

export function DeleteAccountPage({
  signedInEmail,
  onBack,
  onAccountDeleted
}: {
  signedInEmail?: string | null;
  onBack: () => void;
  onAccountDeleted: () => void;
}) {
  const [confirmText, setConfirmText] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [done, setDone] = useState(false);

  const handleDelete = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      await apiRequest('/api/auth/account', {
        method: 'DELETE',
        body: { confirmText, password }
      });
      setDone(true);
      onAccountDeleted();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to delete account');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#03050c] p-4 text-slate-100 sm:p-8">
      <div className="mx-auto max-w-xl rounded-2xl border border-slate-800 bg-slate-900/80 p-6 shadow-2xl">
        <button
          type="button"
          onClick={onBack}
          className="mb-4 flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-950 px-3 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-800"
        >
          <ArrowLeft size={14} /> Back to LiveConnect
        </button>

        <div className="flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-red-500/15 text-red-400">
            <Trash2 size={22} />
          </div>
          <div>
            <h1 className="text-xl font-bold text-white">Delete LiveConnect Account</h1>
            <p className="text-xs text-slate-400">Permanent data &amp; profile removal portal</p>
          </div>
        </div>

        {done ? (
          <div className="mt-6 rounded-xl border border-emerald-500/30 bg-emerald-950/30 p-4 text-sm text-emerald-200">
            <div className="flex items-center gap-2 font-bold">
              <CheckCircle2 size={18} /> Account Deleted
            </div>
            <p className="mt-1 text-xs">Your LiveConnect profile, sessions, messages, and tokens have been removed.</p>
          </div>
        ) : signedInEmail ? (
          <form onSubmit={handleDelete} className="mt-5 space-y-4">
            <div className="rounded-xl border border-amber-500/30 bg-amber-950/25 p-3.5 text-xs text-amber-200">
              <div className="flex items-center gap-1.5 font-bold">
                <AlertTriangle size={15} /> Signed in as {signedInEmail}
              </div>
              <p className="mt-1">
                Deleting your account removes your profile, followers, conversations, security keys, and active sessions.
              </p>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-300">Type DELETE to confirm</label>
              <input
                value={confirmText}
                onChange={(e) => setConfirmText(e.target.value)}
                placeholder="DELETE"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-slate-950 px-3.5 py-2.5 text-sm text-white outline-none focus:border-red-500"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-300">
                Current Password (if password-registered)
              </label>
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Optional for Google sign-in accounts"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-slate-950 px-3.5 py-2.5 text-sm text-white outline-none focus:border-red-500"
              />
            </div>
            {error && <p className="text-xs text-red-400">{error}</p>}
            <button
              type="submit"
              disabled={busy || confirmText.trim().toUpperCase() !== 'DELETE'}
              className="w-full rounded-xl bg-red-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-red-500 disabled:opacity-50"
            >
              {busy ? 'Deleting account...' : 'Permanently Delete Account'}
            </button>
          </form>
        ) : (
          <div className="mt-5 space-y-3 rounded-xl border border-slate-800 bg-slate-950 p-4 text-sm text-slate-300">
            <p className="font-semibold text-white">Not currently signed in</p>
            <p className="text-xs leading-relaxed">
              Sign in and open <strong>Settings → Delete Account</strong> for instant automated deletion, or email{' '}
              <span className="text-blue-400">{LEGAL_META.supportEmail}</span> from your registered address for manual
              erasure within 24–48 hours.
            </p>
          </div>
        )}
      </div>
    </div>
  );
}
