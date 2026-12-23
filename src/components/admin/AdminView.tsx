import React, { useEffect, useState } from 'react';
import {
  ShieldAlert,
  KeyRound,
  Users,
  Flag,
  Megaphone,
  LifeBuoy,
  Ban,
  Settings,
  BarChart3,
  BadgeCheck,
  Scale,
  ArrowLeft,
  LogOut,
  Bug,
  ScrollText,
  Home
} from 'lucide-react';
import { reauthenticateWithPopup } from 'firebase/auth';
import { apiRequest, setAdminPinToken } from '../../lib/api';
import { firebaseAuth, googleProvider } from '../../lib/firebase';
import type { AdminRole } from '../../lib/types';
import {
  AdminAuditLogsTab,
  AdminFamiliesTab,
  AdminProblemReportsTab,
  AdminRolesTab,
  AdminSocialHandlesEditor,
  AdminUserInspectorDrawer
} from './AdminExtraTabs';
import { UserCog, Pencil } from 'lucide-react';

type AdminTab =
  | 'dashboard'
  | 'users'
  | 'roles'
  | 'reports'
  | 'appeals'
  | 'verifications'
  | 'families'
  | 'tickets'
  | 'problems'
  | 'broadcasts'
  | 'bannedWords'
  | 'auditLogs'
  | 'settings';

