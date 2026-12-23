import React, { useEffect, useState } from 'react';
import { ShieldCheck, Lock, Monitor, Smartphone, Trash2, AlertTriangle, ExternalLink, X } from 'lucide-react';
import { apiRequest } from '../../lib/api';

export interface SocialHandle {
  platform: string;
  handle: string;
  url: string;
}

export function StepUpConfirmModal({
  open,
  actionTitle,
  onCancel,
  onVerified
}: {
  open: boolean;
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
      await apiRequest('/api/security/step-up', { method: 'POST', body: { password } });
      setPassword('');
      onVerified();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Password verification failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm">
      <form onSubmit={submit} className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-slate-950 p-5 shadow-2xl">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 text-blue-400">
            <ShieldCheck size={18} />
            <h3 className="text-sm font-bold text-white">Confirm Your Identity</h3>
          </div>
          <button type="button" onClick={onCancel} className="text-slate-400 hover:text-white">
            <X size={16} />
          </button>
        </div>
        <p className="text-xs text-slate-400">
          Enter your current password before completing: <strong className="text-white">{actionTitle}</strong>.
        </p>
        <div className="relative">
          <Lock size={14} className="absolute left-3 top-2.5 text-slate-500" />
          <input
            required
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="Current password"
            className="w-full rounded-xl border border-slate-800 bg-slate-900 py-2 pl-9 pr-3 text-xs text-white"
          />
        </div>
        {error && <p className="text-xs text-red-400">{error}</p>}
        <div className="flex gap-2">
          <button type="button" onClick={onCancel} className="flex-1 rounded-xl border border-slate-700 py-2 text-xs text-slate-300">
            Cancel
          </button>
          <button type="submit" disabled={busy} className="flex-1 rounded-xl bg-blue-600 py-2 text-xs font-semibold text-white">
            {busy ? 'Checking...' : 'Confirm & Continue'}
          </button>
        </div>
      </form>
    </div>
  );
}

export function ActiveSessionsAndAlertsPanel({
  alerts
}: {
  alerts: Array<{ id: string; title: string; detail: string; created_at: string }>;
}) {
  const [sessions, setSessions] = useState<
    Array<{ id: string; deviceName: string; platform: string; ip?: string | null; lastActiveAt: string; isCurrent: boolean }>
  >([]);

  const loadSessions = async () => {
    try {
      const res = await apiRequest<{ sessions: typeof sessions }>('/api/security/sessions');
      setSessions(res.sessions || []);
    } catch {}
  };

  useEffect(() => {
    loadSessions();
  }, []);

  const revokeOne = async (id: string) => {
    await apiRequest(`/api/security/sessions/${id}`, { method: 'DELETE' });
    loadSessions();
  };

  const revokeOthers = async () => {
    await apiRequest('/api/security/sessions/revoke-others', { method: 'POST' });
    loadSessions();
  };

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <div className="text-sm font-bold text-white">Active Sessions ({sessions.length})</div>
            <div className="text-xs text-slate-400">Devices signed into your LiveConnect account</div>
          </div>
          {sessions.length > 1 && (
            <button
              type="button"
              onClick={revokeOthers}
              className="rounded-xl border border-red-500/30 bg-red-600/15 px-3 py-1.5 text-xs font-semibold text-red-300"
            >
              Sign Out All Other Devices
            </button>
          )}
        </div>
        <div className="mt-3 space-y-2">
          {sessions.map((s) => (
            <div key={s.id} className="flex items-center justify-between rounded-xl bg-slate-950 px-3 py-2 text-xs">
              <div className="flex items-center gap-2.5">
                {s.platform === 'android' ? <Smartphone size={14} className="text-emerald-400" /> : <Monitor size={14} className="text-blue-400" />}
                <div>
                  <div className="font-semibold text-white">
                    {s.deviceName} {s.isCurrent && <span className="ml-1 rounded bg-emerald-500/20 px-1.5 py-0.5 text-[10px] text-emerald-300">Current</span>}
                  </div>
                  <div className="text-[11px] text-slate-500">
                    {s.platform} {s.ip ? `· ${s.ip}` : ''} · Active {new Date(s.lastActiveAt).toLocaleString()}
                  </div>
                </div>
              </div>
              {!s.isCurrent && (
                <button type="button" onClick={() => revokeOne(s.id)} className="text-red-400 hover:text-red-300" title="Revoke device">
                  <Trash2 size={14} />
                </button>
              )}
            </div>
          ))}
        </div>
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
        <div className="flex items-center gap-2 text-sm font-bold text-white">
          <AlertTriangle size={15} className="text-amber-400" /> Security Alerts ({alerts.length})
        </div>
        <div className="mt-2 space-y-2">
          {alerts.length === 0 ? (
            <p className="text-xs text-slate-500">No unusual security events recorded.</p>
          ) : (
            alerts.slice(0, 8).map((a) => (
              <div key={a.id} className="rounded-lg bg-slate-950 px-3 py-2 text-xs">
                <div className="font-semibold text-white">{a.title}</div>
                <div className="text-slate-400">{a.detail}</div>
                <div className="mt-0.5 text-[10px] text-slate-500">{new Date(a.created_at).toLocaleString()}</div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
}

export function OfficialSocialHandlesCard() {
  const [handles, setHandles] = useState<SocialHandle[]>([]);

  useEffect(() => {
    apiRequest<{ socialHandles?: SocialHandle[] }>('/api/config/public')
      .then((res) => setHandles(res.socialHandles || []))
      .catch(() => {});
  }, []);

  if (handles.length === 0) return null;

  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
      <div className="text-sm font-bold text-white">Official Social Handles</div>
      <p className="text-xs text-slate-400">Follow verified LiveConnect channels for updates and safety bulletins.</p>
      <div className="mt-3 flex flex-wrap gap-2">
        {handles.map((h, i) => (
          <a
            key={`${h.platform}-${i}`}
            href={h.url}
            target="_blank"
            rel="noopener noreferrer"
            className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-950 px-3 py-1.5 text-xs font-semibold text-blue-300 hover:border-blue-500"
          >
            <span className="capitalize">{h.platform}</span>
            <span className="text-slate-400">{h.handle}</span>
            <ExternalLink size={12} />
          </a>
        ))}
      </div>
    </div>
  );
}
