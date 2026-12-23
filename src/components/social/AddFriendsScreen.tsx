import React, { useEffect, useState } from 'react';
import {
  X,
  UserPlus,
  UserCheck,
  Clock,
  Check,
  Contact,
  MapPin,
  Sparkles,
  MessageSquare,
  Phone,
  Video
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { getCurrentLocationSafe, readDeviceContactsSafe } from '../../lib/capacitorPlugins';
import type { Profile } from '../../lib/types';
import { UserAvatar, VerifiedBadge } from '../common/UiPrimitives';

export function AddFriendsScreen({
  open,
  onClose,
  onOpenChat,
  onStartCall,
  onNotify
}: {
  open: boolean;
  onClose: () => void;
  onOpenChat: (userId: string) => void;
  onStartCall: (userId: string, type: 'audio' | 'video') => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [requests, setRequests] = useState<Profile[]>([]);
  const [suggestions, setSuggestions] = useState<Profile[]>([]);
  const [matches, setMatches] = useState<Profile[]>([]);
  const [nearby, setNearby] = useState<Profile[]>([]);
  const [statusNote, setStatusNote] = useState('');
  const [busyContacts, setBusyContacts] = useState(false);
  const [busyNearby, setBusyNearby] = useState(false);

  const loadData = async () => {
    try {
      const [reqRes, sugRes] = await Promise.all([
        apiRequest<{ requests: Profile[] }>('/api/follow-requests'),
        apiRequest<{ suggestions: Profile[] }>('/api/users/suggestions')
      ]);
      setRequests(reqRes.requests || []);
      setSuggestions(sugRes.suggestions || []);
    } catch {}
  };

  useEffect(() => {
    if (open) loadData();
  }, [open]);

  if (!open) return null;

  const respondRequest = async (requesterId: string, accept: boolean) => {
    await apiRequest(`/api/follow-requests/${requesterId}/${accept ? 'accept' : 'reject'}`, { method: 'POST' });
    setRequests((prev) => prev.filter((r) => r.id !== requesterId));
    onNotify?.(accept ? 'Follow request accepted' : 'Request dismissed', accept ? 'success' : 'info');
  };

  const toggleFollow = async (u: Profile) => {
    if (u.isFollowing || u.requestPending) {
      await apiRequest(`/api/users/${u.id}/follow`, { method: 'DELETE' });
    } else {
      await apiRequest(`/api/users/${u.id}/follow`, { method: 'POST' });
    }
    loadData();
  };

  const dismissSuggestion = async (userId: string) => {
    await apiRequest(`/api/users/${userId}/dismiss-suggestion`, { method: 'POST' }).catch(() => {});
    setSuggestions((prev) => prev.filter((s) => s.id !== userId));
  };

  const syncContacts = async () => {
    setBusyContacts(true);
    setStatusNote('');
    try {
      const phones = await readDeviceContactsSafe();
      if (phones.length === 0) {
        setStatusNote('No contacts available. Grant Contacts permission on Android or try Find Nearby.');
      } else {
        const res = await apiRequest<{ matches: Profile[] }>('/api/friends/contacts-match', {
          method: 'POST',
          body: { phones }
        });
        setMatches(res.matches || []);
        setStatusNote(`Matched ${res.matches?.length || 0} friend(s) from your contacts.`);
      }
    } catch (err) {
      setStatusNote(err instanceof Error ? err.message : 'Unable to sync contacts.');
    } finally {
      setBusyContacts(false);
    }
  };

  const findNearby = async () => {
    setBusyNearby(true);
    setStatusNote('');
    try {
      const coords = await getCurrentLocationSafe();
      if (!coords) {
        setStatusNote('Location access was denied or unavailable.');
      } else {
        const res = await apiRequest<{ nearby: Profile[] }>('/api/friends/nearby', {
          method: 'POST',
          body: { lat: coords.latitude, lng: coords.longitude }
        });
        setNearby(res.nearby || []);
        setStatusNote(`Found ${res.nearby?.length || 0} user(s) nearby.`);
      }
    } catch (err) {
      setStatusNote(err instanceof Error ? err.message : 'Unable to load nearby users.');
    } finally {
      setBusyNearby(false);
    }
  };

  const renderPersonRow = (u: Profile, allowDismiss?: boolean) => (
    <div
      key={u.id}
      className="flex items-center justify-between gap-3 rounded-2xl border border-neutral-200 bg-white p-3 dark:border-neutral-800 dark:bg-neutral-900"
    >
      <div className="flex min-w-0 items-center gap-3">
        <UserAvatar src={u.avatar_url} name={u.display_name} size="md" online={Boolean(u.is_online)} />
        <div className="min-w-0">
          <div className="flex items-center gap-1 truncate text-sm font-bold text-neutral-900 dark:text-white">
            <span className="truncate">{u.display_name}</span>
            {u.is_verified && <VerifiedBadge size={14} />}
          </div>
          <div className="truncate text-xs text-neutral-500 dark:text-neutral-400">
            @{u.username} {u.country ? `· ${u.country}` : ''}
          </div>
        </div>
      </div>
      <div className="flex shrink-0 items-center gap-1.5">
        <button
          type="button"
          onClick={() => toggleFollow(u)}
          className={`flex items-center gap-1 rounded-xl px-3 py-1.5 text-xs font-bold ${
            u.isFollowing
              ? 'border border-neutral-200 text-neutral-600 dark:border-neutral-700 dark:text-neutral-300'
              : u.requestPending
                ? 'border border-amber-300 bg-amber-50 text-amber-700 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-300'
                : 'bg-blue-600 text-white'
          }`}
        >
          {u.isFollowing ? <UserCheck size={13} /> : u.requestPending ? <Clock size={13} /> : <UserPlus size={13} />}
          <span className="hidden sm:inline">{u.isFollowing ? 'Following' : u.requestPending ? 'Requested' : 'Follow'}</span>
        </button>
        <button
          type="button"
          onClick={() => {
            onClose();
            onOpenChat(u.id);
          }}
          aria-label="Message"
          className="flex h-8 w-8 items-center justify-center rounded-xl border border-neutral-200 text-neutral-600 hover:bg-neutral-100 dark:border-neutral-700 dark:text-neutral-300 dark:hover:bg-neutral-800"
        >
          <MessageSquare size={14} />
        </button>
        <button
          type="button"
          onClick={() => {
            onClose();
            onStartCall(u.id, 'audio');
          }}
          aria-label="Audio call"
          className="hidden h-8 w-8 items-center justify-center rounded-xl border border-neutral-200 text-blue-600 hover:bg-blue-50 dark:border-neutral-700 dark:text-blue-400 sm:flex"
        >
          <Phone size={14} />
        </button>
        <button
          type="button"
          onClick={() => {
            onClose();
            onStartCall(u.id, 'video');
          }}
          aria-label="Video call"
          className="hidden h-8 w-8 items-center justify-center rounded-xl border border-neutral-200 text-blue-600 hover:bg-blue-50 dark:border-neutral-700 dark:text-blue-400 sm:flex"
        >
          <Video size={14} />
        </button>
        {allowDismiss && (
          <button
            type="button"
            onClick={() => dismissSuggestion(u.id)}
            aria-label="Dismiss suggestion"
            className="flex h-8 w-8 items-center justify-center rounded-xl text-neutral-400 hover:bg-neutral-100 hover:text-neutral-700 dark:hover:bg-neutral-800"
          >
            <X size={14} />
          </button>
        )}
      </div>
    </div>
  );

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center bg-black/60 p-3 backdrop-blur-sm sm:p-6">
      <div className="flex max-h-[90vh] w-full max-w-2xl flex-col overflow-hidden rounded-3xl border border-neutral-200 bg-neutral-50 shadow-2xl dark:border-neutral-800 dark:bg-neutral-950">
        <div className="flex items-center justify-between border-b border-neutral-200 bg-white px-5 py-4 dark:border-neutral-800 dark:bg-neutral-900">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-blue-600 text-white shadow-md shadow-blue-500/20">
              <UserPlus size={18} />
            </div>
            <div>
              <h2 className="text-base font-bold text-neutral-900 dark:text-white">Add Friends</h2>
              <p className="text-[11px] text-neutral-500 dark:text-neutral-400">Follow requests, contacts sync, nearby &amp; suggestions</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Add Friends"
            className="rounded-xl p-2 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={18} />
          </button>
        </div>

        <div className="flex-1 space-y-5 overflow-y-auto p-5">
          {/* Quick Sync Tools */}
          <div className="grid gap-3 sm:grid-cols-2">
            <button
              type="button"
              onClick={syncContacts}
              disabled={busyContacts}
              className="flex items-center gap-3 rounded-2xl border border-neutral-200 bg-white p-4 text-left transition hover:border-blue-400 dark:border-neutral-800 dark:bg-neutral-900"
            >
              <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
                <Contact size={18} />
              </div>
              <div>
                <div className="text-sm font-bold text-neutral-900 dark:text-white">
                  {busyContacts ? 'Syncing...' : 'Sync Contacts'}
                </div>
                <div className="text-[11px] text-neutral-500 dark:text-neutral-400">Match phone &amp; email friends</div>
              </div>
            </button>

            <button
              type="button"
              onClick={findNearby}
              disabled={busyNearby}
              className="flex items-center gap-3 rounded-2xl border border-neutral-200 bg-white p-4 text-left transition hover:border-emerald-400 dark:border-neutral-800 dark:bg-neutral-900"
            >
              <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400">
                <MapPin size={18} />
              </div>
              <div>
                <div className="text-sm font-bold text-neutral-900 dark:text-white">
                  {busyNearby ? 'Locating...' : 'Find Nearby'}
                </div>
                <div className="text-[11px] text-neutral-500 dark:text-neutral-400">Discover people near your city</div>
              </div>
            </button>
          </div>

          {statusNote && (
            <div className="rounded-2xl border border-blue-200 bg-blue-50 px-4 py-2.5 text-xs font-medium text-blue-700 dark:border-blue-900/60 dark:bg-blue-950/40 dark:text-blue-300">
              {statusNote}
            </div>
          )}

          {/* Pending Follow Requests */}
          {requests.length > 0 && (
            <section className="space-y-2.5">
              <h3 className="text-xs font-bold uppercase tracking-wider text-neutral-500 dark:text-neutral-400">
                Pending Follow Requests ({requests.length})
              </h3>
              {requests.map((r) => (
                <div
                  key={r.id}
                  className="flex items-center justify-between gap-3 rounded-2xl border border-amber-200 bg-amber-50/50 p-3 dark:border-amber-900/40 dark:bg-amber-950/20"
                >
                  <div className="flex min-w-0 items-center gap-3">
                    <UserAvatar src={r.avatar_url} name={r.display_name} size="md" />
                    <div className="min-w-0">
                      <div className="truncate text-sm font-bold text-neutral-900 dark:text-white">{r.display_name}</div>
                      <div className="truncate text-xs text-neutral-500">@{r.username}</div>
                    </div>
                  </div>
                  <div className="flex gap-1.5">
                    <button
                      type="button"
                      onClick={() => respondRequest(r.id, true)}
                      className="flex items-center gap-1 rounded-xl bg-blue-600 px-3 py-1.5 text-xs font-bold text-white"
                    >
                      <Check size={13} /> Accept
                    </button>
                    <button
                      type="button"
                      onClick={() => respondRequest(r.id, false)}
                      className="rounded-xl border border-neutral-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:bg-neutral-900 dark:text-neutral-300"
                    >
                      Decline
                    </button>
                  </div>
                </div>
              ))}
            </section>
          )}

          {matches.length > 0 && (
            <section className="space-y-2.5">
              <h3 className="text-xs font-bold uppercase tracking-wider text-neutral-500">Matched Contacts ({matches.length})</h3>
              {matches.map((u) => renderPersonRow(u))}
            </section>
          )}

          {nearby.length > 0 && (
            <section className="space-y-2.5">
              <h3 className="text-xs font-bold uppercase tracking-wider text-neutral-500">Nearby ({nearby.length})</h3>
              {nearby.map((u) => renderPersonRow(u))}
            </section>
          )}

          {/* Suggestions */}
          <section className="space-y-2.5">
            <h3 className="flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-neutral-500 dark:text-neutral-400">
              <Sparkles size={13} className="text-blue-600" /> Suggested Friends ({suggestions.length})
            </h3>
            {suggestions.length === 0 ? (
              <div className="rounded-2xl border border-neutral-200 bg-white p-6 text-center text-xs text-neutral-500 dark:border-neutral-800 dark:bg-neutral-900">
                No new suggestions right now. Try syncing contacts or searching by username.
              </div>
            ) : (
              suggestions.map((u) => renderPersonRow(u, true))
            )}
          </section>
        </div>
      </div>
    </div>
  );
}
