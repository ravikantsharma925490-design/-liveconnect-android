import React, { useEffect, useState } from 'react';
import {
  Mail,
  Phone,
  Lock,
  Fingerprint,
  ShieldAlert,
  ShieldCheck,
  Monitor,
  Smartphone,
  Trash2,
  KeyRound,
  Copy,
  Download,
  CheckCircle2,
  AlertCircle,
  Loader2,
  ChevronRight,
  Plus,
  Check,
  X,
  Pencil,
  Eye,
  EyeOff,
  Calendar,
  BadgeCheck,
  UserCheck,
  Shield
} from 'lucide-react';
import QRCode from 'qrcode';
import { startRegistration } from '@simplewebauthn/browser';
import { EmailAuthProvider, linkWithCredential, updatePassword } from 'firebase/auth';
import { apiRequest } from '../../lib/api';
import { firebaseAuth } from '../../lib/firebase';
import { PHONE_COUNTRIES, splitE164PhoneNumber } from '../../lib/profileHelpers';
import {
  persistVaultDocsFromResponse,
  type AlertPreferences,
  type CredentialsVaultDoc,
  type StepUpAction,
  type TwoStepMethod,
  type TwoStepVaultDoc
} from '../../lib/securityVault';
import type { AuthUser, Profile, SelfMeta } from '../../lib/types';
import { ToggleSwitch } from '../common/UiPrimitives';

export interface SecurityAlertItem {
  id: string;
  type?: string;
  title: string;
  detail: string;
  device_label?: string | null;
  city?: string | null;
  created_at: string;
  read_at?: string | null;
}

export interface PasskeyItem {
  id: string;
  name: string;
  created_at: string;
  last_used_at?: string | null;
}

export interface SecurityStateData {
  twoStepEnabled: boolean;
  twoStepMethod: TwoStepMethod | null;
  hasTotpSecret: boolean;
  unusedBackupCodes: number;
  hasRevealableCodes: boolean;
  unreadAlertsCount: number;
  passkeys: PasskeyItem[];
  alerts: SecurityAlertItem[];
  hasPassword: boolean;
  passwordUpdatedAt: string | null;
  linkedProviders: string[];
  createdAt: string | null;
  saveLoginInfo: boolean;
  alertPrefs: AlertPreferences;
}

export interface ActiveSessionItem {
  id: string;
  deviceName: string;
  platform: string;
  ip?: string | null;
  lastActiveAt: string;
  isCurrent: boolean;
}

export type RequestStepUpFn = (
  action: StepUpAction,
  title: string,
  run: (stepUpToken: string) => Promise<void>
) => void;

const METHOD_META: Record<
  TwoStepMethod,
  { label: string; shortLabel: string; desc: string; icon: React.ReactNode }
> = {
  google: {
    label: 'Google Verification',
    shortLabel: 'Google',
    desc: 'Confirm sign-ins using your linked Google account',
    icon: <ShieldCheck size={16} />
  },
  email: {
    label: 'Email Verification OTP',
    shortLabel: 'Email OTP',
    desc: 'Send a 6-digit one-time code to your account email',
    icon: <Mail size={16} />
  },
  password: {
    label: 'Account Password',
    shortLabel: 'Password',
    desc: 'Verify sensitive logins with your secondary account password',
    icon: <Lock size={16} />
  },
  totp: {
    label: 'Authenticator App (TOTP)',
    shortLabel: 'Authenticator',
    desc: 'Time-based 6-digit codes from Google Authenticator or Authy',
    icon: <KeyRound size={16} />
  }
};

