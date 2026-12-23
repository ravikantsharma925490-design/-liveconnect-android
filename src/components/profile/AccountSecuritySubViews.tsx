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
  X
} from 'lucide-react';
import QRCode from 'qrcode';
import { startRegistration } from '@simplewebauthn/browser';
import { apiRequest } from '../../lib/api';
import { PHONE_COUNTRIES, splitE164PhoneNumber } from '../../lib/profileHelpers';
import type { AuthUser, SelfMeta } from '../../lib/types';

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
  twoStepMethod: string | null;
  unusedBackupCodes: number;
  unreadAlertsCount: number;
  passkeys: PasskeyItem[];
  alerts: SecurityAlertItem[];
  hasPassword: boolean;
}

export interface ActiveSessionItem {
  id: string;
  deviceName: string;
  platform: string;
  ip?: string | null;
  lastActiveAt: string;
  isCurrent: boolean;
}

export function LightDarkStepUpModal({
  open,
  hasPassword,
  actionTitle,
  onCancel,
  onVerified
}: {
  open: boolean;
  hasPassword: boolean;
  actionTitle: string;
  onCancel: () => void;
  onVerified: () => void;
}) {
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  if (!open) return null;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      await apiRequest('/api/security/step-up', {
        method: 'POST',
        body: { password: hasPassword ? password : '' }
      });
      setPassword('');
      onVerified();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Verification failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[90] flex items-center justify-center bg-black/65 p-4 backdrop-blur-sm">
      <form
        onSubmit={submit}
        className="w-full max-w-sm space-y-4 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900"
      >
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 text-blue-600 dark:text-blue-400">
            <ShieldCheck size={20} />
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Confirm Your Identity</h3>
          </div>
          <button
            type="button"
            onClick={onCancel}
            aria-label="Cancel verification"
            className="rounded-xl p-1 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={16} />
          </button>
        </div>

        <p className="text-xs leading-relaxed text-neutral-600 dark:text-neutral-400">
          {hasPassword ? (
            <>
              Re-enter your current password before continuing to{' '}
              <strong className="text-neutral-900 dark:text-white">{actionTitle}</strong>.
            </>
          ) : (
            <>
              Confirm your active Google/OAuth session before continuing to{' '}
              <strong className="text-neutral-900 dark:text-white">{actionTitle}</strong>.
            </>
          )}
        </p>

        {hasPassword && (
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
        )}

        {error && (
          <div className="flex items-center gap-1.5 text-xs font-medium text-red-600 dark:text-red-400">
            <AlertCircle size={13} /> {error}
          </div>
        )}

        <div className="flex gap-2">
          <button
            type="button"
            onClick={onCancel}
            className="flex-1 rounded-2xl border border-neutral-200 py-2.5 text-xs font-semibold text-neutral-700 hover:bg-neutral-50 dark:border-neutral-700 dark:text-neutral-300 dark:hover:bg-neutral-800"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={busy}
            className="flex-1 rounded-2xl bg-blue-600 py-2.5 text-xs font-bold text-white shadow-sm hover:bg-blue-500 disabled:opacity-60"
          >
            {busy ? 'Checking...' : 'Confirm & Continue'}
          </button>
        </div>
      </form>
    </div>
  );
}