export function AdminView({ onExitAdmin }: { onExitAdmin: () => void }) {
  const [authState, setAuthState] = useState<{
    loading: boolean;
    notAuthorized?: boolean;
    role: AdminRole;
    hasPinConfigured: boolean;
    pinSessionValid: boolean;
    pinLockedUntil?: string | null;
    permissions: Record<string, boolean>;
  }>({
    loading: true,
    role: 'none',
    hasPinConfigured: false,
    pinSessionValid: false,
    permissions: {}
  });

  const [pinInput, setPinInput] = useState('');
  const [pinError, setPinError] = useState('');
  const [resetMode, setResetMode] = useState(false);
  const [tab, setTab] = useState<AdminTab>('users');

  const [metrics, setMetrics] = useState<Record<string, number>>({});
  const [users, setUsers] = useState<Array<Record<string, any>>>([]);
  const [reports, setReports] = useState<Array<Record<string, any>>>([]);
  const [appeals, setAppeals] = useState<Array<Record<string, any>>>([]);
  const [verifs, setVerifs] = useState<Array<Record<string, any>>>([]);
  const [families, setFamilies] = useState<Array<Record<string, any>>>([]);
  const [tickets, setTickets] = useState<Array<Record<string, any>>>([]);
  const [problemReports, setProblemReports] = useState<Array<Record<string, any>>>([]);
  const [auditLogs, setAuditLogs] = useState<Array<Record<string, any>>>([]);
  const [rolesList, setRolesList] = useState<Array<Record<string, any>>>([]);
  const [inspectUserId, setInspectUserId] = useState<string | null>(null);
  const [words, setWords] = useState<Array<Record<string, any>>>([]);
  const [editingWord, setEditingWord] = useState<{ id: string; word: string; matchMode: string; action: string } | null>(null);
  const [adminSettings, setAdminSettings] = useState<{
    maintenanceMode: boolean;
    officialChatModeratorsEnabled: boolean;
    warningThreshold: number;
    warningAutoAction: 'restrict' | 'suspend' | 'permanent_ban';
    warningSuspendDays: number;
    socialHandles: Array<{ platform: string; handle: string; url: string }>;
  }>({
    maintenanceMode: false,
    officialChatModeratorsEnabled: false,
    warningThreshold: 3,
    warningAutoAction: 'suspend',
    warningSuspendDays: 7,
    socialHandles: []
  });

  const [broadcastTitle, setBroadcastTitle] = useState('');
  const [broadcastBody, setBroadcastBody] = useState('');
  const [officialText, setOfficialText] = useState('');
  const [newWord, setNewWord] = useState('');
  const [newWordMode, setNewWordMode] = useState<'substring' | 'exact'>('substring');
  const [newWordAction, setNewWordAction] = useState<'block' | 'flag'>('block');
  const [ticketReplyMap, setTicketReplyMap] = useState<Record<string, string>>({});

  const loadAuthState = async () => {
    try {
      const res = await apiRequest<any>('/api/admin/auth/state', { includeAdminPin: true });
      setAuthState({
        loading: false,
        role: res.role,
        hasPinConfigured: res.hasPinConfigured,
        pinSessionValid: res.pinSessionValid,
        pinLockedUntil: res.pinLockedUntil,
        permissions: res.permissions || {}
      });
      if (res.permissions?.dashboard) setTab('dashboard');
    } catch {
      setAuthState((prev) => ({ ...prev, loading: false, notAuthorized: true }));
    }
  };

  const loadTabData = async (currentTab = tab) => {
    if (!authState.pinSessionValid) return;
    try {
      if (currentTab === 'dashboard') {
        const res = await apiRequest<{ metrics: Record<string, number> }>('/api/admin/dashboard', { includeAdminPin: true });
        setMetrics(res.metrics || {});
      } else if (currentTab === 'users') {
        const res = await apiRequest<{ users: Array<Record<string, any>> }>('/api/admin/users', { includeAdminPin: true });
        setUsers(res.users || []);
      } else if (currentTab === 'roles') {
        const res = await apiRequest<{ roles: Array<Record<string, any>> }>('/api/admin/roles', { includeAdminPin: true });
        setRolesList(res.roles || []);
      } else if (currentTab === 'reports') {
        const res = await apiRequest<{ reports: Array<Record<string, any>> }>('/api/admin/reports', { includeAdminPin: true });
        setReports(res.reports || []);
      } else if (currentTab === 'appeals') {
        const res = await apiRequest<{ appeals: Array<Record<string, any>> }>('/api/admin/appeals', { includeAdminPin: true });
        setAppeals(res.appeals || []);
      } else if (currentTab === 'verifications') {
        const res = await apiRequest<{ requests: Array<Record<string, any>> }>('/api/admin/verifications', { includeAdminPin: true });
        setVerifs(res.requests || []);
      } else if (currentTab === 'families') {
        const res = await apiRequest<{ families: Array<Record<string, any>> }>('/api/admin/families', { includeAdminPin: true });
        setFamilies(res.families || []);
      } else if (currentTab === 'tickets') {
        const res = await apiRequest<{ tickets: Array<Record<string, any>> }>('/api/admin/tickets', { includeAdminPin: true });
        setTickets(res.tickets || []);
      } else if (currentTab === 'problems') {
        const res = await apiRequest<{ reports: Array<Record<string, any>> }>('/api/admin/problem-reports', { includeAdminPin: true });
        setProblemReports(res.reports || []);
      } else if (currentTab === 'auditLogs') {
        const res = await apiRequest<{ logs: Array<Record<string, any>> }>('/api/admin/audit-logs', { includeAdminPin: true });
        setAuditLogs(res.logs || []);
      } else if (currentTab === 'bannedWords') {
        const res = await apiRequest<{ words: Array<Record<string, any>> }>('/api/admin/banned-words', { includeAdminPin: true });
        setWords(res.words || []);
      } else if (currentTab === 'settings') {
        const res = await apiRequest<{ settings: any }>('/api/admin/settings', { includeAdminPin: true });
        setAdminSettings({
          maintenanceMode: Boolean(res.settings?.maintenanceMode),
          officialChatModeratorsEnabled: Boolean(res.settings?.officialChatModeratorsEnabled),
          warningThreshold: Number(res.settings?.warningThreshold || 3),
          warningAutoAction: (res.settings?.warningAutoAction || 'suspend') as 'restrict' | 'suspend' | 'permanent_ban',
          warningSuspendDays: Number(res.settings?.warningSuspendDays || 7),
          socialHandles: res.settings?.socialHandles || []
        });
      }
    } catch {}
  };

  useEffect(() => {
    loadAuthState();
    const onExpired = () => loadAuthState();
    window.addEventListener('liveconnect_admin_pin_expired', onExpired);
    return () => window.removeEventListener('liveconnect_admin_pin_expired', onExpired);
  }, []);

  useEffect(() => {
    if (!authState.pinSessionValid) return;
    loadTabData(tab);

    let lastActivity = Date.now();
    const markActivity = () => {
      lastActivity = Date.now();
    };
    window.addEventListener('mousemove', markActivity);
    window.addEventListener('keydown', markActivity);
    window.addEventListener('touchstart', markActivity);

    const pingTimer = setInterval(() => {
      if (Date.now() - lastActivity > 15 * 60 * 1000) {
        lockAdmin();
      } else {
        apiRequest('/api/admin/auth/ping', { method: 'POST', includeAdminPin: true }).catch(() => {});
      }
    }, 4 * 60 * 1000);

    return () => {
      clearInterval(pingTimer);
      window.removeEventListener('mousemove', markActivity);
      window.removeEventListener('keydown', markActivity);
      window.removeEventListener('touchstart', markActivity);
    };
  }, [authState.pinSessionValid, tab]);

  const submitPin = async (e: React.FormEvent) => {
    e.preventDefault();
    setPinError('');
    try {
      const endpoint = resetMode || !authState.hasPinConfigured ? '/api/admin/auth/pin/setup' : '/api/admin/auth/pin/verify';
      const res = await apiRequest<{ pinToken: string }>(endpoint, {
        method: 'POST',
        body: { pin: pinInput }
      });
      setAdminPinToken(res.pinToken);
      setPinInput('');
      setResetMode(false);
      loadAuthState();
    } catch (err) {
      setPinError(err instanceof Error ? err.message : 'PIN failed');
    }
  };

  const handleForgotPin = async () => {
    setPinError('');
    try {
      if (firebaseAuth.currentUser) {
        await reauthenticateWithPopup(firebaseAuth.currentUser, googleProvider);
      }
      setResetMode(true);
    } catch {
      setPinError('Re-authenticate with your staff Google session or enter your current PIN.');
    }
  };

  const lockAdmin = async () => {
    await apiRequest('/api/admin/auth/logout', { method: 'POST', includeAdminPin: true }).catch(() => {});
    setAdminPinToken(null);
    loadAuthState();
  };

  if (authState.loading) {
    return <div className="p-8 text-center text-sm text-slate-400">Checking staff privileges...</div>;
  }

  if (authState.notAuthorized) {
    return (
      <div className="mx-auto max-w-md rounded-2xl border border-slate-800 bg-slate-950 p-8 text-center">
        <ShieldAlert size={36} className="mx-auto text-slate-500" />
        <h2 className="mt-3 text-lg font-bold text-white">404 — Page Not Found</h2>
        <p className="mt-1 text-xs text-slate-400">Staff privileges are required to access the Admin Panel.</p>
        <button type="button" onClick={onExitAdmin} className="mt-4 rounded-xl bg-blue-600 px-4 py-2 text-xs font-semibold text-white">
          Return Home
        </button>
      </div>
    );
  }

  if (!authState.pinSessionValid) {
    return (
      <div className="mx-auto max-w-md rounded-2xl border border-slate-800 bg-slate-950 p-6 shadow-2xl">
        <button type="button" onClick={onExitAdmin} className="mb-4 flex items-center gap-1 text-xs text-slate-400 hover:text-white">
          <ArrowLeft size={14} /> Back to App
        </button>
        <div className="flex items-center gap-2 text-blue-400">
          <KeyRound size={20} />
          <h2 className="text-lg font-bold text-white">
            {resetMode || !authState.hasPinConfigured ? 'Set Up 6-Digit Admin PIN' : 'Enter 6-Digit Admin PIN'}
          </h2>
        </div>
        <p className="mt-1 text-xs text-slate-400">
          Role: <strong className="uppercase text-white">{authState.role}</strong> · Protected by 15-minute lockout &amp; inactivity timer.
        </p>
        <form onSubmit={submitPin} className="mt-4 space-y-3">
          <input
            required
            maxLength={6}
            type="password"
            value={pinInput}
            onChange={(e) => setPinInput(e.target.value.replace(/\D/g, '').slice(0, 6))}
            placeholder="••••••"
            className="w-full rounded-xl border border-slate-700 bg-slate-900 px-4 py-3 text-center font-mono text-xl tracking-[0.5em] text-white"
          />
          {pinError && <p className="text-xs text-red-400">{pinError}</p>}
          <button
            type="submit"
            disabled={pinInput.length !== 6}
            className="w-full rounded-xl bg-blue-600 py-2.5 text-sm font-semibold text-white disabled:opacity-50"
          >
            {resetMode || !authState.hasPinConfigured ? 'Save PIN & Continue' : 'Unlock Admin Panel'}
          </button>
          {authState.hasPinConfigured && !resetMode && (
            <button type="button" onClick={handleForgotPin} className="w-full text-center text-xs text-blue-400 hover:underline">
              Forgot PIN? Re-authenticate with Google
            </button>
          )}
        </form>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-800 bg-slate-950 px-5 py-3.5">
        <div className="flex items-center gap-3">
          <button type="button" onClick={onExitAdmin} className="rounded-lg border border-slate-700 px-2.5 py-1 text-xs text-slate-300">
            App
          </button>
          <div>
            <h2 className="text-base font-bold text-white">LiveConnect Admin Console</h2>
            <p className="text-xs text-slate-400">Role: {authState.role}</p>
          </div>
        </div>
        <button type="button" onClick={lockAdmin} className="flex items-center gap-1 rounded-xl border border-slate-700 px-3 py-1.5 text-xs text-slate-300">
          <LogOut size={14} /> Lock PIN
        </button>
      </div>

      <div className="flex flex-wrap gap-2">
        {[
          { id: 'dashboard', label: 'Dashboard', icon: BarChart3, show: authState.permissions.dashboard },
          { id: 'users', label: 'Users', icon: Users, show: authState.permissions.users },
          { id: 'roles', label: 'Roles', icon: UserCog, show: authState.permissions.roles },
          { id: 'reports', label: 'Reports', icon: Flag, show: authState.permissions.reports },
          { id: 'appeals', label: 'Appeals', icon: Scale, show: authState.permissions.appeals },
          { id: 'verifications', label: 'Verifications', icon: BadgeCheck, show: authState.permissions.verifications },
          { id: 'families', label: 'Families', icon: Home, show: authState.permissions.families },
          { id: 'tickets', label: 'Tickets', icon: LifeBuoy, show: authState.permissions.tickets },
          { id: 'problems', label: 'Bug Reports', icon: Bug, show: authState.permissions.problems || authState.permissions.tickets },
          { id: 'broadcasts', label: 'Broadcasts', icon: Megaphone, show: authState.permissions.broadcasts },
          { id: 'bannedWords', label: 'Banned Words', icon: Ban, show: authState.permissions.bannedWords },
          { id: 'auditLogs', label: 'Audit Logs', icon: ScrollText, show: authState.permissions.auditLogs },
          { id: 'settings', label: 'App Config', icon: Settings, show: authState.permissions.settings }
        ]
          .filter((t) => t.show)
          .map((t) => {
            const Icon = t.icon;
            return (
              <button
                key={t.id}
                type="button"
                onClick={() => setTab(t.id as AdminTab)}
                className={`flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-semibold ${
                  tab === t.id ? 'bg-blue-600 text-white' : 'border border-slate-800 bg-slate-950 text-slate-300'
                }`}
              >
                <Icon size={14} /> {t.label}
              </button>
            );
          })}
      </div>

      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
        {tab === 'dashboard' && (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {Object.entries(metrics).map(([k, v]) => (
              <div key={k} className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
                <div className="text-xs uppercase text-slate-400">{k.replace(/([A-Z])/g, ' $1')}</div>
                <div className="mt-1 text-2xl font-bold text-white">{v}</div>
              </div>
            ))}
          </div>
        )}

        {tab === 'users' && (
          <div className="space-y-2.5">
            {users.map((u) => (
              <div key={u.id} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-800 bg-slate-900/70 p-3 text-xs">
                <div>
                  <div className="font-bold text-white">{u.display_name || u.email} (@{u.username})</div>
                  <div className="text-slate-400">
                    {u.email} · Status: <strong>{u.status}</strong> · Strikes: {u.strike_count} · Phone: {u.phoneMasked || 'none'}
                  </div>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  <button
                    type="button"
                    onClick={() => setInspectUserId(u.id)}
                    className="rounded-lg border border-blue-500/40 bg-blue-950/30 px-2.5 py-1 font-semibold text-blue-300 hover:bg-blue-950/60"
                  >
                    Inspect
                  </button>
                  {['warn', 'restrict', 'suspend', 'permanent_ban', 'restore'].map((act) => (
                    <button
                      key={act}
                      type="button"
                      onClick={async () => {
                        await apiRequest(`/api/admin/users/${u.id}/enforce`, {
                          method: 'POST',
                          includeAdminPin: true,
                          body: { action: act, reason: `Moderator ${act}` }
                        });
                        loadTabData('users');
                      }}
                      className={`rounded-lg border px-2.5 py-1 font-semibold capitalize ${
                        act === 'permanent_ban'
                          ? 'border-red-500/40 bg-red-950/30 text-red-200 hover:bg-red-950/60'
                          : 'border-slate-700 bg-slate-950 text-slate-200 hover:bg-slate-800'
                      }`}
                    >
                      {act.replace('_', ' ')}
                    </button>
                  ))}
                </div>
              </div>
            ))}
          </div>
        )}

        {tab === 'roles' && <AdminRolesTab roles={rolesList} onReload={() => loadTabData('roles')} />}

        {tab === 'reports' && (
          <div className="space-y-2.5">
            {reports.length === 0 ? <p className="text-xs text-slate-400">No user reports.</p> : reports.map((r) => (
              <div key={r.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs">
                <div>
                  <div className="font-bold text-white">{r.category} ({r.target_type || 'user'}) — @{r.reported_username || r.reported_user_id}</div>
                  <div className="text-slate-400">{r.details || 'No details'} · Status: {r.status}</div>
                </div>
                <div className="flex gap-2">
                  <button type="button" onClick={async () => { await apiRequest(`/api/admin/reports/${r.id}/review`, { method: 'POST', includeAdminPin: true, body: { status: 'resolved' } }); loadTabData('reports'); }} className="rounded-lg bg-emerald-600 px-2.5 py-1 font-semibold text-white">Resolve</button>
                  <button type="button" onClick={async () => { await apiRequest(`/api/admin/reports/${r.id}/review`, { method: 'POST', includeAdminPin: true, body: { status: 'dismissed' } }); loadTabData('reports'); }} className="rounded-lg border border-slate-700 px-2.5 py-1 text-slate-300">Dismiss</button>
                </div>
              </div>
            ))}
          </div>
        )}

        {tab === 'appeals' && (
          <div className="space-y-2.5">
            {appeals.length === 0 ? <p className="text-xs text-slate-400">No appeals submitted.</p> : appeals.map((a) => (
              <div key={a.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs">
                <div>
                  <div className="font-bold text-white">@{a.username} ({a.status})</div>
                  <div className="text-slate-300">{a.reason}</div>
                </div>
                <div className="flex gap-2">
                  <button type="button" onClick={async () => { await apiRequest(`/api/admin/appeals/${a.id}/review`, { method: 'POST', includeAdminPin: true, body: { decision: 'approved' } }); loadTabData('appeals'); }} className="rounded-lg bg-emerald-600 px-2.5 py-1 text-white">Approve</button>
                  <button type="button" onClick={async () => { await apiRequest(`/api/admin/appeals/${a.id}/review`, { method: 'POST', includeAdminPin: true, body: { decision: 'rejected' } }); loadTabData('appeals'); }} className="rounded-lg bg-red-600 px-2.5 py-1 text-white">Reject</button>
                </div>
              </div>
            ))}
          </div>
        )}

        {tab === 'verifications' && (
          <div className="space-y-2.5">
            {verifs.length === 0 ? <p className="text-xs text-slate-400">No badge requests.</p> : verifs.map((v) => (
              <div key={v.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs">
                <div>
                  <div className="font-bold text-white">{v.full_name} (@{v.username}) — {v.status}</div>
                  <div className="text-slate-400">{v.reason}</div>
                </div>
                <div className="flex gap-2">
                  <button type="button" onClick={async () => { await apiRequest(`/api/admin/verifications/${v.id}/review`, { method: 'POST', includeAdminPin: true, body: { approve: true } }); loadTabData('verifications'); }} className="rounded-lg bg-blue-600 px-2.5 py-1 text-white">Approve</button>
                  <button type="button" onClick={async () => { await apiRequest(`/api/admin/verifications/${v.id}/review`, { method: 'POST', includeAdminPin: true, body: { approve: false } }); loadTabData('verifications'); }} className="rounded-lg border border-slate-700 px-2.5 py-1 text-slate-300">Reject</button>
                </div>
              </div>
            ))}
          </div>
        )}

        {tab === 'families' && <AdminFamiliesTab families={families} onReload={() => loadTabData('families')} />}
        {tab === 'problems' && <AdminProblemReportsTab reports={problemReports} onReload={() => loadTabData('problems')} />}
        {tab === 'auditLogs' && <AdminAuditLogsTab logs={auditLogs} />}

        {tab === 'tickets' && (
          <div className="space-y-3">
            {tickets.length === 0 ? <p className="text-xs text-slate-400">No open tickets.</p> : tickets.map((t) => (
              <div key={t.id} className="rounded-xl border border-slate-800 bg-slate-900 p-4 text-xs">
                <div className="font-bold text-white">{t.subject} ({t.user_email}) · {t.status}</div>
                <p className="mt-1 text-slate-300">{t.message}</p>
                <div className="mt-2 flex gap-2">
                  <input value={ticketReplyMap[t.id] || ''} onChange={(e) => setTicketReplyMap((p) => ({ ...p, [t.id]: e.target.value }))} placeholder="Official support reply..." className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-white" />
                  <button type="button" onClick={async () => { await apiRequest(`/api/admin/tickets/${t.id}/reply`, { method: 'POST', includeAdminPin: true, body: { message: ticketReplyMap[t.id] || '', status: 'resolved' } }); setTicketReplyMap((p) => ({ ...p, [t.id]: '' })); loadTabData('tickets'); }} className="rounded-lg bg-blue-600 px-3 py-1.5 font-semibold text-white">Reply &amp; Resolve</button>
                </div>
              </div>
            ))}
          </div>
        )}

        {tab === 'broadcasts' && (
          <div className="grid gap-5 md:grid-cols-2">
            <form onSubmit={async (e) => { e.preventDefault(); await apiRequest('/api/admin/official-messages', { method: 'POST', includeAdminPin: true, body: { text: officialText } }); setOfficialText(''); }} className="space-y-3">
              <div className="text-sm font-bold text-white">Send Official Chat Broadcast</div>
              <textarea required rows={3} value={officialText} onChange={(e) => setOfficialText(e.target.value)} placeholder="Official Chat message..." className="w-full rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs text-white" />
              <button type="submit" className="rounded-xl bg-blue-600 px-4 py-2 text-xs font-semibold text-white">Publish to Official Chat</button>
            </form>
            <form onSubmit={async (e) => { e.preventDefault(); await apiRequest('/api/admin/announcements', { method: 'POST', includeAdminPin: true, body: { title: broadcastTitle, message: broadcastBody } }); setBroadcastTitle(''); setBroadcastBody(''); }} className="space-y-3">
              <div className="text-sm font-bold text-white">Publish Platform Announcement</div>
              <input required value={broadcastTitle} onChange={(e) => setBroadcastTitle(e.target.value)} placeholder="Announcement title" className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white" />
              <textarea required rows={2} value={broadcastBody} onChange={(e) => setBroadcastBody(e.target.value)} placeholder="Announcement details..." className="w-full rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs text-white" />
              <button type="submit" className="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white">Post Announcement</button>
            </form>
          </div>
        )}

        {tab === 'bannedWords' && (
          <div className="space-y-3 text-xs">
            <form
              onSubmit={async (e) => {
                e.preventDefault();
                if (!newWord.trim()) return;
                await apiRequest('/api/admin/banned-words', {
                  method: 'POST',
                  includeAdminPin: true,
                  body: { word: newWord, matchMode: newWordMode, action: newWordAction }
                });
                setNewWord('');
                loadTabData('bannedWords');
              }}
              className="grid gap-2 sm:grid-cols-[1fr_130px_110px_auto]"
            >
              <input value={newWord} onChange={(e) => setNewWord(e.target.value)} placeholder="Add blocked or flagged term..." className="rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-white" />
              <select value={newWordMode} onChange={(e) => setNewWordMode(e.target.value as any)} className="rounded-xl border border-slate-800 bg-slate-900 px-2.5 py-2 text-white">
                <option value="substring">Substring</option>
                <option value="exact">Exact</option>
              </select>
              <select value={newWordAction} onChange={(e) => setNewWordAction(e.target.value as any)} className="rounded-xl border border-slate-800 bg-slate-900 px-2.5 py-2 text-white">
                <option value="block">Block</option>
                <option value="flag">Flag</option>
              </select>
              <button type="submit" className="rounded-xl bg-blue-600 px-4 py-2 font-semibold text-white">Add</button>
            </form>

            {editingWord && (
              <form
                onSubmit={async (e) => {
                  e.preventDefault();
                  await apiRequest(`/api/admin/banned-words/${editingWord.id}`, {
                    method: 'PUT',
                    includeAdminPin: true,
                    body: { word: editingWord.word, matchMode: editingWord.matchMode, action: editingWord.action }
                  });
                  setEditingWord(null);
                  loadTabData('bannedWords');
                }}
                className="grid gap-2 rounded-xl border border-blue-500/40 bg-blue-950/20 p-3 sm:grid-cols-[1fr_130px_110px_auto_auto]"
              >
                <input value={editingWord.word} onChange={(e) => setEditingWord({ ...editingWord, word: e.target.value })} className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-white" />
                <select value={editingWord.matchMode} onChange={(e) => setEditingWord({ ...editingWord, matchMode: e.target.value })} className="rounded-lg border border-slate-700 bg-slate-950 px-2 py-1.5 text-white">
                  <option value="substring">Substring</option>
                  <option value="exact">Exact</option>
                </select>
                <select value={editingWord.action} onChange={(e) => setEditingWord({ ...editingWord, action: e.target.value })} className="rounded-lg border border-slate-700 bg-slate-950 px-2 py-1.5 text-white">
                  <option value="block">Block</option>
                  <option value="flag">Flag</option>
                </select>
                <button type="submit" className="rounded-lg bg-emerald-600 px-3 py-1.5 font-semibold text-white">Save</button>
                <button type="button" onClick={() => setEditingWord(null)} className="rounded-lg border border-slate-700 px-3 py-1.5 text-slate-300">Cancel</button>
              </form>
            )}

            <div className="flex flex-wrap gap-2">
              {words.map((w) => (
                <span key={w.id} className="flex items-center gap-2 rounded-lg border border-slate-800 bg-slate-900 px-3 py-1.5 text-xs">
                  <span className="font-semibold text-white">{w.word}</span>
                  <span className="text-[10px] uppercase text-slate-400">{w.match_mode} · {w.action}</span>
                  <button
                    type="button"
                    aria-label={`Edit ${w.word}`}
                    onClick={() => setEditingWord({ id: w.id, word: w.word, matchMode: w.match_mode || 'substring', action: w.action || 'block' })}
                    className="text-blue-400 hover:text-blue-300"
                  >
                    <Pencil size={12} />
                  </button>
                  <button
                    type="button"
                    aria-label={`Delete ${w.word}`}
                    onClick={async () => {
                      await apiRequest(`/api/admin/banned-words/${w.id}`, { method: 'DELETE', includeAdminPin: true });
                      loadTabData('bannedWords');
                    }}
                    className="text-red-400"
                  >
                    ×
                  </button>
                </span>
              ))}
            </div>
          </div>
        )}

        {tab === 'settings' && (
          <div className="space-y-3 text-xs">
            <label className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 p-4">
              <span className="font-semibold text-white">Maintenance Mode</span>
              <input
                type="checkbox"
                checked={adminSettings.maintenanceMode}
                onChange={async (e) => {
                  const val = e.target.checked;
                  await apiRequest('/api/admin/settings', { method: 'PATCH', includeAdminPin: true, body: { maintenanceMode: val } });
                  setAdminSettings((s) => ({ ...s, maintenanceMode: val }));
                }}
              />
            </label>
            <label className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 p-4">
              <span className="font-semibold text-white">Allow Moderators to Post in Official Chat</span>
              <input
                type="checkbox"
                checked={adminSettings.officialChatModeratorsEnabled}
                onChange={async (e) => {
                  const val = e.target.checked;
                  await apiRequest('/api/admin/settings', {
                    method: 'PATCH',
                    includeAdminPin: true,
                    body: { officialChatModeratorsEnabled: val }
                  });
                  setAdminSettings((s) => ({ ...s, officialChatModeratorsEnabled: val }));
                }}
              />
            </label>

            <div className="space-y-3 rounded-xl border border-slate-800 bg-slate-900 p-4">
              <div className="font-bold text-white">Strike Threshold Auto-Escalation</div>
              <div className="grid gap-3 sm:grid-cols-3">
                <label className="space-y-1">
                  <span className="text-slate-400">Warning Threshold</span>
                  <input
                    type="number"
                    min={1}
                    max={20}
                    value={adminSettings.warningThreshold}
                    onChange={(e) => setAdminSettings((s) => ({ ...s, warningThreshold: Number(e.target.value) || 3 }))}
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-white"
                  />
                </label>
                <label className="space-y-1">
                  <span className="text-slate-400">Auto Action</span>
                  <select
                    value={adminSettings.warningAutoAction}
                    onChange={(e) =>
                      setAdminSettings((s) => ({ ...s, warningAutoAction: e.target.value as 'restrict' | 'suspend' | 'permanent_ban' }))
                    }
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-white"
                  >
                    <option value="restrict">Restrict</option>
                    <option value="suspend">Suspend</option>
                    <option value="permanent_ban">Permanent Ban</option>
                  </select>
                </label>
                <label className="space-y-1">
                  <span className="text-slate-400">Suspend Days</span>
                  <input
                    type="number"
                    min={1}
                    max={365}
                    value={adminSettings.warningSuspendDays}
                    onChange={(e) => setAdminSettings((s) => ({ ...s, warningSuspendDays: Number(e.target.value) || 7 }))}
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-white"
                  />
                </label>
              </div>
              <button
                type="button"
                onClick={async () => {
                  await apiRequest('/api/admin/settings', {
                    method: 'PATCH',
                    includeAdminPin: true,
                    body: {
                      warningThreshold: adminSettings.warningThreshold,
                      warningAutoAction: adminSettings.warningAutoAction,
                      warningSuspendDays: adminSettings.warningSuspendDays
                    }
                  });
                }}
                className="rounded-lg bg-blue-600 px-3.5 py-1.5 font-semibold text-white"
              >
                Save Escalation Rules
              </button>
            </div>

            <AdminSocialHandlesEditor
              handles={adminSettings.socialHandles}
              onSave={async (next) => {
                await apiRequest('/api/admin/settings', { method: 'PATCH', includeAdminPin: true, body: { socialHandles: next } });
                setAdminSettings((s) => ({ ...s, socialHandles: next }));
              }}
            />
          </div>
        )}
      </div>

      <AdminUserInspectorDrawer
        userId={inspectUserId}
        isSuperAdmin={authState.role === 'super_admin'}
        onClose={() => setInspectUserId(null)}
        onChanged={() => loadTabData('users')}
      />
    </div>
  );
}