// ---------- ACCOUNT INFO ----------
export function AccountInfoSubView({
  user,
  profile,
  selfMeta,
  createdAt,
  linkedProviders,
  onMetaUpdated,
  onNotify
}: {
  user: AuthUser | null;
  profile: Profile | null;
  selfMeta: SelfMeta | null;
  createdAt: string | null;
  linkedProviders: string[];
  onMetaUpdated: (meta: SelfMeta) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const split = splitE164PhoneNumber(selfMeta?.phoneNumber);
  const [email, setEmail] = useState(selfMeta?.email || user?.email || '');
  const [dialCode, setDialCode] = useState(split.dialCode);
  const [localPhone, setLocalPhone] = useState(split.localNumber);
  const [saving, setSaving] = useState(false);
  const [copiedId, setCopiedId] = useState(false);
  const [msg, setMsg] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (selfMeta?.phoneNumber) {
      const parsed = splitE164PhoneNumber(selfMeta.phoneNumber);
      setDialCode(parsed.dialCode);
      setLocalPhone(parsed.localNumber);
    }
    if (selfMeta?.email) setEmail(selfMeta.email);
  }, [selfMeta?.email, selfMeta?.phoneNumber]);

  const copyUid = async () => {
    if (!user?.id) return;
    await navigator.clipboard.writeText(user.id).catch(() => {});
    setCopiedId(true);
    setTimeout(() => setCopiedId(false), 1800);
    onNotify?.('User ID copied', 'info');
  };

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    setMsg('');
    setError('');
    const digits = localPhone.replace(/\D/g, '');
    if (digits.length < 7 || digits.length > 15) {
      setError('Enter a valid phone number (7–15 digits).');
      return;
    }
    setSaving(true);
    try {
      const res = await apiRequest<{ ok: boolean; selfMeta: SelfMeta }>('/api/account/private-details', {
        method: 'PATCH',
        body: { email: email.trim().toLowerCase(), phoneNumber: `${dialCode}${digits}` }
      });
      onMetaUpdated(res.selfMeta);
      setMsg('Account information updated safely.');
      onNotify?.('Account info saved', 'success');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to update account info.');
    } finally {
      setSaving(false);
    }
  };

  const joinedDate = createdAt || user?.created_at || profile?.created_at || null;
  const formattedJoined = joinedDate
    ? new Date(joinedDate).toLocaleDateString(undefined, { year: 'numeric', month: 'long', day: 'numeric' })
    : 'Unavailable';

  const providers = linkedProviders.length > 0 ? linkedProviders : ['email'];

  return (
    <div className="space-y-4">
      {/* Account Summary Overview Card */}
      <div className="space-y-3.5 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-sm font-bold text-neutral-900 dark:text-white">
            <UserCheck size={17} className="text-blue-600" /> Account Identity
          </div>
          <span
            className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-[10px] font-bold ${
              user?.is_verified || profile?.is_verified
                ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                : 'bg-blue-50 text-blue-700 dark:bg-blue-950/60 dark:text-blue-300'
            }`}
          >
            <BadgeCheck size={11} />
            {user?.is_verified || profile?.is_verified ? 'Verified Account' : 'Active Member'}
          </span>
        </div>

        <div className="grid gap-2.5 sm:grid-cols-2">
          <div className="rounded-2xl border border-neutral-100 bg-neutral-50 p-3 dark:border-neutral-800 dark:bg-neutral-950">
            <div className="text-[10px] font-semibold uppercase tracking-wide text-neutral-400">Username / Handle</div>
            <div className="mt-0.5 truncate text-xs font-bold text-neutral-900 dark:text-white">
              @{profile?.username || 'member'}
            </div>
          </div>

          <div className="rounded-2xl border border-neutral-100 bg-neutral-50 p-3 dark:border-neutral-800 dark:bg-neutral-950">
            <div className="flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wide text-neutral-400">
              <Calendar size={10} /> Joined
            </div>
            <div className="mt-0.5 text-xs font-bold text-neutral-900 dark:text-white">{formattedJoined}</div>
          </div>
        </div>

        <div className="flex items-center justify-between gap-2 rounded-2xl border border-neutral-100 bg-neutral-50 px-3 py-2.5 dark:border-neutral-800 dark:bg-neutral-950">
          <div className="min-w-0">
            <div className="text-[10px] font-semibold uppercase tracking-wide text-neutral-400">Account UID</div>
            <div className="truncate font-mono text-[11px] font-semibold text-neutral-800 dark:text-neutral-200">
              {user?.id || '—'}
            </div>
          </div>
          <button
            type="button"
            onClick={() => void copyUid()}
            aria-label="Copy user ID"
            className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl border border-neutral-200 bg-white text-neutral-600 hover:bg-neutral-100 dark:border-neutral-700 dark:bg-neutral-900 dark:text-neutral-300"
          >
            {copiedId ? <Check size={13} className="text-emerald-600" /> : <Copy size={13} />}
          </button>
        </div>

        <div>
          <div className="mb-1.5 text-[10px] font-semibold uppercase tracking-wide text-neutral-400">
            Linked Sign-In Providers
          </div>
          <div className="flex flex-wrap gap-1.5">
            {providers.map((p) => (
              <span
                key={p}
                className="inline-flex items-center gap-1.5 rounded-full border border-neutral-200 bg-neutral-50 px-3 py-1 text-[11px] font-bold capitalize text-neutral-700 dark:border-neutral-700 dark:bg-neutral-950 dark:text-neutral-200"
              >
                {p === 'google' ? <ShieldCheck size={12} className="text-blue-600" /> : <Lock size={12} className="text-indigo-500" />}
                {p === 'password' ? 'Email & Password' : p}
              </span>
            ))}
          </div>
        </div>
      </div>

      {/* Editable Private Email & Phone Form */}
      <form onSubmit={save} className="space-y-4">
        <div className="space-y-4 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
          <div>
            <label className="mb-1 flex items-center gap-1.5 text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              <Mail size={13} className="text-blue-600" /> Email Address
            </label>
            <input
              required
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
          </div>

          <div>
            <label className="mb-1 flex items-center gap-1.5 text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              <Phone size={13} className="text-emerald-600" /> Private Phone Number
            </label>
            <div className="flex gap-2">
              <select
                value={dialCode}
                onChange={(e) => setDialCode(e.target.value)}
                aria-label="Phone dial code"
                className="w-32 shrink-0 rounded-2xl border border-neutral-200 bg-neutral-50 px-2.5 py-2.5 text-xs font-semibold dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              >
                {PHONE_COUNTRIES.map((c) => (
                  <option key={`${c.iso}-${c.dial}`} value={c.dial}>
                    {c.flag} {c.dial} ({c.iso})
                  </option>
                ))}
              </select>
              <input
                required
                type="tel"
                value={localPhone}
                onChange={(e) => setLocalPhone(e.target.value.replace(/\D/g, '').slice(0, 15))}
                placeholder="9876543210"
                className="flex-1 rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
            </div>
            <p className="mt-1.5 text-[11px] text-neutral-500">
              Protected by HMAC uniqueness checks. Only one account may use each phone number.
            </p>
          </div>

          {msg && (
            <div className="flex items-center gap-1.5 rounded-2xl bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-300">
              <CheckCircle2 size={14} /> {msg}
            </div>
          )}
          {error && (
            <div className="flex items-center gap-1.5 rounded-2xl bg-red-50 px-3 py-2 text-xs font-medium text-red-700 dark:bg-red-950/40 dark:text-red-300">
              <AlertCircle size={14} /> {error}
            </div>
          )}

          <button
            type="submit"
            disabled={saving}
            className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-sm font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500 disabled:opacity-60"
          >
            {saving && <Loader2 size={15} className="animate-spin" />}
            Save Account Information
          </button>
        </div>
      </form>
    </div>
  );
}

// ---------- PASSWORD ----------
export function AccountPasswordSubView({
  hasPassword,
  passwordUpdatedAt,
  userEmail,
  initialStepUpToken,
  requestStepUp,
  onPasswordChanged,
  onNotify
}: {
  hasPassword: boolean;
  passwordUpdatedAt: string | null;
  userEmail?: string;
  initialStepUpToken?: string | null;
  requestStepUp: RequestStepUpFn;
  onPasswordChanged: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState('');
  const [error, setError] = useState('');

  const submitWithToken = async (stepUpToken: string) => {
    setBusy(true);
    setError('');
    setMsg('');
    try {
      const res = await apiRequest<{
        ok: boolean;
        hasPassword: boolean;
        passwordUpdatedAt?: string;
        credentialsVault?: CredentialsVaultDoc | null;
      }>('/api/security/change-password', {
        method: 'POST',
        body: { currentPassword, newPassword, stepUpToken }
      });

      // Mirror password to Firebase Auth provider when possible (backend vault remains authoritative).
      try {
        const fbUser = firebaseAuth.currentUser;
        if (fbUser && userEmail) {
          if (!hasPassword) {
            const cred = EmailAuthProvider.credential(userEmail, newPassword);
            await linkWithCredential(fbUser, cred).catch(() => {});
          } else {
            await updatePassword(fbUser, newPassword).catch(() => {});
          }
        }
      } catch {}

      await persistVaultDocsFromResponse(res);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      const okMsg = hasPassword
        ? 'Password updated and synced to your encrypted Cloud Vault.'
        : 'Password set! It will stay saved across redeploys and logouts.';
      setMsg(okMsg);
      onNotify?.(hasPassword ? 'Password updated' : 'Password saved permanently', 'success');
      onPasswordChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to update password.');
    } finally {
      setBusy(false);
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setMsg('');
    setError('');
    if (newPassword.length < 6) {
      setError('New password must be at least 6 characters.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setError('New password and confirmation do not match.');
      return;
    }

    if (!hasPassword) {
      if (initialStepUpToken) {
        void submitWithToken(initialStepUpToken);
      } else {
        // Initial password setup strictly requires Step-Up verification first.
        requestStepUp('set_password', 'Set Account Password', submitWithToken);
      }
    } else {
      if (!currentPassword) {
        setError('Enter your current password to change it.');
        return;
      }
      void submitWithToken('');
    }
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <div className="space-y-4 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-start justify-between gap-2">
          <div>
            <div className="text-sm font-bold text-neutral-900 dark:text-white">
              {hasPassword ? 'Change Account Password' : 'Set Account Password'}
            </div>
            <p className="mt-1 text-xs text-neutral-500 dark:text-neutral-400">
              {hasPassword
                ? 'Choose a strong password with at least 6 characters. Changes are backed up to your encrypted Cloud Vault.'
                : 'Your account currently signs in via Google. Verify your identity once to set a permanent password for email sign-in.'}
            </p>
          </div>
          <span
            className={`shrink-0 rounded-full px-2.5 py-0.5 text-[10px] font-bold ${
              hasPassword
                ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                : 'bg-amber-100 text-amber-700 dark:bg-amber-950/60 dark:text-amber-300'
            }`}
          >
            {hasPassword ? 'Active' : 'Not set'}
          </span>
        </div>

        {passwordUpdatedAt && (
          <div className="rounded-2xl bg-neutral-50 px-3 py-2 text-[11px] text-neutral-500 dark:bg-neutral-950 dark:text-neutral-400">
            Last updated: {new Date(passwordUpdatedAt).toLocaleString()}
          </div>
        )}

        {hasPassword && (
          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              Current Password
            </label>
            <input
              required
              type="password"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
          </div>
        )}

        <div>
          <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
            New Password
          </label>
          <input
            required
            type="password"
            minLength={6}
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
          />
        </div>

        <div>
          <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
            Confirm New Password
          </label>
          <input
            required
            type="password"
            minLength={6}
            value={confirmPassword}
            onChange={(e) => setConfirmPassword(e.target.value)}
            className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
          />
        </div>

        {msg && (
          <div className="flex items-center gap-1.5 rounded-2xl bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-300">
            <CheckCircle2 size={14} /> {msg}
          </div>
        )}
        {error && (
          <div className="flex items-center gap-1.5 rounded-2xl bg-red-50 px-3 py-2 text-xs font-medium text-red-700 dark:bg-red-950/40 dark:text-red-300">
            <AlertCircle size={14} /> {error}
          </div>
        )}

        <button
          type="submit"
          disabled={busy}
          className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-sm font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500 disabled:opacity-60"
        >
          {busy && <Loader2 size={15} className="animate-spin" />}
          {hasPassword ? 'Change Password' : 'Verify & Set Password'}
        </button>
      </div>
    </form>
  );
}

// ---------- PASSKEYS (CREATE, RENAME, REMOVE + CLOUD VAULT) ----------
export function AccountPasskeysSubView({
  passkeys,
  requestStepUp,
  onRefresh,
  onNotify
}: {
  passkeys: PasskeyItem[];
  requestStepUp: RequestStepUpFn;
  onRefresh: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [label, setLabel] = useState('');
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editName, setEditName] = useState('');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState('');
  const [error, setError] = useState('');

  const addPasskey = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanLabel = label.trim() || 'My Passkey';
    setMsg('');
    setError('');
    requestStepUp('passkey_add', 'Register New Passkey', async (stepUpToken) => {
      setBusy(true);
      try {
        const optRes = await apiRequest<{ ok: boolean; challengeId: string; options: any }>(
          '/api/security/passkeys/register/options',
          { method: 'POST' }
        );
        const attResp = await startRegistration({ optionsJSON: optRes.options });
        const regRes = await apiRequest<{
          ok: boolean;
          credentialsVault?: CredentialsVaultDoc | null;
        }>('/api/security/passkeys/register', {
          method: 'POST',
          body: {
            challengeId: optRes.challengeId,
            response: attResp,
            name: cleanLabel,
            stepUpToken
          }
        });
        await persistVaultDocsFromResponse(regRes);
        setLabel('');
        setMsg(`Passkey "${cleanLabel}" registered and backed up to your Cloud Vault.`);
        onNotify?.('Passkey registered', 'success');
        onRefresh();
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Passkey registration cancelled or unavailable.');
      } finally {
        setBusy(false);
      }
    });
  };

  const saveRename = async (pk: PasskeyItem) => {
    const clean = editName.trim();
    if (!clean) return;
    setError('');
    try {
      const res = await apiRequest<{
        ok: boolean;
        credentialsVault?: CredentialsVaultDoc | null;
      }>(`/api/security/passkeys/${pk.id}`, {
        method: 'PATCH',
        body: { name: clean }
      });
      await persistVaultDocsFromResponse(res);
      setEditingId(null);
      setEditName('');
      setMsg(`Renamed passkey to "${clean}".`);
      onNotify?.('Passkey renamed', 'success');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to rename passkey.');
    }
  };

  const removePasskey = (pk: PasskeyItem) => {
    setError('');
    requestStepUp('passkey_remove', `Remove Passkey "${pk.name}"`, async (stepUpToken) => {
      try {
        const res = await apiRequest<{
          ok: boolean;
          credentialsVault?: CredentialsVaultDoc | null;
        }>(`/api/security/passkeys/${pk.id}?stepUpToken=${encodeURIComponent(stepUpToken)}`, {
          method: 'DELETE',
          body: { stepUpToken }
        });
        await persistVaultDocsFromResponse(res, { explicitPasskeyDelete: true });
        setMsg(`Removed "${pk.name}".`);
        onNotify?.('Passkey removed', 'info');
        onRefresh();
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Unable to remove passkey.');
      }
    });
  };

  return (
    <div className="space-y-4">
      <form
        onSubmit={addPasskey}
        className="space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900"
      >
        <div className="flex items-center gap-2 text-sm font-bold text-neutral-900 dark:text-white">
          <Fingerprint size={18} className="text-blue-600" /> Add a Passkey
        </div>
        <p className="text-xs text-neutral-500 dark:text-neutral-400">
          Use your device fingerprint, Face ID, or security key for fast phishing-resistant sign-in. Passkeys sync safely across redeploys.
        </p>
        <div className="flex gap-2">
          <input
            value={label}
            onChange={(e) => setLabel(e.target.value)}
            placeholder="Label (e.g. Pixel 9 Pro, Laptop)"
            className="flex-1 rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
          />
          <button
            type="submit"
            disabled={busy}
            className="inline-flex shrink-0 items-center gap-1.5 rounded-2xl bg-blue-600 px-4 py-2.5 text-xs font-bold text-white hover:bg-blue-500 disabled:opacity-60"
          >
            {busy ? <Loader2 size={14} className="animate-spin" /> : <Plus size={14} />}
            Add Passkey
          </button>
        </div>
        {msg && <p className="text-xs font-medium text-emerald-600 dark:text-emerald-400">{msg}</p>}
        {error && <p className="text-xs font-medium text-red-600 dark:text-red-400">{error}</p>}
      </form>

      <div className="space-y-2.5 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="text-sm font-bold text-neutral-900 dark:text-white">
          Registered Passkeys ({passkeys.length})
        </div>
        {passkeys.length === 0 ? (
          <p className="py-4 text-center text-xs text-neutral-500">No passkeys registered yet.</p>
        ) : (
          passkeys.map((pk) => {
            const isEditing = editingId === pk.id;
            return (
              <div
                key={pk.id}
                className="flex items-center justify-between gap-3 rounded-2xl border border-neutral-200 bg-neutral-50 p-3.5 dark:border-neutral-800 dark:bg-neutral-950"
              >
                <div className="flex min-w-0 flex-1 items-center gap-3">
                  <Fingerprint size={18} className="shrink-0 text-blue-600 dark:text-blue-400" />
                  {isEditing ? (
                    <div className="flex flex-1 items-center gap-1.5">
                      <input
                        autoFocus
                        value={editName}
                        onChange={(e) => setEditName(e.target.value)}
                        maxLength={60}
                        className="w-full rounded-xl border border-blue-400 bg-white px-2.5 py-1.5 text-xs font-semibold text-neutral-900 dark:bg-neutral-900 dark:text-white"
                      />
                      <button
                        type="button"
                        onClick={() => void saveRename(pk)}
                        aria-label="Save passkey name"
                        className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white"
                      >
                        <Check size={14} />
                      </button>
                      <button
                        type="button"
                        onClick={() => setEditingId(null)}
                        aria-label="Cancel rename"
                        className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl border border-neutral-200 text-neutral-500 dark:border-neutral-700"
                      >
                        <X size={14} />
                      </button>
                    </div>
                  ) : (
                    <div className="min-w-0">
                      <div className="truncate text-xs font-bold text-neutral-900 dark:text-white">{pk.name}</div>
                      <div className="text-[11px] text-neutral-500">
                        Added {new Date(pk.created_at).toLocaleDateString()}
                        {pk.last_used_at ? ` • Last used ${new Date(pk.last_used_at).toLocaleDateString()}` : ''}
                      </div>
                    </div>
                  )}
                </div>
                {!isEditing && (
                  <div className="flex shrink-0 items-center gap-1">
                    <button
                      type="button"
                      onClick={() => {
                        setEditingId(pk.id);
                        setEditName(pk.name);
                      }}
                      aria-label={`Rename ${pk.name}`}
                      className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-500 hover:bg-neutral-200/70 dark:hover:bg-neutral-800"
                    >
                      <Pencil size={14} />
                    </button>
                    <button
                      type="button"
                      onClick={() => removePasskey(pk)}
                      aria-label={`Delete ${pk.name}`}
                      className="flex h-9 w-9 items-center justify-center rounded-xl text-red-500 hover:bg-red-50 dark:hover:bg-red-950/30"
                    >
                      <Trash2 size={15} />
                    </button>
                  </div>
                )}
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}

// ---------- SECURITY ALERTS + ALERT PREFERENCES ----------
export function SecurityAlertsSubView({
  alerts,
  alertPrefs,
  onRefresh,
  onNotify
}: {
  alerts: SecurityAlertItem[];
  alertPrefs: AlertPreferences;
  onRefresh: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [selected, setSelected] = useState<SecurityAlertItem | null>(null);
  const unread = alerts.filter((a) => !a.read_at).length;

  const markRead = async (alert: SecurityAlertItem) => {
    setSelected(alert);
    if (!alert.read_at) {
      await apiRequest(`/api/security/alerts/${alert.id}/read`, { method: 'POST' }).catch(() => {});
      onRefresh();
    }
  };

  const markAllRead = async () => {
    await apiRequest('/api/security/alerts/read-all', { method: 'POST' }).catch(() => {});
    onRefresh();
  };

  const updatePref = async (patch: Partial<AlertPreferences>, label: string) => {
    try {
      await apiRequest('/api/security/preferences', {
        method: 'PATCH',
        body: { alertPrefs: { ...alertPrefs, ...patch } }
      });
      onNotify?.(`${label} updated`, 'success');
      onRefresh();
    } catch {
      onNotify?.('Unable to save alert preference', 'error');
    }
  };

  return (
    <div className="space-y-4">
      {/* Alert Preferences */}
      <div className="divide-y divide-neutral-100 rounded-3xl border border-neutral-200 bg-white px-5 py-2 shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between gap-3 py-3">
          <div>
            <div className="text-xs font-bold text-neutral-900 dark:text-white">New device sign-in alerts</div>
            <div className="text-[11px] text-neutral-500">Notify me whenever a new browser or phone logs in</div>
          </div>
          <ToggleSwitch
            checked={alertPrefs.newDeviceAlerts}
            onChange={(v) => void updatePref({ newDeviceAlerts: v }, 'New device alerts')}
            label="New device sign-in alerts"
          />
        </div>
        <div className="flex items-center justify-between gap-3 py-3">
          <div>
            <div className="text-xs font-bold text-neutral-900 dark:text-white">Suspicious login warnings</div>
            <div className="text-[11px] text-neutral-500">Flag unusual sign-in attempts and password changes</div>
          </div>
          <ToggleSwitch
            checked={alertPrefs.suspiciousLoginAlerts}
            onChange={(v) => void updatePref({ suspiciousLoginAlerts: v }, 'Suspicious login alerts')}
            label="Suspicious login warnings"
          />
        </div>
        <div className="flex items-center justify-between gap-3 py-3">
          <div>
            <div className="text-xs font-bold text-neutral-900 dark:text-white">Security email notifications</div>
            <div className="text-[11px] text-neutral-500">Receive email updates for critical account changes</div>
          </div>
          <ToggleSwitch
            checked={alertPrefs.securityEmails}
            onChange={(v) => void updatePref({ securityEmails: v }, 'Security email alerts')}
            label="Security email notifications"
          />
        </div>
      </div>

      {/* Recent Alerts List */}
      <div className="flex items-center justify-between">
        <span className="text-xs font-semibold text-neutral-500 dark:text-neutral-400">
          {unread > 0 ? `${unread} unread alert(s)` : 'All caught up'}
        </span>
        {unread > 0 && (
          <button
            type="button"
            onClick={() => void markAllRead()}
            className="inline-flex items-center gap-1 rounded-xl bg-blue-50 px-3 py-1.5 text-xs font-bold text-blue-600 hover:bg-blue-100 dark:bg-blue-950/60 dark:text-blue-400"
          >
            <Check size={13} /> Mark All Read
          </button>
        )}
      </div>

      {selected && (
        <div className="rounded-3xl border border-blue-200 bg-blue-50/70 p-4 text-xs dark:border-blue-900/50 dark:bg-blue-950/30">
          <div className="flex items-center justify-between">
            <strong className="text-sm font-bold text-neutral-900 dark:text-white">{selected.title}</strong>
            <button type="button" onClick={() => setSelected(null)} className="text-neutral-500 hover:text-neutral-900">
              <X size={15} />
            </button>
          </div>
          <p className="mt-1.5 text-neutral-700 dark:text-neutral-300">{selected.detail}</p>
          <p className="mt-2 text-[11px] text-neutral-500">
            {new Date(selected.created_at).toLocaleString()}
            {selected.device_label ? ` • ${selected.device_label}` : ''}
            {selected.city ? ` • ${selected.city}` : ''}
          </p>
        </div>
      )}

      <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
        {alerts.length === 0 ? (
          <div className="p-8 text-center text-xs text-neutral-500">
            <ShieldCheck size={28} className="mx-auto mb-2 text-emerald-500" />
            No security alerts recorded on your account.
          </div>
        ) : (
          alerts.map((a) => (
            <button
              key={a.id}
              type="button"
              onClick={() => void markRead(a)}
              className="flex w-full items-center justify-between gap-3 px-4 py-3.5 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
            >
              <div className="flex min-w-0 items-start gap-3">
                <span
                  className={`mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full ${
                    a.read_at ? 'bg-neutral-300 dark:bg-neutral-700' : 'bg-blue-600'
                  }`}
                />
                <div className="min-w-0">
                  <div className="truncate text-sm font-bold text-neutral-900 dark:text-white">{a.title}</div>
                  <div className="truncate text-xs text-neutral-500 dark:text-neutral-400">{a.detail}</div>
                  <div className="mt-0.5 text-[10px] text-neutral-400">
                    {new Date(a.created_at).toLocaleString()}
                  </div>
                </div>
              </div>
              <ChevronRight size={15} className="shrink-0 text-neutral-400" />
            </button>
          ))
        )}
      </div>
    </div>
  );
}

// ---------- ACTIVE DEVICES / SESSIONS ----------
export function SecurityDevicesSubView({ onNotify }: { onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void }) {
  const [sessions, setSessions] = useState<ActiveSessionItem[]>([]);
  const [loading, setLoading] = useState(true);

  const load = async () => {
    setLoading(true);
    try {
      const res = await apiRequest<{ sessions: ActiveSessionItem[] }>('/api/security/sessions');
      setSessions(res.sessions || []);
    } catch {}
    setLoading(false);
  };

  useEffect(() => {
    void load();
  }, []);

  const revokeOne = async (id: string) => {
    await apiRequest(`/api/security/sessions/${id}`, { method: 'DELETE' });
    onNotify?.('Device session signed out', 'info');
    void load();
  };

  const revokeOthers = async () => {
    await apiRequest('/api/security/sessions/revoke-others', { method: 'POST' });
    onNotify?.('Signed out all other devices', 'success');
    void load();
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-xs font-semibold text-neutral-500 dark:text-neutral-400">
          {sessions.length} active session(s)
        </span>
        {sessions.length > 1 && (
          <button
            type="button"
            onClick={() => void revokeOthers()}
            className="rounded-xl border border-red-200 bg-red-50 px-3 py-1.5 text-xs font-bold text-red-600 hover:bg-red-100 dark:border-red-900/50 dark:bg-red-950/30 dark:text-red-400"
          >
            Sign Out All Other Devices
          </button>
        )}
      </div>

      <div className="space-y-2.5">
        {loading ? (
          <div className="py-10 text-center text-xs text-neutral-500">
            <Loader2 size={16} className="mx-auto mb-2 animate-spin" /> Loading devices...
          </div>
        ) : sessions.length === 0 ? (
          <div className="rounded-3xl border border-neutral-200 bg-white p-6 text-center text-xs text-neutral-500 dark:border-neutral-800 dark:bg-neutral-900">
            No active session details found.
          </div>
        ) : (
          sessions.map((s) => (
            <div
              key={s.id}
              className="flex items-center justify-between gap-3 rounded-3xl border border-neutral-200 bg-white p-4 shadow-sm dark:border-neutral-800 dark:bg-neutral-900"
            >
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
                  {s.platform === 'android' ? <Smartphone size={18} /> : <Monitor size={18} />}
                </div>
                <div>
                  <div className="flex items-center gap-2 text-sm font-bold text-neutral-900 dark:text-white">
                    <span>{s.deviceName}</span>
                    {s.isCurrent && (
                      <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300">
                        Current
                      </span>
                    )}
                  </div>
                  <div className="text-[11px] text-neutral-500">
                    {s.platform} {s.ip ? `• ${s.ip}` : ''} • Active {new Date(s.lastActiveAt).toLocaleString()}
                  </div>
                </div>
              </div>
              {!s.isCurrent && (
                <button
                  type="button"
                  onClick={() => void revokeOne(s.id)}
                  className="rounded-xl border border-red-200 px-3 py-1.5 text-xs font-semibold text-red-600 hover:bg-red-50 dark:border-red-900/50 dark:text-red-400"
                >
                  Revoke
                </button>
              )}
            </div>
          ))
        )}
      </div>
    </div>
  );
}

// ---------- 2-STEP VERIFICATION (ALL 4 METHODS + CLOUD VAULT) ----------
export function SecurityTwoStepSubView({
  twoStepEnabled,
  twoStepMethod,
  hasTotpSecret,
  hasPassword,
  requestStepUp,
  onRefresh,
  onNotify
}: {
  twoStepEnabled: boolean;
  twoStepMethod: TwoStepMethod | null;
  hasTotpSecret: boolean;
  hasPassword: boolean;
  requestStepUp: RequestStepUpFn;
  onRefresh: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [setupData, setSetupData] = useState<{ secret: string; otpauthUri: string; qrDataUrl: string } | null>(null);
  const [code, setCode] = useState('');
  const [copiedSecret, setCopiedSecret] = useState(false);
  const [busyMethod, setBusyMethod] = useState<string | null>(null);
  const [error, setError] = useState('');
  const [msg, setMsg] = useState('');

  const startTotpSetup = async () => {
    setError('');
    setMsg('');
    setBusyMethod('totp');
    try {
      const res = await apiRequest<{ ok: boolean; secret: string; otpauthUri: string }>(
        '/api/security/two-step/setup',
        { method: 'POST' }
      );
      const qrDataUrl = await QRCode.toDataURL(res.otpauthUri, { width: 220, margin: 1 });
      setSetupData({ secret: res.secret, otpauthUri: res.otpauthUri, qrDataUrl });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to start Authenticator setup.');
    } finally {
      setBusyMethod(null);
    }
  };

  const verifyTotp = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setBusyMethod('totp');
    try {
      const res = await apiRequest<{ ok: boolean; twoStepVault?: TwoStepVaultDoc | null }>(
        '/api/security/two-step/verify',
        { method: 'POST', body: { code: code.trim() } }
      );
      await persistVaultDocsFromResponse(res);
      setSetupData(null);
      setCode('');
      setMsg('Authenticator App (TOTP) 2-Step Verification is ON and saved permanently.');
      onNotify?.('2-Step Verification enabled', 'success');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Invalid 6-digit code');
    } finally {
      setBusyMethod(null);
    }
  };

  const selectMethod = async (method: TwoStepMethod) => {
    setError('');
    setMsg('');
    if (method === 'totp' && !hasTotpSecret) {
      await startTotpSetup();
      return;
    }
    if (method === 'password' && !hasPassword) {
      setError('Set an account password first under Account → Password before selecting password verification.');
      return;
    }
    setBusyMethod(method);
    try {
      const res = await apiRequest<{ ok: boolean; twoStepVault?: TwoStepVaultDoc | null }>(
        '/api/security/two-step/method',
        { method: 'POST', body: { method } }
      );
      await persistVaultDocsFromResponse(res);
      setSetupData(null);
      setMsg(`2-Step Verification is ON using ${METHOD_META[method].label}.`);
      onNotify?.(`2-Step method set to ${METHOD_META[method].shortLabel}`, 'success');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to update 2-Step method.');
    } finally {
      setBusyMethod(null);
    }
  };

  const disableTwoStep = () => {
    setError('');
    setMsg('');
    // Turning OFF strictly requires verified StepUpConfirmModal token.
    requestStepUp('two_step_off', 'Turn Off 2-Step Verification', async (stepUpToken) => {
      setBusyMethod('disable');
      try {
        const res = await apiRequest<{ ok: boolean; twoStepVault?: TwoStepVaultDoc | null }>(
          '/api/security/two-step/disable',
          { method: 'POST', body: { stepUpToken } }
        );
        await persistVaultDocsFromResponse(res, { allowDisable: true });
        setSetupData(null);
        setMsg('2-Step Verification turned off.');
        onNotify?.('2-Step Verification disabled', 'info');
        onRefresh();
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Unable to turn off 2-Step Verification.');
      } finally {
        setBusyMethod(null);
      }
    });
  };

  const handleToggle = (nextOn: boolean) => {
    if (nextOn) {
      void selectMethod(twoStepMethod || 'email');
    } else {
      disableTwoStep();
    }
  };

  const allMethods: TwoStepMethod[] = ['google', 'email', 'password', 'totp'];

  return (
    <div className="space-y-4">
      {/* Status Header Card with Master Toggle */}
      <div className="rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div
              className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl ${
                twoStepEnabled
                  ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                  : 'bg-neutral-100 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300'
              }`}
            >
              <Shield size={20} />
            </div>
            <div>
              <div className="flex items-center gap-2 text-sm font-bold text-neutral-900 dark:text-white">
                <span>2-Step Verification</span>
                <span
                  className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                    twoStepEnabled
                      ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                      : 'bg-neutral-100 text-neutral-500 dark:bg-neutral-800 dark:text-neutral-400'
                  }`}
                >
                  {twoStepEnabled ? 'ON' : 'OFF'}
                </span>
              </div>
              <div className="text-xs text-neutral-500">
                {twoStepEnabled && twoStepMethod
                  ? `Primary: ${METHOD_META[twoStepMethod].label}`
                  : 'Protected permanently in your encrypted Cloud Vault once turned on'}
              </div>
            </div>
          </div>
          <ToggleSwitch
            checked={twoStepEnabled}
            onChange={handleToggle}
            label="Toggle 2-Step Verification"
          />
        </div>
      </div>

      {/* All 4 Primary Methods Selector */}
      <div className="space-y-2.5 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between">
          <div className="text-sm font-bold text-neutral-900 dark:text-white">Verification Methods</div>
          <span className="text-[11px] text-neutral-500">Pick your primary method</span>
        </div>

        <div className="space-y-2">
          {allMethods.map((m) => {
            const meta = METHOD_META[m];
            const isActive = twoStepEnabled && twoStepMethod === m;
            const isBusy = busyMethod === m;
            const needsPasswordSetup = m === 'password' && !hasPassword;
            return (
              <div
                key={m}
                className={`flex items-center justify-between gap-3 rounded-2xl border p-3.5 transition ${
                  isActive
                    ? 'border-blue-600 bg-blue-50/70 dark:border-blue-500 dark:bg-blue-950/40'
                    : 'border-neutral-200 bg-neutral-50/60 dark:border-neutral-800 dark:bg-neutral-950/60'
                }`}
              >
                <div className="flex min-w-0 items-start gap-3">
                  <span
                    className={`mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-xl ${
                      isActive
                        ? 'bg-blue-600 text-white'
                        : 'bg-white text-neutral-600 shadow-sm dark:bg-neutral-900 dark:text-neutral-300'
                    }`}
                  >
                    {meta.icon}
                  </span>
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className="text-xs font-bold text-neutral-900 dark:text-white">{meta.label}</span>
                      {isActive && (
                        <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300">
                          Primary
                        </span>
                      )}
                      {m === 'totp' && hasTotpSecret && !isActive && (
                        <span className="rounded-full bg-blue-100 px-2 py-0.5 text-[10px] font-bold text-blue-700 dark:bg-blue-950/60 dark:text-blue-300">
                          Configured
                        </span>
                      )}
                    </div>
                    <p className="mt-0.5 text-[11px] text-neutral-500 dark:text-neutral-400">
                      {needsPasswordSetup ? 'Set a password in Account → Password to enable this option.' : meta.desc}
                    </p>
                  </div>
                </div>
                <div className="flex shrink-0 items-center gap-1.5">
                  {m === 'totp' && hasTotpSecret && (
                    <button
                      type="button"
                      disabled={isBusy}
                      onClick={() => void startTotpSetup()}
                      className="rounded-xl border border-neutral-200 bg-white px-2.5 py-1.5 text-[11px] font-semibold text-neutral-700 hover:bg-neutral-50 dark:border-neutral-700 dark:bg-neutral-900 dark:text-neutral-300"
                    >
                      New QR
                    </button>
                  )}
                  <button
                    type="button"
                    disabled={isBusy || isActive || needsPasswordSetup}
                    onClick={() => void selectMethod(m)}
                    className={`inline-flex items-center gap-1 rounded-xl px-3 py-1.5 text-[11px] font-bold transition ${
                      isActive
                        ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                        : 'bg-blue-600 text-white hover:bg-blue-500 disabled:opacity-40'
                    }`}
                  >
                    {isBusy && <Loader2 size={11} className="animate-spin" />}
                    {isActive ? 'Active' : m === 'totp' && !hasTotpSecret ? 'Set Up' : 'Use'}
                  </button>
                </div>
              </div>
            );
          })}
        </div>

        {/* Authenticator QR Setup Box */}
        {setupData && (
          <form
            onSubmit={verifyTotp}
            className="mt-3 space-y-3 rounded-2xl border border-blue-200 bg-blue-50/40 p-4 dark:border-blue-900/60 dark:bg-neutral-950"
          >
            <div className="flex items-center justify-between">
              <p className="text-xs font-bold text-neutral-800 dark:text-neutral-200">
                1. Scan this QR code in Google Authenticator, Authy, or 1Password:
              </p>
              <button
                type="button"
                onClick={() => setSetupData(null)}
                aria-label="Cancel QR setup"
                className="text-neutral-400 hover:text-neutral-700"
              >
                <X size={15} />
              </button>
            </div>
            <div className="flex flex-col items-center gap-3">
              <img src={setupData.qrDataUrl} alt="TOTP Setup QR Code" className="h-44 w-44 rounded-2xl bg-white p-2 shadow-sm" />
              <div className="flex items-center gap-2 rounded-xl border border-neutral-200 bg-white px-3 py-1.5 dark:border-neutral-700 dark:bg-neutral-900">
                <span className="font-mono text-xs font-bold text-neutral-800 dark:text-neutral-200">
                  {setupData.secret}
                </span>
                <button
                  type="button"
                  onClick={async () => {
                    await navigator.clipboard.writeText(setupData.secret).catch(() => {});
                    setCopiedSecret(true);
                    setTimeout(() => setCopiedSecret(false), 1800);
                  }}
                  aria-label="Copy manual secret"
                  className="text-blue-600 hover:text-blue-500"
                >
                  {copiedSecret ? <Check size={13} className="text-emerald-600" /> : <Copy size={13} />}
                </button>
              </div>
            </div>
            <p className="text-xs font-bold text-neutral-800 dark:text-neutral-200">
              2. Enter the 6-digit code shown in your app:
            </p>
            <div className="flex gap-2">
              <input
                required
                maxLength={6}
                inputMode="numeric"
                value={code}
                onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="123456"
                className="flex-1 rounded-2xl border border-neutral-200 bg-white px-3.5 py-2.5 text-center font-mono text-base font-bold tracking-widest dark:border-neutral-700 dark:bg-neutral-900 dark:text-white"
              />
              <button
                type="submit"
                disabled={busyMethod === 'totp' || code.length < 6}
                className="rounded-2xl bg-blue-600 px-5 py-2.5 text-xs font-bold text-white hover:bg-blue-500 disabled:opacity-60"
              >
                Verify
              </button>
            </div>
          </form>
        )}

        {msg && (
          <div className="flex items-center gap-1.5 rounded-2xl bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-300">
            <CheckCircle2 size={14} /> {msg}
          </div>
        )}
        {error && (
          <div className="flex items-center gap-1.5 rounded-2xl bg-red-50 px-3 py-2 text-xs font-medium text-red-700 dark:bg-red-950/40 dark:text-red-300">
            <AlertCircle size={14} /> {error}
          </div>
        )}
      </div>
    </div>
  );
}

// ---------- BACKUP CODES (8 RECOVERY CODES, REVEAL AFTER STEP-UP, COPY, DOWNLOAD, REGENERATE) ----------
export function SecurityBackupCodesSubView({
  unusedCount,
  hasRevealableCodes,
  requestStepUp,
  onRefresh,
  onNotify
}: {
  unusedCount: number;
  hasRevealableCodes: boolean;
  requestStepUp: RequestStepUpFn;
  onRefresh: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [codes, setCodes] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const revealCodes = () => {
    setError('');
    requestStepUp('backup_codes_reveal', 'Reveal Backup Codes', async (stepUpToken) => {
      setBusy(true);
      try {
        const res = await apiRequest<{ ok: boolean; codes: string[] }>('/api/security/backup-codes/reveal', {
          method: 'POST',
          body: { stepUpToken }
        });
        setCodes(res.codes || []);
        onNotify?.('Backup codes unlocked', 'success');
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Unable to reveal backup codes.');
      } finally {
        setBusy(false);
      }
    });
  };

  const generate = () => {
    setError('');
    const runGenerate = async (stepUpToken: string) => {
      setBusy(true);
      try {
        const res = await apiRequest<{
          ok: boolean;
          codes: string[];
          twoStepVault?: TwoStepVaultDoc | null;
        }>('/api/security/backup-codes/generate', {
          method: 'POST',
          body: { stepUpToken }
        });
        await persistVaultDocsFromResponse(res);
        setCodes(res.codes || []);
        onRefresh();
        onNotify?.('Generated 8 new backup codes', 'success');
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Unable to generate backup codes.');
      } finally {
        setBusy(false);
      }
    };

    if (unusedCount > 0) {
      requestStepUp('backup_codes_regen', 'Regenerate 8 Backup Codes', runGenerate);
    } else {
      void runGenerate('');
    }
  };

  const copyAll = async () => {
    if (!codes.length) return;
    await navigator.clipboard.writeText(codes.join('\n')).catch(() => {});
    onNotify?.('Backup codes copied to clipboard', 'info');
  };

  const downloadAll = () => {
    if (!codes.length) return;
    const blob = new Blob(
      [`LiveConnect 2-Step Backup Recovery Codes\nGenerated: ${new Date().toISOString()}\n\n${codes.join('\n')}\n`],
      { type: 'text/plain' }
    );
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'liveconnect-backup-codes.txt';
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="space-y-4">
      <div className="rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-start justify-between gap-2">
          <div>
            <div className="text-sm font-bold text-neutral-900 dark:text-white">Recovery Backup Codes</div>
            <div className="mt-1 text-xs text-neutral-500">
              Each one-time code lets you sign in if you lose access to your primary 2-Step method. Stored encrypted in your Cloud Vault.
            </div>
          </div>
          <span className="shrink-0 rounded-full bg-blue-50 px-3 py-1 text-xs font-bold text-blue-700 dark:bg-blue-950/60 dark:text-blue-300">
            {unusedCount} / 8 left
          </span>
        </div>

        <div className="mt-4 flex flex-wrap gap-2">
          {unusedCount > 0 && hasRevealableCodes && codes.length === 0 && (
            <button
              type="button"
              onClick={revealCodes}
              disabled={busy}
              className="flex flex-1 items-center justify-center gap-2 rounded-2xl border border-blue-200 bg-blue-50 py-3 text-xs font-bold text-blue-700 hover:bg-blue-100 disabled:opacity-60 dark:border-blue-900/50 dark:bg-blue-950/40 dark:text-blue-300"
            >
              {busy ? <Loader2 size={14} className="animate-spin" /> : <Eye size={14} />}
              Reveal Codes
            </button>
          )}
          {codes.length > 0 && (
            <button
              type="button"
              onClick={() => setCodes([])}
              className="flex flex-1 items-center justify-center gap-2 rounded-2xl border border-neutral-200 bg-neutral-50 py-3 text-xs font-bold text-neutral-700 hover:bg-neutral-100 dark:border-neutral-700 dark:bg-neutral-950 dark:text-neutral-200"
            >
              <EyeOff size={14} /> Hide Codes
            </button>
          )}
          <button
            type="button"
            onClick={generate}
            disabled={busy}
            className="flex flex-1 items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-xs font-bold text-white shadow-sm hover:bg-blue-500 disabled:opacity-60"
          >
            {busy ? <Loader2 size={14} className="animate-spin" /> : <ShieldAlert size={14} />}
            {unusedCount > 0 ? 'Regenerate Codes' : 'Generate 8 Codes'}
          </button>
        </div>

        {error && (
          <div className="mt-3 flex items-center gap-1.5 rounded-2xl bg-red-50 px-3 py-2 text-xs font-medium text-red-700 dark:bg-red-950/40 dark:text-red-300">
            <AlertCircle size={14} /> {error}
          </div>
        )}

        {codes.length > 0 && (
          <div className="mt-4 space-y-3 rounded-2xl border border-amber-200 bg-amber-50/70 p-4 dark:border-amber-900/50 dark:bg-amber-950/25">
            <p className="text-xs font-semibold text-amber-800 dark:text-amber-200">
              Keep these recovery codes private. Each code works once.
            </p>
            <div className="grid grid-cols-2 gap-2 font-mono text-sm font-bold text-neutral-900 dark:text-white">
              {codes.map((c) => (
                <div
                  key={c}
                  className="rounded-xl border border-neutral-200 bg-white px-3 py-2 text-center dark:border-neutral-700 dark:bg-neutral-950"
                >
                  {c}
                </div>
              ))}
            </div>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => void copyAll()}
                className="flex flex-1 items-center justify-center gap-1.5 rounded-xl border border-neutral-300 bg-white py-2 text-xs font-bold text-neutral-800 dark:border-neutral-700 dark:bg-neutral-900 dark:text-neutral-200"
              >
                <Copy size={13} /> Copy All
              </button>
              <button
                type="button"
                onClick={downloadAll}
                className="flex flex-1 items-center justify-center gap-1.5 rounded-xl border border-neutral-300 bg-white py-2 text-xs font-bold text-neutral-800 dark:border-neutral-700 dark:bg-neutral-900 dark:text-neutral-200"
              >
                <Download size={13} /> Download .txt
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
