import React, { useEffect, useState } from 'react';
import {
  Search,
  UserPlus,
  UserCheck,
  MessageCircle,
  Phone,
  Video,
  BadgeCheck,
  Flag,
  Ban,
  Check,
  X,
  Lock,
  QrCode,
  MapPin,
  Contact,
  Sparkles,
  Camera
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { Profile } from '../../lib/types';
import { USER_REPORT_CATEGORIES } from '../../lib/reportCategories';
import { ProfileQrModal } from './ProfileQrModal';

export function FindFriendsView({
  myProfile,
  onOpenChat,
  onStartCall
}: {
  myProfile?: Profile | null;
  onOpenChat: (targetUserId: string) => void;
  onStartCall: (targetUserId: string, type: 'audio' | 'video') => void;
}) {
  const [tab, setTab] = useState<'search' | 'suggested' | 'contacts' | 'nearby'>('search');
  const [query, setQuery] = useState('');
  const [users, setUsers] = useState<Profile[]>([]);
  const [suggestions, setSuggestions] = useState<Profile[]>([]);
  const [contactMatches, setContactMatches] = useState<Profile[]>([]);
  const [nearbyUsers, setNearbyUsers] = useState<Profile[]>([]);
  const [contactsInput, setContactsInput] = useState('');
  const [cityInput, setCityInput] = useState(myProfile?.city || '');
  const [followRequests, setFollowRequests] = useState<Array<Record<string, any>>>([]);
  const [reportTarget, setReportTarget] = useState<Profile | null>(null);
  const [reportCategory, setReportCategory] = useState('spam');
  const [reportDetails, setReportDetails] = useState('');
  const [alsoBlock, setAlsoBlock] = useState(false);
  const [qrModalOpen, setQrModalOpen] = useState(false);
  const [notice, setNotice] = useState('');

  const loadData = async (q = query) => {
    try {
      const [searchRes, reqRes, sugRes] = await Promise.all([
        apiRequest<{ users: Profile[] }>(`/api/users/search?q=${encodeURIComponent(q)}`),
        apiRequest<{ requests: Array<Record<string, any>> }>('/api/follow-requests'),
        apiRequest<{ suggestions: Profile[] }>('/api/users/suggestions')
      ]);
      setUsers(searchRes.users || []);
      setFollowRequests(reqRes.requests || []);
      setSuggestions(sugRes.suggestions || []);
    } catch {}
  };

  useEffect(() => {
    loadData('');
  }, []);

  const toggleFollow = async (u: Profile) => {
    if (u.isFollowing || u.requestPending) {
      await apiRequest(`/api/users/${u.id}/follow`, { method: 'DELETE' });
    } else {
      await apiRequest(`/api/users/${u.id}/follow`, { method: 'POST' });
    }
    loadData(query);
    if (tab === 'nearby') loadNearby(cityInput);
  };

  const handleFollowReq = async (requesterId: string, accept: boolean) => {
    await apiRequest(`/api/follow-requests/${requesterId}/${accept ? 'accept' : 'reject'}`, { method: 'POST' });
    loadData(query);
  };

  const matchContacts = async (phonesList?: string[]) => {
    let list = phonesList;
    if (!list) {
      if ((navigator as any).contacts?.select) {
        try {
          const picked = await (navigator as any).contacts.select(['tel'], { multiple: true });
          const pickedPhones = picked.flatMap((c: any) => c.tel || []).filter(Boolean);
          if (pickedPhones.length) list = pickedPhones;
        } catch {}
      }
      if (!list) {
        list = contactsInput
          .split(/[\n,;]+/)
          .map((s) => s.trim())
          .filter(Boolean);
      }
    }
    const res = await apiRequest<{ matches: Profile[] }>('/api/friends/contacts-match', {
      method: 'POST',
      body: { phones: list }
    });
    setContactMatches(res.matches || []);
    setNotice(`Matched ${res.matches?.length || 0} contact(s) privately via salted hash lookup.`);
  };

  const loadNearby = async (cityVal = cityInput) => {
    const res = await apiRequest<{ city: string | null; users: Profile[] }>('/api/friends/nearby', {
      method: 'POST',
      body: { city: cityVal }
    });
    setNearbyUsers(res.users || []);
  };

  const detectBrowserLocation = () => {
    if (!navigator.geolocation) {
      setNotice('Geolocation unavailable — enter your city name manually.');
      return;
    }
    navigator.geolocation.getCurrentPosition(
      async (pos) => {
        try {
          const geo = await fetch(
            `https://nominatim.openstreetmap.org/reverse?format=json&lat=${pos.coords.latitude}&lon=${pos.coords.longitude}`
          ).then((r) => r.json());
          const detected = geo?.address?.city || geo?.address?.town || geo?.address?.state || '';
          if (detected) {
            setCityInput(detected);
            await loadNearby(detected);
          }
        } catch {
          loadNearby(cityInput);
        }
      },
      () => loadNearby(cityInput)
    );
  };

  const dismissSuggestion = async (uid: string) => {
    await apiRequest(`/api/users/${uid}/dismiss-suggestion`, { method: 'POST' });
    setSuggestions((prev) => prev.filter((u) => u.id !== uid));
  };

  const submitReport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!reportTarget) return;
    await apiRequest('/api/reports/user', {
      method: 'POST',
      body: {
        reportedUserId: reportTarget.id,
        category: reportCategory,
        details: reportDetails,
        source: 'search',
        alsoBlock
      }
    });
    setNotice(`Report submitted for @${reportTarget.username}.`);
    setReportTarget(null);
    setReportDetails('');
    loadData(query);
  };

  const blockUser = async (userId: string) => {
    await apiRequest(`/api/blocks/${userId}`, { method: 'POST' });
    loadData(query);
  };

  const activeList =
    tab === 'search' ? users : tab === 'suggested' ? suggestions : tab === 'contacts' ? contactMatches : nearbyUsers;

  return (
    <div className="space-y-5">
      {notice && (
        <div className="rounded-xl border border-emerald-500/30 bg-emerald-950/40 px-4 py-2.5 text-xs text-emerald-200">
          {notice}
        </div>
      )}

      {followRequests.length > 0 && (
        <div className="rounded-2xl border border-slate-800 bg-slate-950 p-4">
          <h3 className="text-sm font-bold text-white">Pending Follow Requests ({followRequests.length})</h3>
          <div className="mt-3 space-y-2">
            {followRequests.map((r) => (
              <div key={r.requester_id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 p-3">
                <div>
                  <div className="text-sm font-semibold text-white">{r.display_name}</div>
                  <div className="text-xs text-slate-400">@{r.username}</div>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => handleFollowReq(r.requester_id, true)}
                    className="flex items-center gap-1 rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white"
                  >
                    <Check size={14} /> Accept
                  </button>
                  <button
                    type="button"
                    onClick={() => handleFollowReq(r.requester_id, false)}
                    className="flex items-center gap-1 rounded-lg border border-slate-700 px-3 py-1.5 text-xs text-slate-300"
                  >
                    <X size={14} /> Decline
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-lg font-bold text-white">Find Friends</h2>
            <p className="text-xs text-slate-400">Search users, match contacts privately, discover nearby, or scan a QR card.</p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setQrModalOpen(true)}
              className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-xs font-semibold text-blue-300 hover:bg-slate-800"
            >
              <QrCode size={14} /> QR Scanner
            </button>
          </div>
        </div>

        <div className="mt-4 flex flex-wrap gap-2">
          {[
            { id: 'search', label: 'Search', icon: Search },
            { id: 'suggested', label: `Suggested (${suggestions.length})`, icon: Sparkles },
            { id: 'contacts', label: 'Contacts Sync', icon: Contact },
            { id: 'nearby', label: 'Nearby', icon: MapPin }
          ].map((t) => {
            const Icon = t.icon;
            return (
              <button
                key={t.id}
                type="button"
                onClick={() => {
                  setTab(t.id as any);
                  if (t.id === 'nearby') loadNearby(cityInput);
                }}
                className={`flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-semibold ${
                  tab === t.id ? 'bg-blue-600 text-white' : 'border border-slate-800 bg-slate-900 text-slate-300'
                }`}
              >
                <Icon size={13} /> {t.label}
              </button>
            );
          })}
        </div>

        {tab === 'search' && (
          <div className="mt-3 relative max-w-md">
            <Search size={15} className="absolute left-3 top-2.5 text-slate-500" />
            <input
              value={query}
              onChange={(e) => {
                setQuery(e.target.value);
                loadData(e.target.value);
              }}
              placeholder="Search @username or name..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 py-2 pl-9 pr-3 text-xs text-white outline-none focus:border-blue-500"
            />
          </div>
        )}

        {tab === 'contacts' && (
          <div className="mt-3 space-y-2 rounded-xl border border-slate-800 bg-slate-900/60 p-4">
            <p className="text-xs text-slate-300">
              Match friends by phone numbers (hashed via HMAC — raw numbers are never stored).
            </p>
            <textarea
              rows={2}
              value={contactsInput}
              onChange={(e) => setContactsInput(e.target.value)}
              placeholder="Paste phone numbers separated by commas or new lines..."
              className="w-full rounded-xl border border-slate-800 bg-slate-950 p-2.5 text-xs text-white"
            />
            <button
              type="button"
              onClick={() => matchContacts()}
              className="rounded-xl bg-blue-600 px-4 py-2 text-xs font-semibold text-white"
            >
              Find Friends from Contacts
            </button>
          </div>
        )}

        {tab === 'nearby' && (
          <div className="mt-3 flex flex-wrap gap-2 rounded-xl border border-slate-800 bg-slate-900/60 p-4">
            <input
              value={cityInput}
              onChange={(e) => setCityInput(e.target.value)}
              placeholder="City or region..."
              className="flex-1 rounded-xl border border-slate-800 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <button
              type="button"
              onClick={() => loadNearby(cityInput)}
              className="rounded-xl bg-blue-600 px-3.5 py-2 text-xs font-semibold text-white"
            >
              Search City
            </button>
            <button
              type="button"
              onClick={detectBrowserLocation}
              className="flex items-center gap-1 rounded-xl border border-slate-700 bg-slate-950 px-3.5 py-2 text-xs font-semibold text-emerald-300"
            >
              <MapPin size={13} /> Use GPS
            </button>
          </div>
        )}

        <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {activeList.length === 0 ? (
            <div className="col-span-full py-10 text-center text-xs text-slate-500">
              No matching profiles found in this view.
            </div>
          ) : (
            activeList.map((u) => (
              <div key={u.id} className="flex flex-col justify-between rounded-2xl border border-slate-800 bg-slate-900/70 p-4">
                <div>
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-3">
                      {u.avatar_url ? (
                        <img src={u.avatar_url} alt={u.display_name} className="h-11 w-11 rounded-full object-cover" />
                      ) : (
                        <div className="relative flex h-11 w-11 items-center justify-center rounded-full bg-slate-800 text-sm font-bold text-white">
                          {u.display_name.slice(0, 2).toUpperCase()}
                          {u.is_online && (
                            <span className="absolute bottom-0 right-0 h-3 w-3 rounded-full border-2 border-slate-900 bg-emerald-400" />
                          )}
                        </div>
                      )}
                      <div>
                        <div className="flex items-center gap-1 text-sm font-bold text-white">
                          <span>{u.display_name}</span>
                          {u.is_verified && <BadgeCheck size={14} className="text-blue-400" />}
                          {u.is_private && <Lock size={12} className="text-slate-400" />}
                        </div>
                        <div className="text-xs text-slate-400">@{u.username}</div>
                      </div>
                    </div>
                    {tab === 'suggested' && (
                      <button type="button" onClick={() => dismissSuggestion(u.id)} title="Dismiss suggestion" className="text-slate-500 hover:text-white">
                        <X size={14} />
                      </button>
                    )}
                  </div>
                  {u.bio && <p className="mt-2.5 line-clamp-2 text-xs text-slate-300">{u.bio}</p>}
                  {u.isMutual && (
                    <span className="mt-2 inline-block rounded-full bg-emerald-500/15 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-300">
                      Mutual Friends
                    </span>
                  )}
                </div>

                <div className="mt-4 flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    onClick={() => toggleFollow(u)}
                    className={`flex flex-1 items-center justify-center gap-1.5 rounded-xl px-3 py-2 text-xs font-semibold ${
                      u.isFollowing
                        ? 'border border-slate-700 bg-slate-800 text-slate-200'
                        : u.requestPending
                          ? 'bg-amber-600/20 text-amber-300'
                          : 'bg-blue-600 text-white hover:bg-blue-500'
                    }`}
                  >
                    {u.isFollowing ? <UserCheck size={14} /> : <UserPlus size={14} />}
                    {u.isFollowing ? 'Following' : u.requestPending ? 'Requested' : u.followsYou ? 'Follow Back' : 'Follow'}
                  </button>

                  {u.isMutual && (
                    <>
                      <button type="button" onClick={() => onOpenChat(u.id)} title="Direct Message" className="rounded-xl bg-slate-800 p-2 text-blue-400 hover:bg-slate-700">
                        <MessageCircle size={15} />
                      </button>
                      <button type="button" onClick={() => onStartCall(u.id, 'audio')} title="Audio Call" className="rounded-xl bg-slate-800 p-2 text-emerald-400 hover:bg-slate-700">
                        <Phone size={15} />
                      </button>
                      <button type="button" onClick={() => onStartCall(u.id, 'video')} title="Video Call" className="rounded-xl bg-slate-800 p-2 text-indigo-400 hover:bg-slate-700">
                        <Video size={15} />
                      </button>
                    </>
                  )}
                  <button type="button" onClick={() => setReportTarget(u)} title="Report user" className="rounded-xl bg-slate-800 p-2 text-slate-400 hover:text-amber-400">
                    <Flag size={14} />
                  </button>
                  <button type="button" onClick={() => blockUser(u.id)} title="Block user" className="rounded-xl bg-slate-800 p-2 text-slate-400 hover:text-red-400">
                    <Ban size={14} />
                  </button>
                </div>
              </div>
            ))
          )}
        </div>
      </div>

      {reportTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
          <form onSubmit={submitReport} className="w-full max-w-md space-y-3 rounded-2xl border border-slate-700 bg-slate-950 p-5">
            <h3 className="text-base font-bold text-white">Report @{reportTarget.username}</h3>
            <select
              value={reportCategory}
              onChange={(e) => setReportCategory(e.target.value)}
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white"
            >
              {USER_REPORT_CATEGORIES.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.label} ({c.severity.toUpperCase()})
                </option>
              ))}
            </select>
            <textarea
              rows={3}
              value={reportDetails}
              onChange={(e) => setReportDetails(e.target.value)}
              placeholder="Provide context for moderators..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs text-white"
            />
            <label className="flex items-center gap-2 text-xs text-slate-300">
              <input type="checkbox" checked={alsoBlock} onChange={(e) => setAlsoBlock(e.target.checked)} />
              Also block this user
            </label>
            <div className="flex gap-2">
              <button type="button" onClick={() => setReportTarget(null)} className="flex-1 rounded-xl border border-slate-700 py-2 text-xs">
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-xl bg-red-600 py-2 text-xs font-semibold text-white">
                Submit Report
              </button>
            </div>
          </form>
        </div>
      )}

      <ProfileQrModal
        open={qrModalOpen}
        initialTab="scan"
        myProfile={myProfile || null}
        onClose={() => setQrModalOpen(false)}
        onUserResolved={() => loadData(query)}
      />
    </div>
  );
}

