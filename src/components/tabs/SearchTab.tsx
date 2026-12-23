import React, { useEffect, useState } from 'react';
import {
  Search,
  QrCode,
  UserPlus,
  UserCheck,
  Clock,
  MessageSquare,
  Phone,
  Video,
  Flag,
  Eye,
  X
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { Profile } from '../../lib/types';
import { UserAvatar, VerifiedBadge } from '../common/UiPrimitives';
import { ProfileQrModal } from '../social/ProfileQrModal';
import { UserProfileModal } from '../social/UserProfileModal';

export function SearchTab({
  myProfile,
  onOpenChat,
  onStartCall,
  onNotify
}: {
  myProfile: Profile | null;
  onOpenChat: (userId: string) => void;
  onStartCall: (userId: string, type: 'audio' | 'video') => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<Profile[]>([]);
  const [loading, setLoading] = useState(false);
  const [qrOpen, setQrOpen] = useState(false);
  const [viewingUser, setViewingUser] = useState<Profile | null>(null);
  const [reportTarget, setReportTarget] = useState<Profile | null>(null);
  const [reportReason, setReportReason] = useState('Spam');

  const runSearch = async (term: string) => {
    setLoading(true);
    try {
      const clean = term.trim().replace(/^@/, '');
      const url = clean ? `/api/users/search?q=${encodeURIComponent(clean)}` : '/api/users/suggestions';
      const res = await apiRequest<{ users?: Profile[]; suggestions?: Profile[] }>(url);
      setResults(res.users || res.suggestions || []);
    } catch {
      setResults([]);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    const timer = setTimeout(() => {
      void runSearch(query);
    }, 300);
    return () => clearTimeout(timer);
  }, [query]);

  const toggleFollow = async (u: Profile) => {
    try {
      if (u.isFollowing || u.requestPending) {
        await apiRequest(`/api/users/${u.id}/follow`, { method: 'DELETE' });
        onNotify?.(`Unfollowed @${u.username}`, 'info');
      } else {
        await apiRequest(`/api/users/${u.id}/follow`, { method: 'POST' });
        onNotify?.(u.is_private ? 'Follow request sent' : `Following @${u.username}`, 'success');
      }
      void runSearch(query);
    } catch (err) {
      onNotify?.(err instanceof Error ? err.message : 'Action failed', 'error');
    }
  };

  const submitReport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!reportTarget) return;
    await apiRequest('/api/reports/user', {
      method: 'POST',
      body: { reportedUserId: reportTarget.id, reason: reportReason, description: 'Reported from Search ID tab' }
    });
    setReportTarget(null);
    onNotify?.('User report submitted', 'success');
  };

  return (
    <div className="mx-auto max-w-3xl space-y-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-lg shadow-blue-500/20">
            <Search size={20} />
          </div>
          <div>
            <h1 className="text-xl font-bold text-neutral-900 dark:text-white">Search ID</h1>
            <p className="text-xs text-neutral-500 dark:text-neutral-400">
              Find people by User ID, @username, or QR code
            </p>
          </div>
        </div>
        <button
          type="button"
          onClick={() => setQrOpen(true)}
          className="flex items-center gap-2 rounded-2xl bg-blue-600 px-4 py-2.5 text-xs font-bold text-white shadow-md shadow-blue-500/20 transition hover:bg-blue-500"
        >
          <QrCode size={16} /> Scan QR
        </button>
      </div>

      {/* Live Search Input */}
      <div className="relative">
        <Search size={18} className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-neutral-400" />
        <input
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Type User ID or @username..."
          className="w-full rounded-2xl border border-neutral-200 bg-white py-3.5 pl-12 pr-10 text-sm text-neutral-900 shadow-sm transition focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500/20 dark:border-neutral-800 dark:bg-neutral-900 dark:text-white"
        />
        {query && (
          <button
            type="button"
            onClick={() => setQuery('')}
            aria-label="Clear search"
            className="absolute right-3 top-1/2 -translate-y-1/2 rounded-lg p-1 text-neutral-400 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={16} />
          </button>
        )}
      </div>

      {/* Results */}
      <div className="space-y-3">
        <div className="px-1 text-xs font-semibold text-neutral-500 dark:text-neutral-400">
          {loading ? 'Searching...' : query.trim() ? `Results (${results.length})` : `Suggested People (${results.length})`}
        </div>

        {!loading && results.length === 0 ? (
          <div className="rounded-3xl border border-neutral-200 bg-white p-10 text-center dark:border-neutral-800 dark:bg-neutral-900">
            <Search size={32} className="mx-auto text-neutral-300 dark:text-neutral-700" />
            <p className="mt-3 text-sm font-semibold text-neutral-700 dark:text-neutral-300">No users found</p>
            <p className="mt-1 text-xs text-neutral-500 dark:text-neutral-400">
              Try a different @username or scan a friend’s LiveConnect QR code.
            </p>
          </div>
        ) : (
          results.map((u) => (
            <div
              key={u.id}
              className="rounded-3xl border border-neutral-200 bg-white p-4 shadow-sm transition hover:border-blue-300 dark:border-neutral-800 dark:bg-neutral-900 dark:hover:border-blue-800"
            >
              <div className="flex flex-wrap items-center justify-between gap-3">
                <button
                  type="button"
                  onClick={() => setViewingUser(u)}
                  className="flex min-w-0 flex-1 items-center gap-3 text-left"
                >
                  <UserAvatar src={u.avatar_url} name={u.display_name} size="lg" online={Boolean(u.is_online)} />
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5">
                      <span className="truncate text-sm font-bold text-neutral-900 dark:text-white">{u.display_name}</span>
                      {u.is_verified && <VerifiedBadge size={15} />}
                    </div>
                    <div className="truncate text-xs text-neutral-500 dark:text-neutral-400">@{u.username}</div>
                    <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[11px] text-neutral-500 dark:text-neutral-400">
                      {u.country && (
                        <span className="rounded-full bg-neutral-100 px-2 py-0.5 dark:bg-neutral-800">{u.country}</span>
                      )}
                      {u.gender && (
                        <span className="rounded-full bg-neutral-100 px-2 py-0.5 capitalize dark:bg-neutral-800">{u.gender}</span>
                      )}
                    </div>
                  </div>
                </button>

                <button
                  type="button"
                  onClick={() => toggleFollow(u)}
                  className={`flex shrink-0 items-center gap-1.5 rounded-2xl px-4 py-2 text-xs font-bold transition ${
                    u.isFollowing
                      ? 'border border-neutral-200 bg-neutral-50 text-neutral-700 hover:bg-neutral-100 dark:border-neutral-700 dark:bg-neutral-800 dark:text-neutral-200'
                      : u.requestPending
                        ? 'border border-amber-300 bg-amber-50 text-amber-700 dark:border-amber-800 dark:bg-amber-950/50 dark:text-amber-300'
                        : 'bg-blue-600 text-white shadow-sm shadow-blue-500/20 hover:bg-blue-500'
                  }`}
                >
                  {u.isFollowing ? (
                    <>
                      <UserCheck size={14} /> Following
                    </>
                  ) : u.requestPending ? (
                    <>
                      <Clock size={14} /> Requested
                    </>
                  ) : (
                    <>
                      <UserPlus size={14} /> Follow
                    </>
                  )}
                </button>
              </div>

              <div className="mt-3 flex flex-wrap items-center gap-2 border-t border-neutral-100 pt-3 dark:border-neutral-800">
                <button
                  type="button"
                  onClick={() => onOpenChat(u.id)}
                  className="flex flex-1 items-center justify-center gap-1.5 rounded-xl bg-neutral-100 py-2 text-xs font-semibold text-neutral-700 hover:bg-blue-50 hover:text-blue-600 dark:bg-neutral-800 dark:text-neutral-200 dark:hover:bg-blue-950/50 dark:hover:text-blue-400"
                >
                  <MessageSquare size={13} /> Chat
                </button>
                <button
                  type="button"
                  onClick={() => onStartCall(u.id, 'audio')}
                  className="flex flex-1 items-center justify-center gap-1.5 rounded-xl bg-neutral-100 py-2 text-xs font-semibold text-neutral-700 hover:bg-emerald-50 hover:text-emerald-600 dark:bg-neutral-800 dark:text-neutral-200 dark:hover:bg-emerald-950/40 dark:hover:text-emerald-400"
                >
                  <Phone size={13} /> Audio
                </button>
                <button
                  type="button"
                  onClick={() => onStartCall(u.id, 'video')}
                  className="flex flex-1 items-center justify-center gap-1.5 rounded-xl bg-neutral-100 py-2 text-xs font-semibold text-neutral-700 hover:bg-indigo-50 hover:text-indigo-600 dark:bg-neutral-800 dark:text-neutral-200 dark:hover:bg-indigo-950/40 dark:hover:text-indigo-400"
                >
                  <Video size={13} /> Video
                </button>
                <button
                  type="button"
                  onClick={() => setViewingUser(u)}
                  title="View Profile"
                  className="flex h-8 w-9 items-center justify-center rounded-xl bg-neutral-100 text-neutral-600 hover:bg-neutral-200 dark:bg-neutral-800 dark:text-neutral-300 dark:hover:bg-neutral-700"
                >
                  <Eye size={14} />
                </button>
                <button
                  type="button"
                  onClick={() => setReportTarget(u)}
                  title="Report User"
                  className="flex h-8 w-9 items-center justify-center rounded-xl bg-neutral-100 text-neutral-500 hover:bg-red-50 hover:text-red-600 dark:bg-neutral-800 dark:text-neutral-400 dark:hover:bg-red-950/40 dark:hover:text-red-400"
                >
                  <Flag size={14} />
                </button>
              </div>
            </div>
          ))
        )}
      </div>

      {qrOpen && (
        <ProfileQrModal
          open={qrOpen}
          initialTab="scan"
          myProfile={myProfile}
          onClose={() => setQrOpen(false)}
          onUserResolved={(profile) => {
            setQrOpen(false);
            setQuery(profile.username);
          }}
        />
      )}

      {viewingUser && (
        <UserProfileModal
          userId={viewingUser.id}
          initialProfile={viewingUser}
          onClose={() => setViewingUser(null)}
          onChat={onOpenChat}
          onCall={onStartCall}
          onNotify={onNotify}
        />
      )}

      {reportTarget && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <form onSubmit={submitReport} className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">
              Report @{reportTarget.username}
            </h3>
            <select
              value={reportReason}
              onChange={(e) => setReportReason(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3 py-2.5 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            >
              <option value="Spam">Spam / Scam</option>
              <option value="Harassment">Harassment</option>
              <option value="Impersonation">Impersonation</option>
              <option value="Inappropriate content">Inappropriate content</option>
            </select>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setReportTarget(null)}
                className="flex-1 rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300"
              >
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-2xl bg-red-600 py-2 text-xs font-bold text-white">
                Submit Report
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