// ---------- ACCOUNT INFO ----------
export function AccountInfoSubView({
  user,
  selfMeta,
  onMetaUpdated,
  onNotify
}: {
  user: AuthUser | null;
  selfMeta: SelfMeta | null;
  onMetaUpdated: (meta: SelfMeta) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const split = splitE164PhoneNumber(selfMeta?.phoneNumber);
  const [email, setEmail] = useState(selfMeta?.email || user?.email || '');
  const [dialCode, setDialCode] = useState(split.dialCode);
  const [localPhone, setLocalPhone] = useState(split.localNumber);
  const [saving, setSaving] = useState(false);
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

  return (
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
  );
}

// ---------- PASSWORD ----------
export function AccountPasswordSubView({
  hasPassword,
  requestStepUp,
  onPasswordChanged
}: {
  hasPassword: boolean;
  requestStepUp: (title: string, action: () => Promise<void>) => void;
  onPasswordChanged: () => void;
}) {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState('');
  const [error, setError] = useState('');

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

    requestStepUp(hasPassword ? 'Change Account Password' : 'Set Account Password', async () => {
      setBusy(true);
      try {
        await apiRequest('/api/security/change-password', {
          method: 'POST',
          body: { currentPassword, newPassword }
        });
        setCurrentPassword('');
        setNewPassword('');
        setConfirmPassword('');
        setMsg(hasPassword ? 'Password updated successfully.' : 'Password set! You can now sign in with email & password.');
        onPasswordChanged();
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Unable to update password.');
      } finally {
        setBusy(false);
      }
    });
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <div className="space-y-4 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <p className="text-xs text-neutral-500 dark:text-neutral-400">
          {hasPassword
            ? 'Choose a strong password with at least 6 characters. You will confirm your identity before applying the change.'
            : 'Your account currently signs in via Google. Set a password below if you would also like to sign in with email and password.'}
        </p>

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
          {hasPassword ? 'Update Password' : 'Set Password'}
        </button>
      </div>
    </form>
  );
}

// ---------- PASSKEYS ----------
export function AccountPasskeysSubView({
  passkeys,
  requestStepUp,
  onRefresh
}: {
  passkeys: PasskeyItem[];
  requestStepUp: (title: string, action: () => Promise<void>) => void;
  onRefresh: () => void;
}) {
  const [label, setLabel] = useState('');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState('');
  const [error, setError] = useState('');

  const addPasskey = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanLabel = label.trim() || 'My Passkey';
    setMsg('');
    setError('');
    requestStepUp('Register New Passkey', async () => {
      setBusy(true);
      try {
        const optRes = await apiRequest<{ ok: boolean; challengeId: string; options: any }>(
          '/api/security/passkeys/register/options',
          { method: 'POST' }
        );
        const attResp = await startRegistration({ optionsJSON: optRes.options });
        await apiRequest('/api/security/passkeys/register', {
          method: 'POST',
          body: {
            challengeId: optRes.challengeId,
            response: attResp,
            name: cleanLabel
          }
        });
        setLabel('');
        setMsg(`Passkey "${cleanLabel}" registered successfully.`);
        onRefresh();
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Passkey registration cancelled or unavailable.');
      } finally {
        setBusy(false);
      }
    });
  };

  const removePasskey = (pk: PasskeyItem) => {
    requestStepUp(`Remove Passkey "${pk.name}"`, async () => {
      await apiRequest(`/api/security/passkeys/${pk.id}`, { method: 'DELETE' });
      setMsg(`Removed "${pk.name}".`);
      onRefresh();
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
          Use your device fingerprint, Face ID, or security key for fast phishing-resistant sign-in.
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
          passkeys.map((pk) => (
            <div
              key={pk.id}
              className="flex items-center justify-between gap-3 rounded-2xl border border-neutral-200 bg-neutral-50 p-3.5 dark:border-neutral-800 dark:bg-neutral-950"
            >
              <div className="flex items-center gap-3">
                <Fingerprint size={18} className="text-blue-600 dark:text-blue-400" />
                <div>
                  <div className="text-xs font-bold text-neutral-900 dark:text-white">{pk.name}</div>
                  <div className="text-[11px] text-neutral-500">
                    Added {new Date(pk.created_at).toLocaleDateString()}
                    {pk.last_used_at ? ` • Last used ${new Date(pk.last_used_at).toLocaleDateString()}` : ''}
                  </div>
                </div>
              </div>
              <button
                type="button"
                onClick={() => removePasskey(pk)}
                aria-label={`Delete ${pk.name}`}
                className="flex h-9 w-9 items-center justify-center rounded-xl text-red-500 hover:bg-red-50 dark:hover:bg-red-950/30"
              >
                <Trash2 size={15} />
              </button>
            </div>
          ))
        )}
      </div>
    </div>
  );
}

