import React, { useEffect, useRef, useState } from 'react';
import {
  ShieldCheck,
  Lock,
  Mail,
  Link2,
  X,
  AlertCircle,
  CheckCircle2,
  Loader2,
  KeyRound,
  RefreshCw
} from 'lucide-react';
import { signInWithPopup, signOut } from 'firebase/auth';
import { apiRequest } from '../../lib/api';
import { getIsolatedStepUpAuth, googleProvider } from '../../lib/firebase';
import type { StepUpAction } from '../../lib/securityVault';

type VerifyTab = 'google' | 'password' | 'email_otp' | 'email_link';

export function StepUpConfirmModal({
  open,
  action,
  actionTitle,
  hasPassword,
  userEmail,
  onCancel,
  onVerified
}: {
  open: boolean;
  action: StepUpAction;
  actionTitle: string;
  hasPassword: boolean;
  userEmail?: string;
  onCancel: () => void;
  onVerified: (stepUpToken: string, method: string) => void;
}) {
  const defaultTab: VerifyTab = hasPassword ? 'password' : 'google';
  const [tab, setTab] = useState<VerifyTab>(defaultTab);
  const [password, setPassword] = useState('');
  const [otpCode, setOtpCode] = useState('');
  const [otpSent, setOtpSent] = useState(false);
  const [otpCooldown, setOtpCooldown] = useState(0);
  const [limitAutoSwitched, setLimitAutoSwitched] = useState(false);
  const [linkChallengeId, setLinkChallengeId] = useState('');
  const [linkSent, setLinkSent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');
  const pollRef = useRef<number | null>(null);

  const stopPolling = () => {
    if (pollRef.current) {
      window.clearInterval(pollRef.current);
      pollRef.current = null;
    }
  };

  useEffect(() => {
    if (otpCooldown <= 0) return;
    const t = window.setTimeout(() => setOtpCooldown((c) => Math.max(0, c - 1)), 1000);
    return () => window.clearTimeout(t);
  }, [otpCooldown]);

  useEffect(() => {
    if (open) {
      setTab(hasPassword ? 'password' : 'google');
      setPassword('');
      setOtpCode('');
      setOtpSent(false);
      setOtpCooldown(0);
      setLimitAutoSwitched(false);
      setLinkChallengeId('');
      setLinkSent(false);
      setBusy(false);
      setError('');
      setInfo('');

      // Check daily OTP status so exhausted quota seamlessly prefers verification_link
      apiRequest<{ mode?: string; limitReached?: boolean }>('/api/auth/signup/verification-status')
        .then((res) => {
          if (res.mode === 'verification_link') {
            setLimitAutoSwitched(true);
            if (!hasPassword) setTab('email_link');
          }
        })
        .catch(() => {});
    } else {
      stopPolling();
    }
    return () => stopPolling();
  }, [open, hasPassword]);

  // Automatic polling for Email Verification Link confirmation
  useEffect(() => {
    if (!open || !linkChallengeId || !linkSent) return;
    stopPolling();
    pollRef.current = window.setInterval(async () => {
      try {
        const res = await apiRequest<{
          ok: boolean;
          status: string;
          stepUpToken?: string;
        }>(`/api/security/step-up/email-link/status?challengeId=${encodeURIComponent(linkChallengeId)}`);
        if (res.status === 'verified' && res.stepUpToken) {
          stopPolling();
          onVerified(res.stepUpToken, 'email_link');
        } else if (res.status === 'expired') {
          stopPolling();
          setLinkSent(false);
          setError('Verification link expired. Please send a new link.');
        }
      } catch {
        // Keep polling gently on transient network blips
      }
    }, 2500);
    return () => stopPolling();
  }, [open, linkChallengeId, linkSent, onVerified]);

  if (!open) return null;

  const verifyWithPassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const res = await apiRequest<{ ok: boolean; stepUpToken: string }>('/api/security/step-up', {
        method: 'POST',
        body: { action, password }
      });
      if (!res.stepUpToken) throw new Error('Verification token missing.');
      onVerified(res.stepUpToken, 'password');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Incorrect password.');
    } finally {
      setBusy(false);
    }
  };

  const verifyWithGoogle = async () => {
    setError('');
    setInfo('');
    setBusy(true);
    const stepUpAuth = getIsolatedStepUpAuth();
    try {
      const result = await signInWithPopup(stepUpAuth, googleProvider);
      const idToken = await result.user.getIdToken(true);
      const res = await apiRequest<{ ok: boolean; stepUpToken: string }>('/api/security/step-up/google', {
        method: 'POST',
        body: {
          action,
          email: result.user.email || userEmail || '',
          uid: result.user.uid,
          idToken
        }
      });
      await signOut(stepUpAuth).catch(() => {});
      if (!res.stepUpToken) throw new Error('Google verification failed.');
      onVerified(res.stepUpToken, 'google');
    } catch (err: any) {
      await signOut(stepUpAuth).catch(() => {});
      const code = err?.code || '';
      if (code === 'auth/popup-closed-by-user' || code === 'auth/cancelled-popup-request') {
        setError('Google verification cancelled. You can also verify via Email OTP or Link.');
      } else {
        setError(err instanceof Error ? err.message : 'Google re-authentication failed.');
      }
    } finally {
      setBusy(false);
    }
  };

  const sendEmailOtp = async () => {
    if (otpCooldown > 0) return;
    setError('');
    setInfo('');
    setBusy(true);
    try {
      const res = await apiRequest<{
        ok: boolean;
        mode?: 'otp' | 'verification_link';
        challengeId?: string;
        linkChallengeId?: string;
        reason?: string;
        message?: string;
      }>('/api/auth/step-up/send-otp', {
        method: 'POST',
        body: { action }
      });
      if (res.mode === 'verification_link') {
        setLimitAutoSwitched(true);
        const cid = res.linkChallengeId || res.challengeId || '';
        if (cid) {
          setLinkChallengeId(cid);
          setLinkSent(true);
        }
        setTab('email_link');
        setInfo(
          res.message ||
            'Daily OTP email limit reached — switched automatically to Email Verification Link.'
        );
        return;
      }
      setOtpSent(true);
      setOtpCooldown(60);
      setInfo(res.message || `6-digit verification code sent to ${userEmail || 'your email'}.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not send email code.');
    } finally {
      setBusy(false);
    }
  };

  const verifyEmailOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const res = await apiRequest<{ ok: boolean; stepUpToken: string }>('/api/security/step-up/email-otp/verify', {
        method: 'POST',
        body: { action, code: otpCode.trim() }
      });
      if (!res.stepUpToken) throw new Error('Verification failed.');
      onVerified(res.stepUpToken, 'email_otp');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Invalid or expired 6-digit code.');
    } finally {
      setBusy(false);
    }
  };

  const sendEmailLink = async () => {
    setError('');
    setInfo('');
    setBusy(true);
    try {
      const res = await apiRequest<{
        ok: boolean;
        challengeId: string;
        linkChallengeId?: string;
        message?: string;
      }>('/api/security/step-up/email-link', {
        method: 'POST',
        body: { action }
      });
      setLinkChallengeId(res.linkChallengeId || res.challengeId);
      setLinkSent(true);
      setInfo(res.message || 'Verification link sent. Click it in your email — this screen will unlock automatically.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not send verification link.');
    } finally {
      setBusy(false);
    }
  };

  const tabs: Array<{ id: VerifyTab; label: string; icon: React.ReactNode }> = [
    ...(hasPassword ? [{ id: 'password' as VerifyTab, label: 'Password', icon: <Lock size={13} /> }] : []),
    { id: 'google', label: 'Google', icon: <KeyRound size={13} /> },
    { id: 'email_otp', label: 'Email OTP', icon: <Mail size={13} /> },
    { id: 'email_link', label: 'Email Link', icon: <Link2 size={13} /> }
  ];

  return (
    <div className="fixed inset-0 z-[95] flex items-center justify-center bg-black/65 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md space-y-4 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        {/* Header */}
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
              <ShieldCheck size={20} />
            </span>
            <div>
              <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Verify It&apos;s You</h3>
              <p className="text-[11px] text-neutral-500 dark:text-neutral-400">
                Required before <strong className="text-neutral-700 dark:text-neutral-200">{actionTitle}</strong>
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onCancel}
            aria-label="Cancel verification"
            className="flex h-8 w-8 items-center justify-center rounded-xl text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={16} />
          </button>
        </div>

        {/* Method Tabs */}
        <div className="grid grid-cols-2 gap-1.5 rounded-2xl bg-neutral-100 p-1 sm:grid-cols-4 dark:bg-neutral-950">
          {tabs.map((t) => {
            const active = tab === t.id;
            return (
              <button
                key={t.id}
                type="button"
                onClick={() => {
                  setTab(t.id);
                  setError('');
                  setInfo('');
                }}
                className={`flex items-center justify-center gap-1 rounded-xl px-2 py-2 text-[11px] font-bold transition ${
                  active
                    ? 'bg-white text-blue-600 shadow-sm dark:bg-neutral-800 dark:text-blue-400'
                    : 'text-neutral-500 hover:text-neutral-800 dark:hover:text-neutral-200'
                }`}
              >
                {t.icon}
                <span className="truncate">{t.label}</span>
              </button>
            );
          })}
        </div>

        {/* Password Tab */}
        {tab === 'password' && (
          <form onSubmit={verifyWithPassword} className="space-y-3">
            <p className="text-xs text-neutral-600 dark:text-neutral-400">
              Enter your current LiveConnect password to unlock this sensitive security action.
            </p>
            <div className="relative">
              <Lock size={14} className="absolute left-3.5 top-1/2 -translate-y-1/2 text-neutral-400" />
              <input
                required
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Current password"
                className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 py-2.5 pl-9 pr-3 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
            </div>
            <button
              type="submit"
              disabled={busy || !password}
              className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-2.5 text-xs font-bold text-white shadow-sm hover:bg-blue-500 disabled:opacity-60"
            >
              {busy ? <Loader2 size={14} className="animate-spin" /> : <ShieldCheck size={14} />}
              Confirm Password
            </button>
          </form>
        )}

        {/* Google Tab (Isolated Auth Instance) */}
        {tab === 'google' && (
          <div className="space-y-3">
            <p className="text-xs leading-relaxed text-neutral-600 dark:text-neutral-400">
              Re-authenticate with your Google account{userEmail ? ` (${userEmail})` : ''}. Runs in an isolated window so your active session stays completely undisturbed.
            </p>
            <button
              type="button"
              disabled={busy}
              onClick={() => void verifyWithGoogle()}
              className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-xs font-bold text-white shadow-sm shadow-blue-500/20 hover:bg-blue-500 disabled:opacity-60"
            >
              {busy ? <Loader2 size={14} className="animate-spin" /> : <ShieldCheck size={14} />}
              Continue with Google Re-Auth
            </button>
            <button
              type="button"
              onClick={() => setTab('email_otp')}
              className="w-full text-center text-[11px] font-semibold text-blue-600 hover:underline dark:text-blue-400"
            >
              Popup blocked? Use Email OTP or Link instead
            </button>
          </div>
        )}

        {/* Email OTP Tab */}
        {tab === 'email_otp' && (
          <div className="space-y-3">
            <p className="text-xs text-neutral-600 dark:text-neutral-400">
              We&apos;ll send a one-time 6-digit verification code to{' '}
              <strong className="text-neutral-900 dark:text-white">{userEmail || 'your account email'}</strong>.
            </p>
            {!otpSent ? (
              <button
                type="button"
                disabled={busy}
                onClick={() => void sendEmailOtp()}
                className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-2.5 text-xs font-bold text-white hover:bg-blue-500 disabled:opacity-60"
              >
                {busy ? <Loader2 size={14} className="animate-spin" /> : <Mail size={14} />}
                Send 6-Digit Email Code
              </button>
            ) : (
              <form onSubmit={verifyEmailOtp} className="space-y-3">
                <input
                  required
                  maxLength={6}
                  inputMode="numeric"
                  value={otpCode}
                  onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                  placeholder="Enter 6-digit code"
                  className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-center font-mono text-lg font-bold tracking-[0.35em] text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
                />
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={busy || otpCooldown > 0}
                    onClick={() => void sendEmailOtp()}
                    className="flex items-center justify-center gap-1 rounded-2xl border border-neutral-200 px-3.5 py-2.5 text-xs font-semibold text-neutral-700 hover:bg-neutral-50 disabled:opacity-50 dark:border-neutral-700 dark:text-neutral-300"
                  >
                    <RefreshCw size={12} /> {otpCooldown > 0 ? `${otpCooldown}s` : 'Resend'}
                  </button>
                  <button
                    type="submit"
                    disabled={busy || otpCode.length < 6}
                    className="flex flex-1 items-center justify-center gap-2 rounded-2xl bg-blue-600 py-2.5 text-xs font-bold text-white hover:bg-blue-500 disabled:opacity-60"
                  >
                    {busy ? <Loader2 size={14} className="animate-spin" /> : <CheckCircle2 size={14} />}
                    Verify Code
                  </button>
                </div>
              </form>
            )}
          </div>
        )}

        {/* Email Verification Link Fallback Tab */}
        {tab === 'email_link' && (
          <div className="space-y-3">
            {limitAutoSwitched && (
              <div className="rounded-2xl border border-amber-200 bg-amber-50 px-3 py-2 text-[11px] font-medium text-amber-800 dark:border-amber-900/50 dark:bg-amber-950/30 dark:text-amber-200">
                Daily OTP limit reached — switched automatically to Email Verification Link.
              </div>
            )}
            <p className="text-xs leading-relaxed text-neutral-600 dark:text-neutral-400">
              We&apos;ll send a one-tap confirmation link to{' '}
              <strong className="text-neutral-900 dark:text-white">{userEmail || 'your email'}</strong>. Once clicked, this dialog automatically unlocks.
            </p>
            {!linkSent ? (
              <button
                type="button"
                disabled={busy}
                onClick={() => void sendEmailLink()}
                className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-2.5 text-xs font-bold text-white hover:bg-blue-500 disabled:opacity-60"
              >
                {busy ? <Loader2 size={14} className="animate-spin" /> : <Link2 size={14} />}
                Send Verification Link
              </button>
            ) : (
              <div className="space-y-2.5 rounded-2xl border border-blue-200 bg-blue-50/70 p-3.5 dark:border-blue-900/50 dark:bg-blue-950/30">
                <div className="flex items-center gap-2 text-xs font-bold text-blue-700 dark:text-blue-300">
                  <Loader2 size={14} className="animate-spin" /> Waiting for you to click the email link...
                </div>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void sendEmailLink()}
                  className="block text-[11px] font-semibold text-neutral-600 hover:underline dark:text-neutral-300"
                >
                  Didn&apos;t receive it? Send again
                </button>
              </div>
            )}
          </div>
        )}

        {info && (
          <div className="flex items-start gap-1.5 rounded-2xl bg-emerald-50 px-3 py-2 text-[11px] font-medium text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-300">
            <CheckCircle2 size={13} className="mt-0.5 shrink-0" /> <span>{info}</span>
          </div>
        )}
        {error && (
          <div className="flex items-start gap-1.5 rounded-2xl bg-red-50 px-3 py-2 text-[11px] font-medium text-red-700 dark:bg-red-950/40 dark:text-red-300">
            <AlertCircle size={13} className="mt-0.5 shrink-0" /> <span>{error}</span>
          </div>
        )}

        <button
          type="button"
          onClick={onCancel}
          className="w-full rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 hover:bg-neutral-50 dark:border-neutral-700 dark:text-neutral-300 dark:hover:bg-neutral-800"
        >
          Cancel
        </button>
      </div>
    </div>
  );
}
