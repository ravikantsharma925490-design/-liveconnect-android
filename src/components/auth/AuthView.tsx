import React, { useState } from 'react';
import {
  ShieldCheck,
  Mail,
  Lock,
  User as UserIcon,
  Phone,
  Eye,
  EyeOff,
  CheckCircle2,
  AlertCircle,
  KeyRound,
  ArrowRight,
  Globe
} from 'lucide-react';
import { signInWithPopup } from 'firebase/auth';
import { apiRequest, setStoredToken } from '../../lib/api';
import { firebaseAuth, googleProvider } from '../../lib/firebase';
import { getLanguageEntry } from '../../lib/i18n';
import type { AuthUser, Profile } from '../../lib/types';
import { TermsAgreementModal, LegalModal } from '../legal/LegalViews';
import { LanguageModal } from '../common/LanguageModal';

export function AuthView({
  languageCode = 'en',
  onChangeLanguage,
  onAuthSuccess,
  onNavigateRoute
}: {
  languageCode?: string;
  onChangeLanguage?: (code: string) => void;
  onAuthSuccess: (payload: { token: string; user: AuthUser; profile: Profile | null; needsOnboarding?: boolean }) => void;
  onNavigateRoute: (path: '/terms' | '/privacy') => void;
}) {
  const [mode, setMode] = useState<'login' | 'signup' | 'otp' | 'forgot' | 'two_step'>('login');
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [showPass, setShowPass] = useState(false);

  // Sign up fields
  const [signupEmail, setSignupEmail] = useState('');
  const [signupName, setSignupName] = useState('');
  const [signupUsername, setSignupUsername] = useState('');
  const [usernameStatus, setUsernameStatus] = useState<{ checking?: boolean; available?: boolean; suggestion?: string }>(
    {}
  );
  const [signupPhone, setSignupPhone] = useState('');
  const [signupAge, setSignupAge] = useState('21');
  const [signupCountry, setSignupCountry] = useState('India');
  const [signupPassword, setSignupPassword] = useState('');
  const [otpCode, setOtpCode] = useState('');
  const [otpNotice, setOtpNotice] = useState('');
  const [totpCode, setTotpCode] = useState('');

  // Legal & Language Modals
  const [agreementOpen, setAgreementOpen] = useState(false);
  const [pendingAction, setPendingAction] = useState<'google' | 'signup' | null>(null);
  const [legalModalTab, setLegalModalTab] = useState<'terms' | 'privacy' | null>(null);
  const [langModalOpen, setLangModalOpen] = useState(false);

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');

  const checkUsername = async (raw: string) => {
    const clean = raw.toLowerCase().replace(/[^a-z0-9_]/g, '');
    setSignupUsername(clean);
    if (clean.length < 3) {
      setUsernameStatus({ available: false });
      return;
    }
    setUsernameStatus({ checking: true });
    try {
      const res = await apiRequest<{ available: boolean; suggestion?: string }>('/api/auth/check-username', {
        method: 'POST',
        body: { username: clean }
      });
      setUsernameStatus({ checking: false, available: res.available, suggestion: res.suggestion });
    } catch {
      setUsernameStatus({ checking: false });
    }
  };

  const handleLogin = async (e: React.FormEvent, withTotp?: string) => {
    e.preventDefault();
    setError('');
    setInfo('');
    setBusy(true);
    try {
      const res = await apiRequest<any>('/api/auth/login', {
        method: 'POST',
        body: { identifier, password, totpCode: withTotp || totpCode }
      });
      if (res.requiresTwoStep) {
        setMode('two_step');
        setInfo(res.message || 'Enter your 6-digit 2-Step code.');
        return;
      }
      setStoredToken(res.token);
      onAuthSuccess({ token: res.token, user: res.user, profile: res.profile });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Sign in failed');
    } finally {
      setBusy(false);
    }
  };

  const triggerGoogleLogin = async () => {
    setError('');
    setBusy(true);
    try {
      const cred = await signInWithPopup(firebaseAuth, googleProvider);
      const u = cred.user;
      const synced = await apiRequest<any>('/api/auth/firebase-sync', {
        method: 'POST',
        body: {
          uid: u.uid,
          email: u.email,
          displayName: u.displayName,
          photoURL: u.photoURL,
          provider: 'google'
        }
      });
      setStoredToken(synced.token);
      onAuthSuccess({
        token: synced.token,
        user: synced.user,
        profile: synced.profile,
        needsOnboarding: Boolean(synced.needsOnboarding)
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Google Sign-In failed');
    } finally {
      setBusy(false);
    }
  };

  const requestSignupOtp = async () => {
    setError('');
    setBusy(true);
    try {
      const res = await apiRequest<{ ok: boolean; expiresInMinutes: number; delivery: string; otpPreview?: string }>(
        '/api/auth/signup/request-otp',
        {
          method: 'POST',
          body: {
            email: signupEmail,
            username: signupUsername,
            phoneNumber: signupPhone,
            age: Number(signupAge)
          }
        }
      );
      setMode('otp');
      setOtpNotice(
        res.otpPreview
          ? `6-digit verification code sent (expires in ${res.expiresInMinutes} min). Verification code: ${res.otpPreview}`
          : `We sent a 6-digit verification code to ${signupEmail} (expires in ${res.expiresInMinutes} minutes).`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to send OTP');
    } finally {
      setBusy(false);
    }
  };

  const handleVerifyOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const res = await apiRequest<any>('/api/auth/signup/verify-otp', {
        method: 'POST',
        body: {
          email: signupEmail,
          otpCode,
          password: signupPassword,
          username: signupUsername,
          displayName: signupName || signupUsername,
          phoneNumber: signupPhone,
          age: Number(signupAge),
          country: signupCountry
        }
      });
      setStoredToken(res.token);
      onAuthSuccess({ token: res.token, user: res.user, profile: res.profile });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'OTP verification failed');
    } finally {
      setBusy(false);
    }
  };

  const handleForgot = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const res = await apiRequest<{ message: string }>('/api/auth/forgot-password', {
        method: 'POST',
        body: { email: identifier }
      });
      setInfo(res.message);
      setMode('login');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Reset request failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="relative flex min-h-screen items-center justify-center overflow-hidden bg-[radial-gradient(circle_at_top,#172554_0%,#03050c_58%)] px-4 py-8 text-slate-100">
      <div className="w-full max-w-md rounded-3xl border border-slate-800/90 bg-slate-950/90 p-6 shadow-2xl backdrop-blur-xl sm:p-8">
        <div className="mb-6 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-gradient-to-br from-blue-500 to-indigo-600 text-white shadow-lg shadow-blue-500/25">
              <ShieldCheck size={24} />
            </div>
            <div>
              <h1 className="text-xl font-bold tracking-tight text-white">LiveConnect</h1>
              <p className="text-xs text-slate-400">Private Messaging, Calls &amp; Family Groups</p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setLangModalOpen(true)}
              className="flex items-center gap-1 rounded-full border border-slate-700 bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-slate-200 hover:border-blue-500"
            >
              <Globe size={12} className="text-blue-400" />
              {getLanguageEntry(languageCode).nativeName}
            </button>
            <span className="rounded-full border border-blue-500/30 bg-blue-500/10 px-2.5 py-0.5 text-[11px] font-semibold text-blue-300">
              18+
            </span>
          </div>
        </div>

        {(mode === 'login' || mode === 'signup') && (
          <div className="mb-5 grid grid-cols-2 rounded-xl bg-slate-900 p-1">
            <button
              type="button"
              onClick={() => {
                setMode('login');
                setError('');
              }}
              className={`rounded-lg py-2 text-xs font-semibold transition ${
                mode === 'login' ? 'bg-blue-600 text-white shadow' : 'text-slate-400 hover:text-white'
              }`}
            >
              Sign In
            </button>
            <button
              type="button"
              onClick={() => {
                setMode('signup');
                setError('');
              }}
              className={`rounded-lg py-2 text-xs font-semibold transition ${
                mode === 'signup' ? 'bg-blue-600 text-white shadow' : 'text-slate-400 hover:text-white'
              }`}
            >
              Create Account
            </button>
          </div>
        )}

        {error && (
          <div className="mb-4 flex items-start gap-2 rounded-xl border border-red-500/30 bg-red-950/40 p-3 text-xs text-red-200">
            <AlertCircle size={15} className="mt-0.5 shrink-0 text-red-400" />
            <span>{error}</span>
          </div>
        )}
        {info && (
          <div className="mb-4 flex items-start gap-2 rounded-xl border border-emerald-500/30 bg-emerald-950/40 p-3 text-xs text-emerald-200">
            <CheckCircle2 size={15} className="mt-0.5 shrink-0 text-emerald-400" />
            <span>{info}</span>
          </div>
        )}

        {mode === 'login' && (
          <form onSubmit={(e) => handleLogin(e)} className="space-y-3.5">
            <div>
              <label className="text-xs font-semibold text-slate-300">Email, @username, or Phone</label>
              <div className="relative mt-1">
                <Mail size={16} className="absolute left-3.5 top-3 text-slate-500" />
                <input
                  required
                  value={identifier}
                  onChange={(e) => setIdentifier(e.target.value)}
                  placeholder="you@example.com or @username"
                  className="w-full rounded-xl border border-slate-800 bg-slate-900 py-2.5 pl-10 pr-3.5 text-sm text-white outline-none focus:border-blue-500"
                />
              </div>
            </div>
            <div>
              <div className="flex items-center justify-between">
                <label className="text-xs font-semibold text-slate-300">Password</label>
                <button
                  type="button"
                  onClick={() => setMode('forgot')}
                  className="text-xs font-medium text-blue-400 hover:underline"
                >
                  Forgot password?
                </button>
              </div>
              <div className="relative mt-1">
                <Lock size={16} className="absolute left-3.5 top-3 text-slate-500" />
                <input
                  required
                  type={showPass ? 'text' : 'password'}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="Enter password"
                  className="w-full rounded-xl border border-slate-800 bg-slate-900 py-2.5 pl-10 pr-10 text-sm text-white outline-none focus:border-blue-500"
                />
                <button
                  type="button"
                  onClick={() => setShowPass(!showPass)}
                  aria-label="Toggle password visibility"
                  className="absolute right-3 top-2.5 text-slate-400 hover:text-white"
                >
                  {showPass ? <EyeOff size={16} /> : <Eye size={16} />}
                </button>
              </div>
            </div>

            <button
              type="submit"
              disabled={busy}
              className="flex w-full items-center justify-center gap-2 rounded-xl bg-blue-600 py-2.5 text-sm font-semibold text-white hover:bg-blue-500 disabled:opacity-50"
            >
              {busy ? 'Signing in...' : 'Sign In'} <ArrowRight size={16} />
            </button>

            <div className="relative my-3 flex items-center justify-center">
              <div className="w-full border-t border-slate-800" />
              <span className="bg-slate-950 px-2.5 text-[11px] uppercase text-slate-500">or</span>
            </div>

            <button
              type="button"
              disabled={busy}
              onClick={() => {
                setPendingAction('google');
                setAgreementOpen(true);
              }}
              className="flex w-full items-center justify-center gap-2.5 rounded-xl border border-slate-700 bg-slate-900 py-2.5 text-sm font-semibold text-white hover:bg-slate-800"
            >
              <svg viewBox="0 0 24 24" className="h-4 w-4">
                <path
                  fill="#4285F4"
                  d="M21.35 11.1h-9.17v2.73h6.51c-.33 3.81-3.5 5.44-6.5 5.44C8.36 19.27 5 16.25 5 12c0-4.1 3.2-7.27 7.2-7.27 3.09 0 4.9 1.97 4.9 1.97L19 4.72S16.56 2 12.1 2C6.42 2 2.03 6.8 2.03 12c0 5.05 4.13 10 10.22 10 5.35 0 9.25-3.67 9.25-9.09 0-1.15-.15-1.81-.15-1.81z"
                />
              </svg>
              Continue with Google
            </button>
          </form>
        )}

        {mode === 'signup' && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (Number(signupAge) < 18) {
                setError('You must be 18 or older to join LiveConnect.');
                return;
              }
              setPendingAction('signup');
              setAgreementOpen(true);
            }}
            className="space-y-3"
          >
            <div className="grid grid-cols-2 gap-2.5">
              <div>
                <label className="text-xs font-semibold text-slate-300">Display Name</label>
                <input
                  required
                  value={signupName}
                  onChange={(e) => setSignupName(e.target.value)}
                  placeholder="Alex Mercer"
                  className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white outline-none focus:border-blue-500"
                />
              </div>
              <div>
                <label className="text-xs font-semibold text-slate-300">@username</label>
                <div className="relative mt-1">
                  <UserIcon size={14} className="absolute left-3 top-2.5 text-slate-500" />
                  <input
                    required
                    value={signupUsername}
                    onChange={(e) => checkUsername(e.target.value)}
                    placeholder="alex_m"
                    className="w-full rounded-xl border border-slate-800 bg-slate-900 py-2 pl-8 pr-2 text-sm text-white outline-none focus:border-blue-500"
                  />
                </div>
                {signupUsername.length >= 3 && (
                  <p className={`mt-0.5 text-[11px] ${usernameStatus.available ? 'text-emerald-400' : 'text-amber-400'}`}>
                    {usernameStatus.checking
                      ? 'Checking...'
                      : usernameStatus.available
                        ? 'Available'
                        : `Taken${usernameStatus.suggestion ? ` (try @${usernameStatus.suggestion})` : ''}`}
                  </p>
                )}
              </div>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-300">Email Address</label>
              <input
                required
                type="email"
                value={signupEmail}
                onChange={(e) => setSignupEmail(e.target.value)}
                placeholder="you@example.com"
                className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white outline-none focus:border-blue-500"
              />
            </div>

            <div className="grid grid-cols-3 gap-2.5">
              <div className="col-span-2">
                <label className="text-xs font-semibold text-slate-300">Phone (private)</label>
                <div className="relative mt-1">
                  <Phone size={14} className="absolute left-3 top-2.5 text-slate-500" />
                  <input
                    required
                    value={signupPhone}
                    onChange={(e) => setSignupPhone(e.target.value)}
                    placeholder="+91 9876543210"
                    className="w-full rounded-xl border border-slate-800 bg-slate-900 py-2 pl-8 pr-2 text-sm text-white outline-none focus:border-blue-500"
                  />
                </div>
              </div>
              <div>
                <label className="text-xs font-semibold text-slate-300">Age (18+)</label>
                <input
                  required
                  type="number"
                  min={18}
                  max={120}
                  value={signupAge}
                  onChange={(e) => setSignupAge(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white outline-none focus:border-blue-500"
                />
              </div>
            </div>

            <div className="grid grid-cols-2 gap-2.5">
              <div>
                <label className="text-xs font-semibold text-slate-300">Country</label>
                <input
                  value={signupCountry}
                  onChange={(e) => setSignupCountry(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white outline-none focus:border-blue-500"
                />
              </div>
              <div>
                <label className="text-xs font-semibold text-slate-300">Password (6+ chars)</label>
                <input
                  required
                  minLength={6}
                  type="password"
                  value={signupPassword}
                  onChange={(e) => setSignupPassword(e.target.value)}
                  placeholder="••••••••"
                  className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white outline-none focus:border-blue-500"
                />
              </div>
            </div>

            <button
              type="submit"
              disabled={busy}
              className="w-full rounded-xl bg-blue-600 py-2.5 text-sm font-semibold text-white hover:bg-blue-500 disabled:opacity-50"
            >
              {busy ? 'Preparing OTP...' : 'Continue with 6-Digit Email OTP'}
            </button>
          </form>
        )}

        {mode === 'otp' && (
          <form onSubmit={handleVerifyOtp} className="space-y-4">
            <div>
              <h2 className="text-base font-bold text-white">Verify your email</h2>
              <p className="mt-1 text-xs leading-relaxed text-slate-300">{otpNotice}</p>
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">6-Digit OTP Code</label>
              <input
                required
                maxLength={6}
                value={otpCode}
                onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="123456"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-slate-900 px-4 py-3 text-center font-mono text-xl tracking-[0.4em] text-white outline-none focus:border-blue-500"
              />
            </div>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setMode('signup')}
                className="flex-1 rounded-xl border border-slate-700 bg-slate-900 py-2.5 text-xs font-semibold text-slate-300 hover:bg-slate-800"
              >
                Back
              </button>
              <button
                type="submit"
                disabled={busy || otpCode.length !== 6}
                className="flex-1 rounded-xl bg-emerald-600 py-2.5 text-xs font-semibold text-white hover:bg-emerald-500 disabled:opacity-50"
              >
                {busy ? 'Verifying...' : 'Verify & Create Account'}
              </button>
            </div>
          </form>
        )}

        {mode === 'two_step' && (
          <form onSubmit={(e) => handleLogin(e, totpCode)} className="space-y-4">
            <div className="flex items-center gap-2 text-blue-400">
              <KeyRound size={20} />
              <h2 className="text-base font-bold text-white">2-Step Verification</h2>
            </div>
            <input
              required
              value={totpCode}
              onChange={(e) => setTotpCode(e.target.value)}
              placeholder="6-digit code or XXXX-XXXX backup"
              className="w-full rounded-xl border border-slate-700 bg-slate-900 px-4 py-2.5 text-center font-mono text-base text-white outline-none focus:border-blue-500"
            />
            <button
              type="submit"
              disabled={busy}
              className="w-full rounded-xl bg-blue-600 py-2.5 text-sm font-semibold text-white hover:bg-blue-500"
            >
              Verify Code
            </button>
          </form>
        )}

        {mode === 'forgot' && (
          <form onSubmit={handleForgot} className="space-y-3.5">
            <h2 className="text-base font-bold text-white">Reset Password</h2>
            <input
              required
              type="email"
              value={identifier}
              onChange={(e) => setIdentifier(e.target.value)}
              placeholder="Registered email"
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-blue-500"
            />
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setMode('login')}
                className="flex-1 rounded-xl border border-slate-700 py-2 text-xs font-semibold text-slate-300"
              >
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-xl bg-blue-600 py-2 text-xs font-semibold text-white">
                Send Reset Code
              </button>
            </div>
          </form>
        )}

        <div className="mt-6 flex items-center justify-center gap-4 border-t border-slate-800/80 pt-4 text-xs text-slate-400">
          <button type="button" onClick={() => onNavigateRoute('/terms')} className="hover:text-blue-400">
            Terms of Use
          </button>
          <span>•</span>
          <button type="button" onClick={() => onNavigateRoute('/privacy')} className="hover:text-blue-400">
            Privacy Policy
          </button>
        </div>
      </div>

      <TermsAgreementModal
        open={agreementOpen}
        onClose={() => {
          setAgreementOpen(false);
          setPendingAction(null);
        }}
        onOpenLegal={(tab) => setLegalModalTab(tab)}
        onAgree={() => {
          setAgreementOpen(false);
          if (pendingAction === 'google') triggerGoogleLogin();
          if (pendingAction === 'signup') requestSignupOtp();
          setPendingAction(null);
        }}
      />

      <LegalModal
        open={Boolean(legalModalTab)}
        initialTab={legalModalTab || 'terms'}
        onClose={() => setLegalModalTab(null)}
        onNavigateFull={(p) => {
          setLegalModalTab(null);
          onNavigateRoute(p);
        }}
      />

      <LanguageModal
        open={langModalOpen}
        selectedCode={languageCode}
        onSelect={(code) => onChangeLanguage?.(code)}
        onClose={() => setLangModalOpen(false)}
      />
    </div>
  );
}
