import React, { useEffect, useState } from 'react';
import {
  X,
  Bell,
  Mic,
  Video,
  ShieldCheck,
  AlertTriangle,
  BadgeCheck,
  LifeBuoy,
  Ban,
  HelpCircle,
  Lock,
  KeyRound,
  Fingerprint,
  Sparkles,
  Trash2,
  Send,
  FileText,
  ExternalLink,
  CheckCircle2,
  Volume2,
  UserX
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { BUBBLE_STYLES } from '../../lib/chatBubbles';
import {
  playMessageSound,
  setMessageAlertsEnabledCache,
  setSoundAlertsEnabledCache
} from '../../lib/soundAlerts';
import type { AuthUser, Profile, SupportTicket } from '../../lib/types';
import { ToggleSwitch, UserAvatar, VerifiedBadge } from '../common/UiPrimitives';
import { ActiveSessionsAndAlertsPanel, OfficialSocialHandlesCard } from '../settings/SecurityExtraPanels';

function ModalShell({
  title,
  subtitle,
  onClose,
  children,
  maxWidth = 'max-w-lg'
}: {
  title: string;
  subtitle?: string;
  onClose: () => void;
  children: React.ReactNode;
  maxWidth?: string;
}) {
  return (
    <div className="fixed inset-0 z-[65] flex items-center justify-center bg-black/60 p-3 backdrop-blur-sm sm:p-6">
      <div
        className={`flex max-h-[88vh] w-full ${maxWidth} flex-col overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-2xl dark:border-neutral-800 dark:bg-neutral-900`}
      >
        <div className="flex items-center justify-between border-b border-neutral-200 px-5 py-4 dark:border-neutral-800">
          <div>
            <h3 className="text-base font-bold text-neutral-900 dark:text-white">{title}</h3>
            {subtitle && <p className="text-xs text-neutral-500 dark:text-neutral-400">{subtitle}</p>}
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={18} />
          </button>
        </div>
        <div className="flex-1 overflow-y-auto p-5">{children}</div>
      </div>
    </div>
  );
}

export function EditProfileModal({
  profile,
  onClose,
  onSaved,
  onNotify
}: {
  profile: Profile | null;
  onClose: () => void;
  onSaved: (p: Profile) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [displayName, setDisplayName] = useState(profile?.display_name || '');
  const [bio, setBio] = useState(profile?.bio || '');
  const [country, setCountry] = useState(profile?.country || '');
  const [gender, setGender] = useState(profile?.gender || '');
  const [avatarUrl, setAvatarUrl] = useState(profile?.avatar_url || '');
  const [saving, setSaving] = useState(false);

  const uploadAvatar = async (file: File | undefined) => {
    if (!file) return;
    try {
      const { uploadMediaFile } = await import('../../lib/mediaUpload');
      const res = await uploadMediaFile({ file, fileName: file.name, category: 'profile' });
      setAvatarUrl(res.url);
      onNotify?.('Profile photo uploaded', 'success');
    } catch (err) {
      onNotify?.(err instanceof Error ? err.message : 'Upload failed', 'error');
    }
  };

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
        method: 'PATCH',
        body: {
          display_name: displayName.trim(),
          bio: bio.trim(),
          country: country.trim(),
          gender: gender.trim(),
          avatar_url: avatarUrl || null
        }
      });
      onSaved(res.profile);
      onNotify?.('Profile updated', 'success');
      onClose();
    } catch (err) {
      onNotify?.(err instanceof Error ? err.message : 'Save failed', 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <ModalShell title="Edit Profile" subtitle="Update how friends see you on LiveConnect" onClose={onClose}>
      <form onSubmit={save} className="space-y-4">
        <div className="flex items-center gap-4">
          <UserAvatar src={avatarUrl} name={displayName || profile?.username} size="xl" />
          <label className="cursor-pointer rounded-2xl border border-neutral-200 bg-neutral-50 px-4 py-2 text-xs font-bold text-neutral-700 hover:bg-neutral-100 dark:border-neutral-700 dark:bg-neutral-800 dark:text-neutral-200">
            Change Photo
            <input type="file" accept="image/*" className="hidden" onChange={(e) => void uploadAvatar(e.target.files?.[0])} />
          </label>
        </div>
        <div>
          <label className="mb-1 block text-xs font-semibold text-neutral-600 dark:text-neutral-300">Display Name</label>
          <input
            required
            value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
            className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
          />
        </div>
        <div>
          <label className="mb-1 block text-xs font-semibold text-neutral-600 dark:text-neutral-300">Bio</label>
          <textarea
            rows={3}
            value={bio}
            onChange={(e) => setBio(e.target.value)}
            className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 p-3 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
          />
        </div>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-600 dark:text-neutral-300">Country</label>
            <input
              value={country}
              onChange={(e) => setCountry(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
          </div>
          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-600 dark:text-neutral-300">Gender</label>
            <select
              value={gender}
              onChange={(e) => setGender(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            >
              <option value="">Prefer not to say</option>
              <option value="male">Male</option>
              <option value="female">Female</option>
              <option value="other">Other</option>
            </select>
          </div>
        </div>
        <button
          type="submit"
          disabled={saving}
          className="w-full rounded-2xl bg-blue-600 py-3 text-sm font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500 disabled:opacity-60"
        >
          {saving ? 'Saving...' : 'Save Changes'}
        </button>
      </form>
    </ModalShell>
  );
}

export function FollowsListModal({
  mode,
  onClose
}: {
  mode: 'followers' | 'following';
  onClose: () => void;
}) {
  const [users, setUsers] = useState<Profile[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    apiRequest<{ users: Profile[] }>('/api/users/search?q=')
      .then((res) => {
        const list = res.users || [];
        setUsers(mode === 'followers' ? list.filter((u) => u.followsYou) : list.filter((u) => u.isFollowing));
      })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [mode]);

  return (
    <ModalShell title={mode === 'followers' ? 'Followers' : 'Following'} onClose={onClose} maxWidth="max-w-md">
      {loading ? (
        <div className="py-10 text-center text-xs text-neutral-500">Loading...</div>
      ) : users.length === 0 ? (
        <div className="py-10 text-center text-xs text-neutral-500">
          No {mode} to show yet.
        </div>
      ) : (
        <div className="space-y-2.5">
          {users.map((u) => (
            <div key={u.id} className="flex items-center gap-3 rounded-2xl border border-neutral-200 p-3 dark:border-neutral-800">
              <UserAvatar src={u.avatar_url} name={u.display_name} size="sm" online={Boolean(u.is_online)} />
              <div className="min-w-0 flex-1">
                <div className="flex items-center gap-1 truncate text-sm font-bold text-neutral-900 dark:text-white">
                  {u.display_name} {u.is_verified && <VerifiedBadge size={13} />}
                </div>
                <div className="truncate text-xs text-neutral-500">@{u.username}</div>
              </div>
            </div>
          ))}
        </div>
      )}
    </ModalShell>
  );
}

export function NotificationsModal({
  onClose,
  onNotify
}: {
  onClose: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [prefs, setPrefs] = useState({
    messages: true,
    calls: true,
    families: true,
    follows: true,
    announcements: true,
    soundEnabled: true
  });

  useEffect(() => {
    apiRequest<{ preferences?: typeof prefs }>('/api/notifications/preferences')
      .then((res) => {
        if (res.preferences) setPrefs({ ...prefs, ...res.preferences });
      })
      .catch(() => {});
  }, []);

  const updatePref = async (key: keyof typeof prefs, val: boolean) => {
    const next = { ...prefs, [key]: val };
    setPrefs(next);
    if (key === 'soundEnabled') setSoundAlertsEnabledCache(val);
    if (key === 'messages') setMessageAlertsEnabledCache(val);
    await apiRequest('/api/notifications/preferences', { method: 'PUT', body: next }).catch(() => {});
    onNotify?.('Notification preference saved', 'success');
  };

  return (
    <ModalShell title="Notifications & Sounds" subtitle="Control push alerts, ringtones, and message sounds" onClose={onClose}>
      <div className="space-y-3">
        {[
          { key: 'messages' as const, label: 'Message Alerts', desc: 'Direct & group chat notifications' },
          { key: 'calls' as const, label: 'Call Ringtones & Alerts', desc: 'Incoming audio & video call alerts' },
          { key: 'families' as const, label: 'Family Updates', desc: 'Check-ins, polls, and Family messages' },
          { key: 'follows' as const, label: 'Follow Requests', desc: 'New followers and accepted requests' },
          { key: 'announcements' as const, label: 'Official Broadcasts', desc: 'LiveConnect safety & news updates' },
          { key: 'soundEnabled' as const, label: 'Message Alert Sound', desc: 'Play soft chime on incoming messages' }
        ].map((item) => (
          <div key={item.key} className="flex items-center justify-between gap-3 rounded-2xl border border-neutral-200 p-3.5 dark:border-neutral-800">
            <div>
              <div className="text-sm font-bold text-neutral-900 dark:text-white">{item.label}</div>
              <div className="text-xs text-neutral-500 dark:text-neutral-400">{item.desc}</div>
            </div>
            <ToggleSwitch checked={prefs[item.key]} onChange={(v) => void updatePref(item.key, v)} label={item.label} />
          </div>
        ))}
        <button
          type="button"
          onClick={() => {
            playMessageSound();
            onNotify?.('Played test alert chime', 'info');
          }}
          className="flex w-full items-center justify-center gap-2 rounded-2xl border border-neutral-200 py-2.5 text-xs font-bold text-neutral-700 hover:bg-neutral-50 dark:border-neutral-700 dark:text-neutral-200 dark:hover:bg-neutral-800"
        >
          <Volume2 size={15} /> Test Alert Sound
        </button>
      </div>
    </ModalShell>
  );
}

export function PermissionsModal({ onClose }: { onClose: () => void }) {
  const [micStatus, setMicStatus] = useState('Not tested');
  const [camStatus, setCamStatus] = useState('Not tested');
  const [micEnabled, setMicEnabled] = useState(true);
  const [camEnabled, setCamEnabled] = useState(true);

  const testDevice = async (kind: 'mic' | 'cam') => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia(kind === 'mic' ? { audio: true } : { video: true });
      stream.getTracks().forEach((t) => t.stop());
      if (kind === 'mic') setMicStatus('Working (granted)');
      else setCamStatus('Working (granted)');
    } catch {
      if (kind === 'mic') setMicStatus('Denied or unavailable');
      else setCamStatus('Denied or unavailable');
    }
  };

  return (
    <ModalShell title="Permissions" subtitle="Manage microphone and camera access for calls" onClose={onClose}>
      <div className="space-y-3">
        <div className="rounded-2xl border border-neutral-200 p-4 dark:border-neutral-800">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-3">
              <Mic size={18} className="text-blue-600 dark:text-blue-400" />
              <div>
                <div className="text-sm font-bold text-neutral-900 dark:text-white">Microphone</div>
                <div className="text-xs text-neutral-500">Status: {micStatus}</div>
              </div>
            </div>
            <ToggleSwitch checked={micEnabled} onChange={setMicEnabled} label="Microphone" />
          </div>
          <button
            type="button"
            onClick={() => void testDevice('mic')}
            className="mt-3 rounded-xl bg-blue-50 px-3 py-1.5 text-xs font-bold text-blue-600 dark:bg-blue-950/60 dark:text-blue-400"
          >
            Test Microphone
          </button>
        </div>

        <div className="rounded-2xl border border-neutral-200 p-4 dark:border-neutral-800">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-3">
              <Video size={18} className="text-indigo-600 dark:text-indigo-400" />
              <div>
                <div className="text-sm font-bold text-neutral-900 dark:text-white">Camera</div>
                <div className="text-xs text-neutral-500">Status: {camStatus}</div>
              </div>
            </div>
            <ToggleSwitch checked={camEnabled} onChange={setCamEnabled} label="Camera" />
          </div>
          <button
            type="button"
            onClick={() => void testDevice('cam')}
            className="mt-3 rounded-xl bg-indigo-50 px-3 py-1.5 text-xs font-bold text-indigo-600 dark:bg-indigo-950/60 dark:text-indigo-400"
          >
            Test Camera
          </button>
        </div>
      </div>
    </ModalShell>
  );
}

export function AccountStatusModal({ user, onClose }: { user: AuthUser | null; onClose: () => void }) {
  const strikes = Number(user?.strike_count || 0);
  const goodStanding = user?.status === 'active' && strikes === 0;
  return (
    <ModalShell title="Account Status & Strikes" onClose={onClose} maxWidth="max-w-md">
      <div className={`rounded-2xl border p-4 ${goodStanding ? 'border-emerald-200 bg-emerald-50 dark:border-emerald-800/60 dark:bg-emerald-950/40' : 'border-amber-200 bg-amber-50 dark:border-amber-800/60 dark:bg-amber-950/40'}`}>
        <div className="flex items-center gap-2.5">
          {goodStanding ? (
            <ShieldCheck size={22} className="text-emerald-600 dark:text-emerald-400" />
          ) : (
            <AlertTriangle size={22} className="text-amber-600 dark:text-amber-400" />
          )}
          <div>
            <div className="text-sm font-bold capitalize text-neutral-900 dark:text-white">
              Status: {user?.status || 'active'}
            </div>
            <div className="text-xs text-neutral-600 dark:text-neutral-300">
              Strikes on record: {strikes} / 3
            </div>
          </div>
        </div>
      </div>
      <p className="mt-3 text-xs leading-relaxed text-neutral-500 dark:text-neutral-400">
        Accounts with 0 strikes have full access to chats, calls, Family groups, and discovery. Repeated safety violations may trigger restrictions.
      </p>
    </ModalShell>
  );
}

export function RequestVerificationModal({
  onClose,
  onSubmitted,
  onNotify
}: {
  onClose: () => void;
  onSubmitted: (status: string) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [reason, setReason] = useState('');
  const [links, setLinks] = useState('');
  const [sending, setSending] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSending(true);
    try {
      await apiRequest('/api/verification-requests', {
        method: 'POST',
        body: { reason: reason.trim(), proofLinks: links.trim() }
      });
      onSubmitted('pending');
      onNotify?.('Verification request submitted', 'success');
      onClose();
    } catch (err) {
      onNotify?.(err instanceof Error ? err.message : 'Unable to submit request', 'error');
    } finally {
      setSending(false);
    }
  };

  return (
    <ModalShell title="Request Verification Badge" subtitle="Confirm authenticity for your public account" onClose={onClose}>
      <form onSubmit={submit} className="space-y-3">
        <textarea
          required
          rows={3}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          placeholder="Tell our team why your account should be verified..."
          className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 p-3 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
        />
        <input
          value={links}
          onChange={(e) => setLinks(e.target.value)}
          placeholder="Optional website or social proof link"
          className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
        />
        <button type="submit" disabled={sending} className="flex w-full items-center justify-center gap-1.5 rounded-2xl bg-blue-600 py-2.5 text-sm font-bold text-white">
          <BadgeCheck size={16} /> {sending ? 'Submitting...' : 'Submit Verification Request'}
        </button>
      </form>
    </ModalShell>
  );
}

export function SupportTicketsModal({ onClose }: { onClose: () => void }) {
  const [tickets, setTickets] = useState<SupportTicket[]>([]);
  const [subject, setSubject] = useState('');
  const [message, setMessage] = useState('');
  const [notice, setNotice] = useState('');

  const load = () => {
    apiRequest<{ tickets: SupportTicket[] }>('/api/support/tickets')
      .then((res) => setTickets(res.tickets || []))
      .catch(() => {});
  };

  useEffect(() => {
    load();
  }, []);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    await apiRequest('/api/support/tickets', { method: 'POST', body: { category: 'general', subject, message } });
    setSubject('');
    setMessage('');
    setNotice('Ticket submitted!');
    load();
  };

  return (
    <ModalShell title="Support Tickets" subtitle="Direct help from the LiveConnect team" onClose={onClose}>
      <form onSubmit={submit} className="space-y-2.5 rounded-2xl border border-neutral-200 bg-neutral-50 p-3.5 dark:border-neutral-800 dark:bg-neutral-950">
        <input required value={subject} onChange={(e) => setSubject(e.target.value)} placeholder="Subject" className="w-full rounded-xl border border-neutral-200 bg-white px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-900 dark:text-white" />
        <textarea required rows={2} value={message} onChange={(e) => setMessage(e.target.value)} placeholder="Describe your issue..." className="w-full rounded-xl border border-neutral-200 bg-white p-2.5 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-900 dark:text-white" />
        {notice && <div className="flex items-center gap-1 text-xs text-emerald-600"><CheckCircle2 size={13} /> {notice}</div>}
        <button type="submit" className="flex w-full items-center justify-center gap-1.5 rounded-xl bg-blue-600 py-2 text-xs font-bold text-white">
          <Send size={13} /> New Ticket
        </button>
      </form>
      <div className="mt-4 space-y-2.5">
        {tickets.length === 0 ? (
          <div className="py-6 text-center text-xs text-neutral-500">No tickets yet.</div>
        ) : (
          tickets.map((t) => (
            <div key={t.id} className="rounded-2xl border border-neutral-200 p-3.5 text-xs dark:border-neutral-800">
              <div className="flex items-center justify-between gap-2">
                <span className="font-bold text-neutral-900 dark:text-white">{t.subject}</span>
                <span className="rounded-full bg-blue-50 px-2 py-0.5 text-[10px] font-bold uppercase text-blue-600 dark:bg-blue-950 dark:text-blue-300">{t.status}</span>
              </div>
              <p className="mt-1 text-neutral-600 dark:text-neutral-400">{t.message}</p>
            </div>
          ))
        )}
      </div>
    </ModalShell>
  );
}

export function BlockedUsersModal({
  onClose,
  onCountChange,
  onNotify
}: {
  onClose: () => void;
  onCountChange: (count: number) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [blocks, setBlocks] = useState<Array<{ id: string; username: string; display_name: string; avatar_url?: string | null }>>([]);

  const load = async () => {
    try {
      const res = await apiRequest<{ blocks: typeof blocks }>('/api/blocks');
      const list = res.blocks || [];
      setBlocks(list);
      onCountChange(list.length);
    } catch {}
  };

  useEffect(() => {
    void load();
  }, []);

  const unblock = async (id: string) => {
    await apiRequest(`/api/blocks/${id}`, { method: 'DELETE' });
    onNotify?.('Account unblocked', 'info');
    void load();
  };

  return (
    <ModalShell title="Blocked Accounts" subtitle="Users you have blocked cannot message or call you" onClose={onClose} maxWidth="max-w-md">
      {blocks.length === 0 ? (
        <div className="py-10 text-center text-xs text-neutral-500">
          <UserX size={28} className="mx-auto mb-2 text-neutral-300 dark:text-neutral-700" />
          No blocked accounts.
        </div>
      ) : (
        <div className="space-y-2.5">
          {blocks.map((b) => (
            <div key={b.id} className="flex items-center justify-between gap-3 rounded-2xl border border-neutral-200 p-3 dark:border-neutral-800">
              <div className="flex min-w-0 items-center gap-2.5">
                <UserAvatar src={b.avatar_url} name={b.display_name} size="sm" />
                <div className="min-w-0">
                  <div className="truncate text-sm font-bold text-neutral-900 dark:text-white">{b.display_name}</div>
                  <div className="truncate text-xs text-neutral-500">@{b.username}</div>
                </div>
              </div>
              <button
                type="button"
                onClick={() => void unblock(b.id)}
                className="rounded-xl border border-neutral-200 px-3 py-1.5 text-xs font-bold text-neutral-700 hover:bg-neutral-100 dark:border-neutral-700 dark:text-neutral-200"
              >
                Unblock
              </button>
            </div>
          ))}
        </div>
      )}
    </ModalShell>
  );
}

export function HelpCenterModal({
  onClose,
  onNavigateRoute,
  onOpenSupport
}: {
  onClose: () => void;
  onNavigateRoute: (path: string) => void;
  onOpenSupport: () => void;
}) {
  return (
    <ModalShell title="Help Center & Privacy" subtitle="FAQs, legal policies, and contact support" onClose={onClose}>
      <div className="space-y-4 text-xs">
        <div className="space-y-2 rounded-2xl border border-neutral-200 bg-neutral-50 p-4 dark:border-neutral-800 dark:bg-neutral-950">
          <div className="flex items-center gap-1.5 font-bold text-neutral-900 dark:text-white">
            <HelpCircle size={15} className="text-blue-600" /> Quick FAQs
          </div>
          <p className="text-neutral-600 dark:text-neutral-300"><strong>Private accounts:</strong> Approve follow requests before someone can view your updates.</p>
          <p className="text-neutral-600 dark:text-neutral-300"><strong>Calls:</strong> Audio &amp; video calls use encrypted P2P WebRTC and are never recorded.</p>
          <p className="text-neutral-600 dark:text-neutral-300"><strong>Support email:</strong> support@liveconnect.app</p>
        </div>

        <div className="grid gap-2">
          <button
            type="button"
            onClick={() => {
              onClose();
              onNavigateRoute('/terms');
            }}
            className="flex items-center justify-between rounded-2xl border border-neutral-200 px-4 py-3 font-semibold text-neutral-800 hover:bg-neutral-50 dark:border-neutral-800 dark:text-neutral-200 dark:hover:bg-neutral-800"
          >
            <span className="flex items-center gap-2"><FileText size={15} /> Terms of Use</span>
            <ExternalLink size={14} />
          </button>
          <button
            type="button"
            onClick={() => {
              onClose();
              onNavigateRoute('/privacy');
            }}
            className="flex items-center justify-between rounded-2xl border border-neutral-200 px-4 py-3 font-semibold text-neutral-800 hover:bg-neutral-50 dark:border-neutral-800 dark:text-neutral-200 dark:hover:bg-neutral-800"
          >
            <span className="flex items-center gap-2"><Lock size={15} /> Privacy Policy</span>
            <ExternalLink size={14} />
          </button>
          <button
            type="button"
            onClick={() => {
              onClose();
              onOpenSupport();
            }}
            className="flex items-center justify-between rounded-2xl border border-neutral-200 px-4 py-3 font-semibold text-neutral-800 hover:bg-neutral-50 dark:border-neutral-800 dark:text-neutral-200 dark:hover:bg-neutral-800"
          >
            <span className="flex items-center gap-2"><LifeBuoy size={15} /> Contact Support</span>
            <ExternalLink size={14} />
          </button>
          <button
            type="button"
            onClick={() => {
              onClose();
              onNavigateRoute('/delete-account');
            }}
            className="flex items-center justify-between rounded-2xl border border-red-200 bg-red-50 px-4 py-3 font-semibold text-red-700 hover:bg-red-100 dark:border-red-900/50 dark:bg-red-950/40 dark:text-red-300"
          >
            <span className="flex items-center gap-2"><Trash2 size={15} /> Delete Account</span>
            <ExternalLink size={14} />
          </button>
        </div>

        <OfficialSocialHandlesCard />
      </div>
    </ModalShell>
  );
}

export function SettingsPrivacyPanel({
  profile,
  onClose,
  onProfileUpdated,
  onNavigateRoute,
  onNotify
}: {
  profile: Profile | null;
  onClose: () => void;
  onProfileUpdated: (p: Profile) => void;
  onNavigateRoute: (path: string) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [secState, setSecState] = useState<{
    twoStepEnabled: boolean;
    backupCodesCount: number;
    passkeys: Array<{ id: string; label?: string }>;
    alerts: Array<{ id: string; title: string; detail: string; created_at: string }>;
  }>({ twoStepEnabled: false, backupCodesCount: 0, passkeys: [], alerts: [] });

  const [curPw, setCurPw] = useState('');
  const [newPw, setNewPw] = useState('');
  const [pwMsg, setPwMsg] = useState('');
  const [backupCodes, setBackupCodes] = useState<string[]>([]);
  const [bubbleStyle, setBubbleStyle] = useState(profile?.bubble_style || 'default');

  const loadSec = () => {
    apiRequest<any>('/api/security/state')
      .then((res) => {
        setSecState({
          twoStepEnabled: Boolean(res.twoStepEnabled),
          backupCodesCount: Number(res.backupCodesCount || 0),
          passkeys: res.passkeys || [],
          alerts: res.alerts || []
        });
      })
      .catch(() => {});
  };

  useEffect(() => {
    loadSec();
  }, []);

  const saveBubble = async (id: string) => {
    setBubbleStyle(id);
    try {
      const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
        method: 'PATCH',
        body: { bubble_style: id }
      });
      onProfileUpdated(res.profile);
      onNotify?.('Chat bubble style updated', 'success');
    } catch {}
  };

  const togglePrivacy = async (patch: Record<string, boolean>) => {
    try {
      const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', { method: 'PATCH', body: patch });
      onProfileUpdated(res.profile);
      onNotify?.('Privacy setting updated', 'success');
    } catch {}
  };

  const changePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setPwMsg('');
    try {
      await apiRequest('/api/security/change-password', {
        method: 'POST',
        body: { currentPassword: curPw, newPassword: newPw }
      });
      setCurPw('');
      setNewPw('');
      setPwMsg('Password updated successfully.');
    } catch (err) {
      setPwMsg(err instanceof Error ? err.message : 'Unable to change password.');
    }
  };

  const generateCodes = async () => {
    try {
      const res = await apiRequest<{ codes: string[] }>('/api/security/backup-codes/generate', { method: 'POST' });
      setBackupCodes(res.codes || []);
      loadSec();
    } catch {}
  };

  return (
    <div className="fixed inset-0 z-[65] flex justify-end bg-black/60 backdrop-blur-sm">
      <div className="flex h-full w-full max-w-lg flex-col bg-neutral-50 shadow-2xl dark:bg-neutral-950">
        <div className="flex items-center justify-between border-b border-neutral-200 bg-white px-5 py-4 dark:border-neutral-800 dark:bg-neutral-900">
          <div>
            <h2 className="text-base font-bold text-neutral-900 dark:text-white">Settings &amp; Privacy</h2>
            <p className="text-xs text-neutral-500">Account security, bubble style, privacy &amp; danger zone</p>
          </div>
          <button type="button" onClick={onClose} aria-label="Close settings" className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800">
            <X size={18} />
          </button>
        </div>

        <div className="flex-1 space-y-5 overflow-y-auto p-5">
          {/* Chat Bubble Style Picker */}
          <section className="rounded-3xl border border-neutral-200 bg-white p-4 dark:border-neutral-800 dark:bg-neutral-900">
            <div className="mb-3 flex items-center gap-2 text-sm font-bold text-neutral-900 dark:text-white">
              <Sparkles size={16} className="text-blue-600" /> Chat Bubble Style
            </div>
            <div className="grid grid-cols-3 gap-2 sm:grid-cols-4">
              {BUBBLE_STYLES.slice(0, 16).map((b) => (
                <button
                  key={b.id}
                  type="button"
                  onClick={() => void saveBubble(b.id)}
                  className={`rounded-2xl border px-2 py-2 text-[11px] font-semibold transition ${
                    bubbleStyle === b.id
                      ? 'border-blue-600 bg-blue-50 text-blue-700 dark:bg-blue-950/60 dark:text-blue-300'
                      : 'border-neutral-200 text-neutral-600 hover:bg-neutral-50 dark:border-neutral-700 dark:text-neutral-300'
                  }`}
                >
                  {b.name}
                </button>
              ))}
            </div>
          </section>

          {/* Privacy Toggles */}
          <section className="space-y-3 rounded-3xl border border-neutral-200 bg-white p-4 dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Privacy Controls</h3>
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-neutral-700 dark:text-neutral-300">Private Account</span>
              <ToggleSwitch checked={Boolean(profile?.is_private)} onChange={(v) => void togglePrivacy({ is_private: v })} label="Private Account" />
            </div>
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-neutral-700 dark:text-neutral-300">Show in Friend Suggestions</span>
              <ToggleSwitch checked={profile?.findFriendsEnabled !== false} onChange={(v) => void togglePrivacy({ findFriendsEnabled: v })} label="Friend suggestions" />
            </div>
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-neutral-700 dark:text-neutral-300">Use My Location (Nearby)</span>
              <ToggleSwitch checked={Boolean(profile?.useMyLocation)} onChange={(v) => void togglePrivacy({ useMyLocation: v })} label="Use my location" />
            </div>
          </section>

          {/* Change Password */}
          <form onSubmit={changePassword} className="space-y-2.5 rounded-3xl border border-neutral-200 bg-white p-4 dark:border-neutral-800 dark:bg-neutral-900">
            <div className="flex items-center gap-2 text-sm font-bold text-neutral-900 dark:text-white">
              <Lock size={16} className="text-blue-600" /> Change Password
            </div>
            <input required type="password" value={curPw} onChange={(e) => setCurPw(e.target.value)} placeholder="Current password" className="w-full rounded-xl border border-neutral-200 bg-neutral-50 px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white" />
            <input required type="password" minLength={6} value={newPw} onChange={(e) => setNewPw(e.target.value)} placeholder="New password (min 6 chars)" className="w-full rounded-xl border border-neutral-200 bg-neutral-50 px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white" />
            {pwMsg && <p className="text-xs text-blue-600 dark:text-blue-400">{pwMsg}</p>}
            <button type="submit" className="w-full rounded-xl bg-blue-600 py-2 text-xs font-bold text-white">Update Password</button>
          </form>

          {/* 2-Step, Backup Codes & Passkeys */}
          <section className="space-y-3 rounded-3xl border border-neutral-200 bg-white p-4 dark:border-neutral-800 dark:bg-neutral-900">
            <div className="flex items-center gap-2 text-sm font-bold text-neutral-900 dark:text-white">
              <KeyRound size={16} className="text-emerald-600" /> 2-Step Verification &amp; Passkeys
            </div>
            <div className="flex items-center justify-between text-xs">
              <span className="text-neutral-600 dark:text-neutral-400">TOTP 2-Step Status</span>
              <span className={`rounded-full px-2.5 py-0.5 font-bold ${secState.twoStepEnabled ? 'bg-emerald-100 text-emerald-700' : 'bg-neutral-100 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300'}`}>
                {secState.twoStepEnabled ? 'Enabled' : 'Not enabled'}
              </span>
            </div>
            <div className="flex items-center justify-between text-xs">
              <span className="text-neutral-600 dark:text-neutral-400">Backup Codes Available</span>
              <button type="button" onClick={() => void generateCodes()} className="font-bold text-blue-600 hover:underline">
                Generate ({secState.backupCodesCount})
              </button>
            </div>
            {backupCodes.length > 0 && (
              <div className="grid grid-cols-2 gap-1.5 rounded-xl bg-neutral-100 p-2.5 font-mono text-[11px] dark:bg-neutral-950">
                {backupCodes.map((c) => (
                  <span key={c} className="text-neutral-900 dark:text-white">{c}</span>
                ))}
              </div>
            )}
            <div className="flex items-center justify-between text-xs">
              <span className="flex items-center gap-1.5 text-neutral-600 dark:text-neutral-400">
                <Fingerprint size={14} /> Registered Passkeys
              </span>
              <span className="font-bold text-neutral-900 dark:text-white">{secState.passkeys.length}</span>
            </div>
          </section>

          {/* Active Sessions & Security Alerts */}
          <ActiveSessionsAndAlertsPanel alerts={secState.alerts} />

          {/* Danger Zone */}
          <section className="rounded-3xl border border-red-200 bg-red-50/70 p-4 dark:border-red-900/50 dark:bg-red-950/25">
            <h3 className="text-sm font-bold text-red-700 dark:text-red-300">Danger Zone</h3>
            <p className="mt-1 text-xs text-red-600/80 dark:text-red-300/80">
              Permanently delete your LiveConnect account, profile, and message history.
            </p>
            <button
              type="button"
              onClick={() => {
                onClose();
                onNavigateRoute('/delete-account');
              }}
              className="mt-3 flex items-center gap-1.5 rounded-2xl bg-red-600 px-4 py-2 text-xs font-bold text-white hover:bg-red-500"
            >
              <Trash2 size={14} /> Delete Account
            </button>
          </section>
        </div>
      </div>
    </div>
  );
}
