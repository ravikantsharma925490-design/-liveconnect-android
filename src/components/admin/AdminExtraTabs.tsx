import React, { useState } from 'react';
import { Trash2, Plus } from 'lucide-react';
import { apiRequest } from '../../lib/api';

export function AdminFamiliesTab({
  families,
  onReload
}: {
  families: Array<Record<string, any>>;
  onReload: () => void;
}) {
  if (families.length === 0) return <p className="text-xs text-slate-400">No Family groups found.</p>;
  return (
    <div className="space-y-2.5">
      {families.map((f) => (
        <div key={f.id} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs">
          <div>
            <div className="font-bold text-white">
              {f.name} {f.is_suspended ? <span className="ml-1 rounded bg-red-500/20 px-1.5 py-0.5 text-[10px] text-red-300">SUSPENDED</span> : null}
            </div>
            <div className="text-slate-400">
              Members: {f.member_count} / {f.max_members} · Invite: {f.invite_code}
            </div>
          </div>
          <div className="flex gap-1.5">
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
      ))}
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