export function ProfileView({
  profile,
  onProfileUpdated
}: {
  profile: Profile | null;
  onProfileUpdated: (next: Profile) => void;
}) {
  const [counts, setCounts] = useState({ followersCount: 0, followingCount: 0 });
  const [displayName, setDisplayName] = useState(profile?.display_name || '');
  const [bio, setBio] = useState(profile?.bio || '');
  const [country, setCountry] = useState(profile?.country || 'India');
  const [verifReason, setVerifReason] = useState('');
  const [verifFullName, setVerifFullName] = useState(profile?.display_name || '');
  const [savedMsg, setSavedMsg] = useState('');
  const [qrOpen, setQrOpen] = useState(false);

  useEffect(() => {
    apiRequest<{ profile: Profile; followersCount: number; followingCount: number }>('/api/profiles/me')
      .then((res) => {
        setCounts({ followersCount: res.followersCount, followingCount: res.followingCount });
        if (res.profile) {
          setDisplayName(res.profile.display_name);
          setBio(res.profile.bio || '');
          setCountry(res.profile.country || '');
        }
      })
      .catch(() => {});
  }, []);

  const uploadAvatar = async (file: File | undefined) => {
    if (!file) return;
    const reader = new FileReader();
    reader.onload = async () => {
      const up = await apiRequest<{ url: string }>('/api/media/upload', {
        method: 'POST',
        body: { dataBase64: String(reader.result || ''), mimeType: file.type, fileName: file.name }
      });
      const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
        method: 'PATCH',
        body: { avatarUrl: up.url }
      });
      onProfileUpdated(res.profile);
      setSavedMsg('Profile photo updated!');
    };
    reader.readAsDataURL(file);
  };

  const saveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
      method: 'PATCH',
      body: { displayName, bio, country }
    });
    onProfileUpdated(res.profile);
    setSavedMsg('Profile updated!');
  };

  const requestVerification = async (e: React.FormEvent) => {
    e.preventDefault();
    await apiRequest('/api/verification-requests', {
      method: 'POST',
      body: { fullName: verifFullName, reason: verifReason }
    });
    setVerifReason('');
    setSavedMsg('Verification request submitted for admin review.');
  };

  if (!profile) return null;

  return (
    <div className="grid gap-5 lg:grid-cols-2">
      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-6">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-4">
            <label className="group relative cursor-pointer">
              {profile.avatar_url ? (
                <img src={profile.avatar_url} alt={profile.display_name} className="h-16 w-16 rounded-full object-cover" />
              ) : (
                <div className="flex h-16 w-16 items-center justify-center rounded-full bg-gradient-to-br from-blue-600 to-indigo-600 text-xl font-bold text-white">
                  {profile.display_name.slice(0, 2).toUpperCase()}
                </div>
              )}
              <span className="absolute bottom-0 right-0 flex h-6 w-6 items-center justify-center rounded-full border border-slate-700 bg-slate-900 text-white">
                <Camera size={12} />
              </span>
              <input type="file" accept="image/*" className="hidden" onChange={(e) => uploadAvatar(e.target.files?.[0])} />
            </label>
            <div>
              <div className="flex items-center gap-1.5 text-xl font-bold text-white">
                <span>{profile.display_name}</span>
                {profile.is_verified && <BadgeCheck size={18} className="text-blue-400" />}
              </div>
              <div className="text-sm text-slate-400">@{profile.username}</div>
              <div className="mt-1 flex gap-4 text-xs text-slate-300">
                <span><strong>{counts.followersCount}</strong> followers</span>
                <span><strong>{counts.followingCount}</strong> following</span>
              </div>
            </div>
          </div>

          <button
            type="button"
            onClick={() => setQrOpen(true)}
            className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 px-3.5 py-2 text-xs font-semibold text-blue-300 hover:bg-slate-800"
          >
            <QrCode size={15} /> Share QR Card
          </button>
        </div>

        <form onSubmit={saveProfile} className="mt-6 space-y-3.5">
          <div>
            <label className="text-xs font-semibold text-slate-300">Display Name</label>
            <input
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2 text-sm text-white"
            />
          </div>
          <div>
            <label className="text-xs font-semibold text-slate-300">Bio</label>
            <textarea
              rows={3}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 p-3 text-sm text-white"
            />
          </div>
          <div>
            <label className="text-xs font-semibold text-slate-300">Country</label>
            <input
              value={country}
              onChange={(e) => setCountry(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2 text-sm text-white"
            />
          </div>
          {savedMsg && <p className="text-xs text-emerald-400">{savedMsg}</p>}
          <button type="submit" className="rounded-xl bg-blue-600 px-5 py-2.5 text-xs font-semibold text-white hover:bg-blue-500">
            Save Profile Changes
          </button>
        </form>
      </div>

      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-6">
        <div className="flex items-center gap-2 text-blue-400">
          <BadgeCheck size={20} />
          <h3 className="text-base font-bold text-white">Request Verified Badge</h3>
        </div>
        <p className="mt-1 text-xs text-slate-400">
          {profile.is_verified ? 'Your account already holds the verified badge!' : 'Apply for identity verification reviewed by super admins.'}
        </p>
        {!profile.is_verified && (
          <form onSubmit={requestVerification} className="mt-4 space-y-3">
            <input
              required
              value={verifFullName}
              onChange={(e) => setVerifFullName(e.target.value)}
              placeholder="Full Legal Name"
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2 text-sm text-white"
            />
            <textarea
              required
              rows={3}
              value={verifReason}
              onChange={(e) => setVerifReason(e.target.value)}
              placeholder="Why should this profile be verified?"
              className="w-full rounded-xl border border-slate-800 bg-slate-900 p-3 text-sm text-white"
            />
            <button type="submit" className="rounded-xl border border-blue-500/40 bg-blue-600/20 px-4 py-2 text-xs font-semibold text-blue-300 hover:bg-blue-600/30">
              Submit Verification Request
            </button>
          </form>
        )}
      </div>

      <ProfileQrModal open={qrOpen} initialTab="my_qr" myProfile={profile} onClose={() => setQrOpen(false)} />
    </div>
  );
}
