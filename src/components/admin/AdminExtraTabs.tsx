import React, { useState } from 'react';
import { Trash2, Plus, ArrowRightLeft, Eye, LogOut, Shield, X, UserCog } from 'lucide-react';
import { apiRequest } from '../../lib/api';

export function AdminFamiliesTab({
  families,
  onReload
}: {
  families: Array<Record<string, any>>;
  onReload: () => void;
}) {
  const [transferFamilyId, setTransferFamilyId] = useState<string | null>(null);
  const [newOwnerInput, setNewOwnerInput] = useState('');
  const [notice, setNotice] = useState('');

  if (families.length === 0) return <p className="text-xs text-slate-400">No Family groups found.</p>;
  return (
    <div className="space-y-2.5">
      {notice && <div className="rounded-lg bg-emerald-950/40 px-3 py-2 text-xs text-emerald-200">{notice}</div>}
      {families.map((f) => (
        <div key={f.id} className="space-y-2 rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <div className="font-bold text-white">
                {f.name}{' '}
                {f.is_suspended ? (
                  <span className="ml-1 rounded bg-red-500/20 px-1.5 py-0.5 text-[10px] text-red-300">SUSPENDED</span>
                ) : null}
              </div>
              <div className="text-slate-400">
                Members: {f.member_count} / {f.max_members} · Invite: {f.invite_code} · Owner: {f.owner_id}
              </div>
            </div>
            <div className="flex flex-wrap gap-1.5">
              <button
                type="button"
                onClick={() => {
                  setTransferFamilyId(transferFamilyId === f.id ? null : f.id);
                  setNewOwnerInput('');
                  setNotice('');
                }}
                className="flex items-center gap-1 rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1 font-semibold text-blue-300"
              >
                <ArrowRightLeft size={12} /> Transfer Owner
              </button>
              <button
                type="button"
                onClick={async () => {
                  await apiRequest(`/api/admin/families/${f.id}/suspend`, {
                    method: 'POST',
                    includeAdminPin: true,
                    body: { suspend: !f.is_suspended, reason: 'Admin moderation' }
                  });
                  onReload();
                }}
                className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1 font-semibold text-amber-300"
              >
                {f.is_suspended ? 'Unsuspend' : 'Suspend'}
              </button>
              <button
                type="button"
                onClick={async () => {
                  await apiRequest(`/api/admin/families/${f.id}`, { method: 'DELETE', includeAdminPin: true });
                  onReload();
                }}
                className="rounded-lg bg-red-600/20 px-2.5 py-1 font-semibold text-red-300"
              >
                Delete
              </button>
            </div>
          </div>

          {transferFamilyId === f.id && (
            <form
              onSubmit={async (e) => {
                e.preventDefault();
                if (!newOwnerInput.trim()) return;
                try {
                  await apiRequest(`/api/admin/families/${f.id}/transfer-owner`, {
                    method: 'POST',
                    includeAdminPin: true,
                    body: { username: newOwnerInput.trim() }
                  });
                  setNotice(`Ownership transferred for ${f.name}.`);
                  setTransferFamilyId(null);
                  setNewOwnerInput('');
                  onReload();
                } catch (err) {
                  setNotice(err instanceof Error ? err.message : 'Transfer failed');
                }
              }}
              className="flex gap-2 border-t border-slate-800 pt-2"
            >
              <input
                value={newOwnerInput}
                onChange={(e) => setNewOwnerInput(e.target.value)}
                placeholder="New owner @username or user ID..."
                className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-white"
              />
              <button type="submit" className="rounded-lg bg-blue-600 px-3 py-1.5 font-semibold text-white">
                Confirm
              </button>
            </form>
          )}
        </div>
      ))}
    </div>
  );
}