// ---------- SECURITY ALERTS ----------
export function SecurityAlertsSubView({
  alerts,
  onRefresh
}: {
  alerts: SecurityAlertItem[];
  onRefresh: () => void;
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

  return (
    <div className="space-y-4">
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

// ---------- 2-STEP VERIFICATION ----------
export function SecurityTwoStepSubView({
  twoStepEnabled,
  twoStepMethod,
  requestStepUp,
  onRefresh,
  onNotify
}: {
  twoStepEnabled: boolean;
  twoStepMethod: string | null;
  requestStepUp: (title: string, action: () => Promise<void>) => void;
  onRefresh: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [setupData, setSetupData] = useState<{ secret: string; otpauthUri: string; qrDataUrl: string } | null>(null);
  const [code, setCode] = useState('');
  const [error, setError] = useState('');
  const [msg, setMsg] = useState('');

  const startTotpSetup = () => {
    setError('');
    setMsg('');
    requestStepUp('Set up Authenticator App (TOTP)', async () => {
      const res = await apiRequest<{ ok: boolean; secret: string; otpauthUri: string }>(
        '/api/security/two-step/setup',
        { method: 'POST' }
      );
      const qrDataUrl = await QRCode.toDataURL(res.otpauthUri, { width: 220, margin: 1 });
      setSetupData({ secret: res.secret, otpauthUri: res.otpauthUri, qrDataUrl });
    });
  };

  const verifyTotp = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    try {
      await apiRequest('/api/security/two-step/verify', { method: 'POST', body: { code: code.trim() } });
      setSetupData(null);
      setCode('');
      setMsg('Authenticator 2-Step Verification enabled!');
      onNotify?.('2-Step Verification enabled', 'success');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Invalid 6-digit code');
    }
  };

  const enableEmailTwoStep = () => {
    setError('');
    setMsg('');
    requestStepUp('Enable Email / Google 2-Step Verification', async () => {
      await apiRequest('/api/security/two-step/email-enable', { method: 'POST' });
      setMsg('Email / Google 2-Step Verification enabled.');
      onNotify?.('2-Step Verification enabled', 'success');
      onRefresh();
    });
  };

  const disableTwoStep = () => {
    setError('');
    setMsg('');
    requestStepUp('Disable 2-Step Verification', async () => {
      await apiRequest('/api/security/two-step/disable', { method: 'POST' });
      setSetupData(null);
      setMsg('2-Step Verification turned off.');
      onNotify?.('2-Step Verification disabled', 'info');
      onRefresh();
    });
  };

  return (
    <div className="space-y-4">
      <div className="rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className={`flex h-11 w-11 items-center justify-center rounded-2xl ${twoStepEnabled ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300' : 'bg-neutral-100 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300'}`}>
              <KeyRound size={20} />
            </div>
            <div>
              <div className="text-sm font-bold text-neutral-900 dark:text-white">
                {twoStepEnabled ? '2-Step Verification is ON' : '2-Step Verification is OFF'}
              </div>
              <div className="text-xs text-neutral-500">
                {twoStepEnabled
                  ? `Method: ${twoStepMethod === 'email' ? 'Email / Google verification' : 'Authenticator App (TOTP)'}`
                  : 'Add an extra layer of account protection'}
              </div>
            </div>
          </div>
          {twoStepEnabled && (
            <button
              type="button"
              onClick={disableTwoStep}
              className="rounded-xl border border-red-200 px-3 py-1.5 text-xs font-bold text-red-600 hover:bg-red-50 dark:border-red-900/50 dark:text-red-400"
            >
              Disable
            </button>
          )}
        </div>

        {!twoStepEnabled && !setupData && (
          <div className="mt-4 grid gap-2.5 sm:grid-cols-2">
            <button
              type="button"
              onClick={startTotpSetup}
              className="rounded-2xl bg-blue-600 px-4 py-3 text-xs font-bold text-white shadow-sm hover:bg-blue-500"
            >
              Set Up Authenticator App
            </button>
            <button
              type="button"
              onClick={enableEmailTwoStep}
              className="rounded-2xl border border-neutral-200 bg-neutral-50 px-4 py-3 text-xs font-bold text-neutral-800 hover:bg-neutral-100 dark:border-neutral-700 dark:bg-neutral-950 dark:text-neutral-200"
            >
              Use Email / Google Verification
            </button>
          </div>
        )}

        {setupData && (
          <form onSubmit={verifyTotp} className="mt-4 space-y-3 rounded-2xl border border-neutral-200 bg-neutral-50 p-4 dark:border-neutral-800 dark:bg-neutral-950">
            <p className="text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              1. Scan this QR code in Google Authenticator, Authy, or 1Password:
            </p>
            <div className="flex flex-col items-center gap-3">
              <img src={setupData.qrDataUrl} alt="TOTP Setup QR Code" className="h-44 w-44 rounded-2xl bg-white p-2 shadow-sm" />
              <div className="rounded-xl border border-neutral-200 bg-white px-3 py-1.5 font-mono text-xs text-neutral-800 dark:border-neutral-700 dark:bg-neutral-900 dark:text-neutral-200">
                {setupData.secret}
              </div>
            </div>
            <p className="text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              2. Enter the 6-digit code shown in your app:
            </p>
            <div className="flex gap-2">
              <input
                required
                maxLength={6}
                value={code}
                onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
                placeholder="123456"
                className="flex-1 rounded-2xl border border-neutral-200 bg-white px-3.5 py-2.5 text-center font-mono text-base font-bold tracking-widest dark:border-neutral-700 dark:bg-neutral-900 dark:text-white"
              />
              <button type="submit" className="rounded-2xl bg-blue-600 px-5 py-2.5 text-xs font-bold text-white">
                Verify
              </button>
            </div>
          </form>
        )}

        {msg && <p className="mt-3 text-xs font-medium text-emerald-600 dark:text-emerald-400">{msg}</p>}
        {error && <p className="mt-3 text-xs font-medium text-red-600 dark:text-red-400">{error}</p>}
      </div>
    </div>
  );
}

// ---------- BACKUP CODES ----------
export function SecurityBackupCodesSubView({
  unusedCount,
  requestStepUp,
  onRefresh,
  onNotify
}: {
  unusedCount: number;
  requestStepUp: (title: string, action: () => Promise<void>) => void;
  onRefresh: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [codes, setCodes] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);

  const generate = () => {
    requestStepUp('Generate 8 Recovery Backup Codes', async () => {
      setBusy(true);
      try {
        const res = await apiRequest<{ ok: boolean; codes: string[] }>('/api/security/backup-codes/generate', {
          method: 'POST'
        });
        setCodes(res.codes || []);
        onRefresh();
        onNotify?.('Generated 8 new backup codes', 'success');
      } finally {
        setBusy(false);
      }
    });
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
        <div className="flex items-center justify-between gap-2">
          <div>
            <div className="text-sm font-bold text-neutral-900 dark:text-white">Recovery Backup Codes</div>
            <div className="text-xs text-neutral-500">
              Each code can be used once if you lose access to your authenticator. Codes are SHA-256 hashed on the server.
            </div>
          </div>
          <span className="shrink-0 rounded-full bg-blue-50 px-3 py-1 text-xs font-bold text-blue-700 dark:bg-blue-950/60 dark:text-blue-300">
            {unusedCount} / 8 unused
          </span>
        </div>

        <button
          type="button"
          onClick={generate}
          disabled={busy}
          className="mt-4 flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-xs font-bold text-white shadow-sm hover:bg-blue-500 disabled:opacity-60"
        >
          {busy ? <Loader2 size={14} className="animate-spin" /> : <ShieldAlert size={14} />}
          {unusedCount > 0 ? 'Regenerate 8 Backup Codes' : 'Generate 8 Backup Codes'}
        </button>

        {codes.length > 0 && (
          <div className="mt-4 space-y-3 rounded-2xl border border-amber-200 bg-amber-50/70 p-4 dark:border-amber-900/50 dark:bg-amber-950/25">
            <p className="text-xs font-semibold text-amber-800 dark:text-amber-200">
              Save these codes somewhere safe now — they will not be displayed again:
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
                <Copy size={13} /> Copy Codes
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
