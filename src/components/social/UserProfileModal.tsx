import React, { useEffect, useState } from 'react';
import {
  X,
  MessageSquare,
  Phone,
  Video,
  UserPlus,
  UserCheck,
  Clock,
  Flag,
  Ban,
  Globe,
  User
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { Profile } from '../../lib/types';
import { UserAvatar, VerifiedBadge } from '../common/UiPrimitives';

export function UserProfileModal({
  userId,
  initialProfile,
  onClose,
  onChat,
  onCall,
  onNotify
}: {
  userId: string;
  initialProfile?: Partial<Profile> | null;
  onClose: () => void;
  onChat: (userId: string) => void;
  onCall: (userId: string, type: 'audio' | 'video') => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [profile, setProfile] = useState<Profile | null>(
    initialProfile ? (initialProfile as Profile) : null
  );
  const [loading, setLoading] = useState(true);
  const [reporting, setReporting] = useState(false);
  const [reportReason, setReportReason] = useState('Harassment');

  const load = async () => {
    setLoading(true);
    try {
      const res = await apiRequest<{ profile: Profile }>(`/api/users/${userId}`);
      setProfile(res.profile);
    } catch {}
    setLoading(false);
  };

  useEffect(() => {
    load();
  }, [userId]);

  const toggleFollow = async () => {
    if (!profile) return;
    if (profile.isFollowing || profile.requestPending) {
      await apiRequest(`/api/users/${profile.id}/follow`, { method: 'DELETE' });
      onNotify?.('Follow removed', 'info');
    } else {
      await apiRequest(`/api/users/${profile.id}/follow`, { method: 'POST' });
      onNotify?.(profile.is_private ? 'Follow request sent' : 'Now following', 'success');
    }
    load();
  };

  const blockUser = async () => {
    if (!profile) return;
    await apiRequest(`/api/blocks/${profile.id}`, { method: 'POST' });
    onNotify?.(`Blocked @${profile.username}`, 'info');
    onClose();
  };

  const submitReport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profile) return;
    await apiRequest('/api/reports/user', {
      method: 'POST',
      body: { reportedUserId: profile.id, reason: reportReason, description: `Reported from user profile modal` }
    });
    setReporting(false);
    onNotify?.('Report submitted for moderation review', 'success');
  };

  return (
    <div className="fixed inset-0 z-[65] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md rounded-3xl border border-neutral-200 bg-white p-6 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Profile</h3>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close profile"
            className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={18} />
          </button>
        </div>

        {loading && !profile ? (
          <div className="py-12 text-center text-xs text-neutral-500">Loading profile...</div>
        ) : profile ? (
          <div className="mt-4">
            <div className="flex flex-col items-center text-center">
              <UserAvatar src={profile.avatar_url} name={profile.display_name} size="xl" online={Boolean(profile.is_online)} />
              <div className="mt-3 flex items-center gap-1.5">
                <h2 className="text-lg font-bold text-neutral-900 dark:text-white">{profile.display_name}</h2>
                {profile.is_verified && <VerifiedBadge size={17} />}
              </div>
              <p className="text-xs text-neutral-500 dark:text-neutral-400">@{profile.username}</p>
              {profile.bio && (
                <p className="mt-2 max-w-xs text-xs text-neutral-600 dark:text-neutral-300">{profile.bio}</p>
              )}
              <div className="mt-3 flex flex-wrap items-center justify-center gap-2 text-[11px] text-neutral-500 dark:text-neutral-400">
                {profile.country && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                    <Globe size={11} /> {profile.country}
                  </span>
                )}
                {profile.gender && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 capitalize dark:bg-neutral-800">
                    <User size={11} /> {profile.gender}
                  </span>
                )}
                <span className={`inline-flex items-center gap-1 rounded-full px-2.5 py-1 ${profile.is_online ? 'bg-emerald-50 text-emerald-700 dark:bg-emerald-950/50 dark:text-emerald-300' : 'bg-neutral-100 dark:bg-neutral-800'}`}>
                  {profile.is_online ? 'Online' : 'Offline'}
                </span>
              </div>
            </div>

            <div className="mt-5 grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={toggleFollow}
                className={`col-span-2 flex items-center justify-center gap-2 rounded-2xl py-2.5 text-xs font-bold transition ${
                  profile.isFollowing
                    ? 'border border-neutral-200 bg-neutral-50 text-neutral-700 hover:bg-neutral-100 dark:border-neutral-700 dark:bg-neutral-800 dark:text-neutral-200'
                    : profile.requestPending
                      ? 'border border-amber-300 bg-amber-50 text-amber-700 dark:border-amber-800 dark:bg-amber-950/50 dark:text-amber-300'
                      : 'bg-blue-600 text-white shadow-md shadow-blue-500/20 hover:bg-blue-500'
                }`}
              >
                {profile.isFollowing ? (
                  <>
                    <UserCheck size={15} /> Following
                  </>
                ) : profile.requestPending ? (
                  <>
                    <Clock size={15} /> Requested
                  </>
                ) : (
                  <>
                    <UserPlus size={15} /> Follow
                  </>
                )}
              </button>
              <button
                type="button"
                onClick={() => {
                  onClose();
                  onChat(profile.id);
                }}
                className="flex items-center justify-center gap-1.5 rounded-2xl border border-neutral-200 bg-white py-2.5 text-xs font-semibold text-neutral-700 hover:bg-neutral-50 dark:border-neutral-700 dark:bg-neutral-800 dark:text-neutral-200"
              >
                <MessageSquare size={14} /> Chat
              </button>
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => {
                    onClose();
                    onCall(profile.id, 'audio');
                  }}
                  aria-label="Audio call"
                  className="flex items-center justify-center rounded-2xl border border-neutral-200 bg-white py-2.5 text-blue-600 hover:bg-blue-50 dark:border-neutral-700 dark:bg-neutral-800 dark:text-blue-400"
                >
                  <Phone size={15} />
                </button>
                <button
                  type="button"
                  onClick={() => {
                    onClose();
                    onCall(profile.id, 'video');
                  }}
                  aria-label="Video call"
                  className="flex items-center justify-center rounded-2xl border border-neutral-200 bg-white py-2.5 text-blue-600 hover:bg-blue-50 dark:border-neutral-700 dark:bg-neutral-800 dark:text-blue-400"
                >
                  <Video size={15} />
                </button>
              </div>
            </div>

            {reporting ? (
              <form onSubmit={submitReport} className="mt-4 space-y-2 rounded-2xl border border-neutral-200 bg-neutral-50 p-3 dark:border-neutral-800 dark:bg-neutral-950">
                <select
                  value={reportReason}
                  onChange={(e) => setReportReason(e.target.value)}
                  className="w-full rounded-xl border border-neutral-200 bg-white px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-900 dark:text-white"
                >
                  <option value="Harassment">Harassment</option>
                  <option value="Spam">Spam / Scam</option>
                  <option value="Impersonation">Impersonation</option>
                  <option value="Inappropriate content">Inappropriate content</option>
                </select>
                <div className="flex gap-2">
                  <button type="button" onClick={() => setReporting(false)} className="flex-1 rounded-xl border border-neutral-200 py-1.5 text-xs dark:border-neutral-700 dark:text-neutral-300">
                    Cancel
                  </button>
                  <button type="submit" className="flex-1 rounded-xl bg-red-600 py-1.5 text-xs font-bold text-white">
                    Submit Report
                  </button>
                </div>
              </form>
            ) : (
              <div className="mt-4 flex items-center justify-center gap-4 border-t border-neutral-200 pt-3 dark:border-neutral-800">
                <button
                  type="button"
                  onClick={() => setReporting(true)}
                  className="flex items-center gap-1.5 text-xs font-semibold text-neutral-500 hover:text-amber-600 dark:text-neutral-400"
                >
                  <Flag size={13} /> Report
                </button>
                <button
                  type="button"
                  onClick={blockUser}
                  className="flex items-center gap-1.5 text-xs font-semibold text-neutral-500 hover:text-red-600 dark:text-neutral-400"
                >
                  <Ban size={13} /> Block
                </button>
              </div>
            )}
          </div>
        ) : (
          <div className="py-12 text-center text-xs text-neutral-500">User not found.</div>
        )}
      </div>
    </div>
  );
}