export function AdminRolesTab({
  roles,
  onReload
}: {
  roles: Array<Record<string, any>>;
  onReload: () => void;
}) {
  const [email, setEmail] = useState('');
  const [role, setRole] = useState<'moderator' | 'support' | 'super_admin' | 'none'>('moderator');
  const [msg, setMsg] = useState('');
  const [err, setErr] = useState('');

  const assignRole = async (payload: { email?: string; userId?: string; role: string }) => {
    setMsg('');
    setErr('');
    try {
      await apiRequest('/api/admin/roles', {
        method: 'POST',
        includeAdminPin: true,
        body: payload
      });
      setMsg('Staff role updated.');
      setEmail('');
      onReload();
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Failed to update role');
    }
  };

  return (
    <div className="space-y-4 text-xs">
      <div className="flex items-center gap-2 text-sm font-bold text-white">
        <UserCog size={16} className="text-indigo-400" /> Admin Roles &amp; Staff Access
      </div>

      {msg && <div className="rounded-lg bg-emerald-950/40 px-3 py-2 text-emerald-200">{msg}</div>}
      {err && <div className="rounded-lg bg-red-950/40 px-3 py-2 text-red-200">{err}</div>}

      <form
        onSubmit={(e) => {
          e.preventDefault();
          if (!email.trim()) return;
          assignRole({ email: email.trim(), role });
        }}
        className="grid gap-2 rounded-xl border border-slate-800 bg-slate-900 p-4 sm:grid-cols-[1fr_160px_auto]"
      >
        <input
          type="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          placeholder="User email to assign role..."
          className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-white"
        />
        <select
          value={role}
          onChange={(e) => setRole(e.target.value as any)}
          className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-white"
        >
          <option value="moderator">Moderator</option>
          <option value="support">Support</option>
          <option value="super_admin">Super Admin</option>
          <option value="none">Revoke (User)</option>
        </select>
        <button type="submit" className="rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white">
          Assign Role
        </button>
      </form>

      <div className="space-y-2">
        {roles.length === 0 ? (
          <p className="text-slate-400">No staff accounts found.</p>
        ) : (
          roles.map((r) => (
            <div key={r.id} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-800 bg-slate-900 p-3">
              <div>
                <div className="font-bold text-white">
                  {r.display_name || r.email} {r.username ? <span className="text-slate-400">(@{r.username})</span> : null}
                </div>
                <div className="text-slate-400">{r.email}</div>
              </div>
              <div className="flex items-center gap-2">
                <span className="rounded-md bg-indigo-500/20 px-2 py-0.5 font-semibold uppercase text-indigo-300">
                  {r.admin_role}
                </span>
                <button
                  type="button"
                  onClick={() => assignRole({ userId: r.id, role: 'none' })}
                  className="rounded-lg border border-red-500/40 px-2.5 py-1 text-red-300 hover:bg-red-950/30"
                >
                  Revoke
                </button>
              </div>
            </div>
          ))
        )}
      </div>
    </div>
  );
}

