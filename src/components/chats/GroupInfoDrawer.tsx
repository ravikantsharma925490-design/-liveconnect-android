import { useEffect, useState } from 'react';
import { X, Clock, BellOff, Users, UserPlus, LogOut, Eraser, Shield, Trash2 } from 'lucide-react';
import { apiRequest } from '../../lib/api';

export function GroupInfoDrawer({
  convId,
  myUserId,
  open,
  onClose,
  onUpdated,
  onLeftChat
}: {
  convId: string;
  myUserId: string;
  open: boolean;
  onClose: () => void;
  onUpdated: () => void;
  onLeftChat: () => void;
}) {
  const [info, setInfo] = useState<{
    id: string;
    type: 'direct' | 'group';
    name: string;
    disappearingSeconds: number;
    myRole: string;
    isMutedAlways: boolean;
    mutedUntil: string | null;
    members: Array<{ id: string; username: string; display_name: string; role: string; is_online: number }>;
  } | null>(null);
  const [groupName, setGroupName] = useState('');
  const [addUsername, setAddUsername] = useState('');
  const [statusMsg, setStatusMsg] = useState('');

  const loadInfo = async () => {
    try {
      const res = await apiRequest<{ info: any }>(`/api/chats/${convId}/info`);
      setInfo(res.info);
      setGroupName(res.info?.name || '');
    } catch {}
  };

  useEffect(() => {
    if (open && convId) loadInfo();
  }, [open, convId]);

  if (!open || !info) return null;
  const isAdmin = info.myRole === 'admin';

  const updateChat = async (patch: Record<string, unknown>, msg: string) => {
    await apiRequest(`/api/chats/${convId}`, { method: 'PATCH', body: patch });
    setStatusMsg(msg);
    loadInfo();
    onUpdated();
  };

  const addMemberBySearch = async () => {
    if (!addUsername.trim()) return;
    try {
      const res = await apiRequest<{ users: Array<{ id: string; username: string }> }>(
        `/api/users/search?q=${encodeURIComponent(addUsername.replace(/^@/, ''))}`
      );
      const found = res.users?.[0];
      if (!found) {
        setStatusMsg('User not found.');
        return;
      }
      await apiRequest(`/api/chats/${convId}/members`, { method: 'POST', body: { userId: found.id, action: 'add' } });
      setAddUsername('');
      setStatusMsg(`Added @${found.username}`);
      loadInfo();
      onUpdated();
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : 'Unable to add member');
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-black/65 backdrop-blur-sm">
      <div className="lc-scroll flex h-full w-full max-w-sm flex-col overflow-y-auto border-l border-slate-800 bg-slate-950 p-5 text-slate-100 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <h3 className="text-base font-bold text-white">
            {info.type === 'group' ? 'Group Info & Controls' : 'Chat Info & Privacy'}
          </h3>
          <button type="button" onClick={onClose} aria-label="Close drawer" className="rounded-lg p-1 text-slate-400 hover:text-white">
            <X size={18} />
          </button>
        </div>

        {statusMsg && (
          <div className="mt-3 rounded-xl border border-blue-500/30 bg-blue-950/30 px-3 py-2 text-xs text-blue-200">
            {statusMsg}
          </div>
        )}

        <div className="mt-4 space-y-5">
          {info.type === 'group' && (
            <div className="space-y-2">
              <label className="text-xs font-semibold text-slate-400">Group Name</label>
              <div className="flex gap-2">
                <input
                  value={groupName}
                  onChange={(e) => setGroupName(e.target.value)}
                  disabled={!isAdmin}
                  className="flex-1 rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white disabled:opacity-60"
                />
                {isAdmin && (
                  <button
                    type="button"
                    onClick={() => updateChat({ name: groupName }, 'Group renamed.')}
                    className="rounded-xl bg-blue-600 px-3 py-2 text-xs font-semibold text-white"
                  >
                    Save
                  </button>
                )}
              </div>
            </div>
          )}

          {/* Disappearing Messages */}
          <div className="rounded-xl border border-slate-800 bg-slate-900/60 p-3.5">
            <div className="flex items-center gap-2 text-xs font-bold text-white">
              <Clock size={14} className="text-blue-400" /> Disappearing Messages
            </div>
            <div className="mt-2 grid grid-cols-2 gap-1.5">
              {[
                { label: 'Off', sec: 0 },
                { label: '24 hours', sec: 86400 },
                { label: '7 days', sec: 604800 },
                { label: '90 days', sec: 7776000 }
              ].map((opt) => (
                <button
                  key={opt.sec}
                  type="button"
                  onClick={() => updateChat({ disappearingSeconds: opt.sec }, `Disappearing timer: ${opt.label}`)}
                  className={`rounded-lg border px-2.5 py-1.5 text-xs font-semibold ${
                    info.disappearingSeconds === opt.sec
                      ? 'border-blue-500 bg-blue-600/25 text-white'
                      : 'border-slate-800 bg-slate-950 text-slate-300'
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
          </div>

          {/* Mute Controls */}
          <div className="rounded-xl border border-slate-800 bg-slate-900/60 p-3.5">
            <div className="flex items-center gap-2 text-xs font-bold text-white">
              <BellOff size={14} className="text-amber-400" /> Mute Notifications
            </div>
            <div className="mt-2 grid grid-cols-2 gap-1.5">
              {[
                { label: 'Unmuted', mins: 0 },
                { label: '1 hour', mins: 60 },
                { label: '8 hours', mins: 480 },
                { label: 'Always', mins: -1 }
              ].map((opt) => (
                <button
                  key={opt.mins}
                  type="button"
                  onClick={() => updateChat({ muteMinutes: opt.mins }, `Notifications: ${opt.label}`)}
                  className="rounded-lg border border-slate-800 bg-slate-950 px-2.5 py-1.5 text-xs font-semibold text-slate-200 hover:border-blue-500"
                >
                  {opt.label}
                </button>
              ))}
            </div>
          </div>

          {/* Group Members */}
          <div className="rounded-xl border border-slate-800 bg-slate-900/60 p-3.5">
            <div className="flex items-center gap-2 text-xs font-bold text-white">
              <Users size={14} className="text-indigo-400" /> Members ({info.members.length})
            </div>
            {info.type === 'group' && isAdmin && (
              <div className="mt-2 flex gap-1.5">
                <input
                  value={addUsername}
                  onChange={(e) => setAddUsername(e.target.value)}
                  placeholder="Add @username..."
                  className="flex-1 rounded-lg border border-slate-800 bg-slate-950 px-2.5 py-1.5 text-xs text-white"
                />
                <button
                  type="button"
                  onClick={addMemberBySearch}
                  className="flex items-center gap-1 rounded-lg bg-blue-600 px-2.5 py-1.5 text-xs font-semibold text-white"
                >
                  <UserPlus size={12} /> Add
                </button>
              </div>
            )}
            <div className="mt-3 space-y-2">
              {info.members.map((m) => (
                <div key={m.id} className="flex items-center justify-between rounded-lg bg-slate-950 px-3 py-2 text-xs">
                  <div>
                    <div className="font-semibold text-white">
                      {m.display_name} {m.id === myUserId ? '(You)' : ''}
                    </div>
                    <div className="text-[11px] text-slate-400">
                      @{m.username} · {m.role}
                    </div>
                  </div>
                  {info.type === 'group' && isAdmin && m.id !== myUserId && (
                    <div className="flex gap-1.5">
                      <button
                        type="button"
                        onClick={async () => {
                          await apiRequest(`/api/chats/${convId}/members`, {
                            method: 'POST',
                            body: { userId: m.id, action: m.role === 'admin' ? 'demote' : 'promote' }
                          });
                          loadInfo();
                        }}
                        title="Toggle admin"
                        className="rounded border border-slate-700 px-1.5 py-0.5 text-[10px] text-blue-300"
                      >
                        <Shield size={11} />
                      </button>
                      <button
                        type="button"
                        onClick={async () => {
                          await apiRequest(`/api/chats/${convId}/members/${m.id}`, { method: 'DELETE' });
                          loadInfo();
                        }}
                        title="Remove member"
                        className="rounded border border-slate-700 px-1.5 py-0.5 text-[10px] text-red-400"
                      >
                        <Trash2 size={11} />
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          </div>

          <div className="space-y-2 border-t border-slate-800 pt-4">
            <button
              type="button"
              onClick={async () => {
                await apiRequest(`/api/chats/${convId}/clear`, { method: 'POST' });
                setStatusMsg('Chat history cleared for you.');
                onUpdated();
                onClose();
              }}
              className="flex w-full items-center justify-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 py-2 text-xs font-semibold text-slate-200 hover:bg-slate-800"
            >
              <Eraser size={14} /> Clear Chat For Me
            </button>
            {info.type === 'group' && (
              <button
                type="button"
                onClick={async () => {
                  await apiRequest(`/api/chats/${convId}/members/${myUserId}`, { method: 'DELETE' });
                  onLeftChat();
                  onClose();
                }}
                className="flex w-full items-center justify-center gap-1.5 rounded-xl bg-red-600/20 py-2 text-xs font-semibold text-red-300 hover:bg-red-600/30"
              >
                <LogOut size={14} /> Leave Group
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