export function AdminUserInspectorDrawer({
  userId,
  isSuperAdmin,
  onClose,
  onChanged
}: {
  userId: string | null;
  isSuperAdmin: boolean;
  onClose: () => void;
  onChanged: () => void;
}) {
  const [detail, setDetail] = useState<{
    user: Record<string, any>;
    warnings: Array<Record<string, any>>;
    bans: Array<Record<string, any>>;
  } | null>(null);
  const [revealedPhone, setRevealedPhone] = useState<string | null>(null);
  const [actionMsg, setActionMsg] = useState('');
  const [reason, setReason] = useState('');

  React.useEffect(() => {
    if (!userId) {
      setDetail(null);
      setRevealedPhone(null);
      setActionMsg('');
      return;
    }
    apiRequest<any>(`/api/admin/users/${userId}`, { includeAdminPin: true })
      .then((res) => setDetail({ user: res.user, warnings: res.warnings || [], bans: res.bans || [] }))
      .catch(() => setActionMsg('Unable to load user details.'));
  }, [userId]);

  if (!userId) return null;

  const u = detail?.user;

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-black/70 backdrop-blur-xs">
      <div className="flex h-full w-full max-w-md flex-col border-l border-slate-800 bg-slate-950 p-5 text-xs shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <div className="flex items-center gap-2 text-sm font-bold text-white">
            <Shield size={16} className="text-blue-400" /> User Inspector
          </div>
          <button type="button" onClick={onClose} className="rounded-lg p-1 text-slate-400 hover:text-white">
            <X size={18} />
          </button>
        </div>

        <div className="mt-4 flex-1 space-y-4 overflow-y-auto pr-1">
          {actionMsg && <div className="rounded-lg bg-blue-950/50 px-3 py-2 text-blue-200">{actionMsg}</div>}
          {!u ? (
            <p className="text-slate-400">Loading user profile...</p>
          ) : (
            <>
              <div className="rounded-xl border border-slate-800 bg-slate-900 p-3.5 space-y-1">
                <div className="text-sm font-bold text-white">{u.display_name || u.email}</div>
                <div className="text-slate-400">@{u.username || 'no-username'} · {u.email}</div>
                <div className="text-slate-300">
                  Status: <strong className="uppercase">{u.status}</strong> · Strikes: <strong>{u.strike_count}</strong> · Role: {u.admin_role}
                </div>
                {u.ban_reason && <div className="text-amber-300">Ban reason: {u.ban_reason}</div>}
                {u.force_logout_after && (
                  <div className="text-[11px] text-slate-500">Force logged out: {new Date(u.force_logout_after).toLocaleString()}</div>
                )}
              </div>

              <div className="flex flex-wrap gap-2">
                {isSuperAdmin && (
                  <button
                    type="button"
                    onClick={async () => {
                      try {
                        const res = await apiRequest<{ phone: string | null }>(`/api/admin/users/${u.id}/reveal-phone`, {
                          method: 'POST',
                          includeAdminPin: true
                        });
                        setRevealedPhone(res.phone || 'Not provided');
                        setActionMsg('Phone access logged in Audit Logs.');
                      } catch (e) {
                        setActionMsg(e instanceof Error ? e.message : 'Reveal phone failed');
                      }
                    }}
                    className="flex items-center gap-1 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 font-semibold text-blue-300"
                  >
                    <Eye size={13} /> {revealedPhone ? `Phone: ${revealedPhone}` : `Reveal Phone (${u.phoneMasked || 'none'})`}
                  </button>
                )}
                <button
                  type="button"
                  onClick={async () => {
                    try {
                      await apiRequest(`/api/admin/users/${u.id}/force-logout`, {
                        method: 'POST',
                        includeAdminPin: true,
                        body: { reason: reason || 'Admin forced session termination' }
                      });
                      setActionMsg('All active sessions terminated immediately.');
                      onChanged();
                    } catch (e) {
                      setActionMsg(e instanceof Error ? e.message : 'Force logout failed');
                    }
                  }}
                  className="flex items-center gap-1 rounded-lg border border-amber-500/40 bg-amber-950/30 px-3 py-1.5 font-semibold text-amber-200"
                >
                  <LogOut size={13} /> Force Logout
                </button>
              </div>

              <div className="space-y-2 rounded-xl border border-slate-800 bg-slate-900 p-3.5">
                <div className="font-bold text-white">Moderation Action</div>
                <input
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                  placeholder="Enforcement reason (logged)..."
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-white"
                />
                <div className="flex flex-wrap gap-1.5">
                  {(['warn', 'restrict', 'suspend', 'permanent_ban', 'restore'] as const).map((act) => (
                    <button
                      key={act}
                      type="button"
                      onClick={async () => {
                        const res = await apiRequest<{ autoEscalated?: string | null }>(`/api/admin/users/${u.id}/enforce`, {
                          method: 'POST',
                          includeAdminPin: true,
                          body: { action: act, reason: reason || `Moderator ${act}` }
                        });
                        setActionMsg(
                          res.autoEscalated
                            ? `Applied ${act} (auto-escalated to ${res.autoEscalated}!).`
                            : `Applied ${act}.`
                        );
                        onChanged();
                        const refreshed = await apiRequest<any>(`/api/admin/users/${u.id}`, { includeAdminPin: true });
                        setDetail({ user: refreshed.user, warnings: refreshed.warnings || [], bans: refreshed.bans || [] });
                      }}
                      className={`rounded-lg px-2.5 py-1 font-semibold capitalize ${
                        act === 'permanent_ban'
                          ? 'bg-red-600/30 text-red-200 border border-red-500/40'
                          : 'border border-slate-700 bg-slate-950 text-slate-200'
                      }`}
                    >
                      {act.replace('_', ' ')}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <div className="mb-1.5 font-bold text-white">Warnings ({detail?.warnings.length || 0})</div>
                {detail?.warnings.length === 0 ? (
                  <p className="text-slate-500">No warnings recorded.</p>
                ) : (
                  <div className="space-y-1.5">
                    {detail?.warnings.map((w) => (
                      <div key={w.id} className="rounded-lg border border-slate-800 bg-slate-900 p-2">
                        <div className="text-amber-200">{w.reason}</div>
                        <div className="text-[10px] text-slate-500">{w.rule_broken} · {new Date(w.created_at).toLocaleString()}</div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div>
                <div className="mb-1.5 font-bold text-white">Bans &amp; Suspensions ({detail?.bans.length || 0})</div>
                {detail?.bans.length === 0 ? (
                  <p className="text-slate-500">No bans recorded.</p>
                ) : (
                  <div className="space-y-1.5">
                    {detail?.bans.map((b) => (
                      <div key={b.id} className="rounded-lg border border-slate-800 bg-slate-900 p-2">
                        <div className="font-semibold uppercase text-red-300">{b.action_type} → {b.status_applied}</div>
                        <div className="text-slate-300">{b.reason}</div>
                        <div className="text-[10px] text-slate-500">{new Date(b.created_at).toLocaleString()}</div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  );
}

export function AdminProblemReportsTab({
  reports,
  onReload
}: {
  reports: Array<Record<string, any>>;
  onReload: () => void;
}) {
  if (reports.length === 0) return <p className="text-xs text-slate-400">No problem reports logged.</p>;
  return (
    <div className="space-y-2.5">
      {reports.map((p) => (
        <div key={p.id} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs">
          <div>
            <div className="font-bold text-white">
              [{p.category}] {p.title}
            </div>
            <div className="text-slate-300">{p.description}</div>
            <div className="text-[11px] text-slate-500">
              By @{p.username || p.user_id} · Status: {p.status}
            </div>
          </div>
          {p.status !== 'resolved' && (
            <button
              type="button"
              onClick={async () => {
                await apiRequest(`/api/admin/problem-reports/${p.id}`, {
                  method: 'PATCH',
                  includeAdminPin: true,
                  body: { status: 'resolved' }
                });
                onReload();
              }}
              className="rounded-lg bg-emerald-600 px-3 py-1 font-semibold text-white"
            >
              Mark Resolved
            </button>
          )}
        </div>
      ))}
    </div>
  );
}

export function AdminAuditLogsTab({ logs }: { logs: Array<Record<string, any>> }) {
  if (logs.length === 0) return <p className="text-xs text-slate-400">No moderation audit actions recorded yet.</p>;
  return (
    <div className="space-y-2">
      {logs.map((l) => (
        <div key={l.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs">
          <div>
            <span className="font-bold uppercase text-blue-300">{l.action}</span> · Target: {l.target_user_id} · By{' '}
            {l.admin_name || l.admin_username || l.admin_id}
            {l.reason && <div className="text-slate-400">{l.reason}</div>}
          </div>
          <span className="text-[11px] text-slate-500">{new Date(l.created_at).toLocaleString()}</span>
        </div>
      ))}
    </div>
  );
}

export function AdminSocialHandlesEditor({
  handles,
  onSave
}: {
  handles: Array<{ platform: string; handle: string; url: string }>;
  onSave: (next: Array<{ platform: string; handle: string; url: string }>) => Promise<void>;
}) {
  const [list, setList] = useState(handles);
  const [platform, setPlatform] = useState('instagram');
  const [handle, setHandle] = useState('');
  const [url, setUrl] = useState('');

  React.useEffect(() => {
    setList(handles);
  }, [handles]);

  const addHandle = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!handle.trim() || !url.trim()) return;
    const next = [...list, { platform, handle: handle.trim(), url: url.trim() }];
    await onSave(next);
    setList(next);
    setHandle('');
    setUrl('');
  };

  return (
    <div className="space-y-3 rounded-xl border border-slate-800 bg-slate-900 p-4 text-xs">
      <div className="font-bold text-white">Official Social Media Handles</div>
      <div className="space-y-1.5">
        {list.map((h, i) => (
          <div key={`${h.platform}-${i}`} className="flex items-center justify-between rounded-lg bg-slate-950 px-3 py-2">
            <span>
              <strong className="capitalize text-blue-300">{h.platform}</strong> {h.handle} ({h.url})
            </span>
            <button
              type="button"
              onClick={async () => {
                const next = list.filter((_, idx) => idx !== i);
                await onSave(next);
                setList(next);
              }}
              className="text-red-400"
            >
              <Trash2 size={13} />
            </button>
          </div>
        ))}
      </div>
      <form onSubmit={addHandle} className="grid gap-2 sm:grid-cols-4">
        <select
          value={platform}
          onChange={(e) => setPlatform(e.target.value)}
          className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-white"
        >
          <option value="instagram">Instagram</option>
          <option value="youtube">YouTube</option>
          <option value="x">X / Twitter</option>
          <option value="facebook">Facebook</option>
          <option value="website">Website</option>
        </select>
        <input value={handle} onChange={(e) => setHandle(e.target.value)} placeholder="@liveconnect" className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-white" />
        <input value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://..." className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-white" />
        <button type="submit" className="flex items-center justify-center gap-1 rounded-lg bg-blue-600 px-3 py-1.5 font-semibold text-white">
          <Plus size={13} /> Add Handle
        </button>
      </form>
    </div>
  );
}
