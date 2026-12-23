import React, { useEffect, useRef, useState } from 'react';
import {
  X,
  Camera,
  CheckCircle2,
  AlertCircle,
  Loader2,
  Trash2,
  Lock,
  MessageSquare,
  Phone,
  Video,
  UserPlus,
  UserCheck,
  Clock,
  QrCode,
  MoreVertical,
  Ban,
  Flag,
  Globe,
  Calendar
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import {
  checkUsernameAvailability,
  GENDER_OPTIONS,
  getGenderDisplay,
  PHONE_COUNTRIES,
  preloadImage,
  removeProfilePictureFromCloudinary,
  replaceProfilePictureInCloudinary,
  splitE164PhoneNumber,
  validateTextAgainstBannedWords,
  WORLD_COUNTRIES
} from '../../lib/profileHelpers';
import type { Profile, SelfMeta } from '../../lib/types';
import { UserAvatar, VerifiedBadge } from '../common/UiPrimitives';
import { ProfileQrModal } from '../social/ProfileQrModal';

export function FollowsListModalByUser({
  userId,
  mode,
  title,
  onClose
}: {
  userId: string;
  mode: 'followers' | 'following';
  title?: string;
  onClose: () => void;
}) {
  const [users, setUsers] = useState<Profile[]>([]);
  const [isPrivateHidden, setIsPrivateHidden] = useState(false);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    apiRequest<{ users: Profile[]; isPrivateHidden?: boolean }>(`/api/users/${userId}/${mode}`)
      .then((res) => {
        setUsers(res.users || []);
        setIsPrivateHidden(Boolean(res.isPrivateHidden));
      })
      .catch(() => setUsers([]))
      .finally(() => setLoading(false));
  }, [userId, mode]);

  return (
    <div className="fixed inset-0 z-[75] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
      <div className="flex max-h-[80vh] w-full max-w-md flex-col overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between border-b border-neutral-200 px-5 py-4 dark:border-neutral-800">
          <h3 className="text-base font-bold text-neutral-900 dark:text-white">
            {title || (mode === 'followers' ? 'Followers' : 'Following')}
          </h3>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close list"
            className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={18} />
          </button>
        </div>
        <div className="flex-1 overflow-y-auto p-5">
          {loading ? (
            <div className="flex items-center justify-center py-10 text-xs text-neutral-500">
              <Loader2 size={16} className="mr-2 animate-spin" /> Loading...
            </div>
          ) : isPrivateHidden ? (
            <div className="flex flex-col items-center py-10 text-center text-xs text-neutral-500">
              <Lock size={28} className="mb-2 text-neutral-400" />
              <div className="font-bold text-neutral-800 dark:text-neutral-200">This account is private</div>
              <p className="mt-1">Follow this user to see their {mode}.</p>
            </div>
          ) : users.length === 0 ? (
            <div className="py-10 text-center text-xs text-neutral-500">No {mode} to show yet.</div>
          ) : (
            <div className="space-y-2.5">
              {users.map((u) => (
                <div
                  key={u.id}
                  className="flex items-center gap-3 rounded-2xl border border-neutral-200 p-3 dark:border-neutral-800"
                >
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
        </div>
      </div>
    </div>
  );
}

export interface ProfileModalProps {
  mode: 'edit_self' | 'view_user';
  currentUser?: Profile | null;
  selfMeta?: SelfMeta | null;
  targetUserId?: string;
  initialProfile?: Partial<Profile> | null;
  onClose: () => void;
  onSaved?: (profile: Profile, selfMeta?: SelfMeta) => void;
  onChat?: (userId: string) => void;
  onCall?: (userId: string, type: 'audio' | 'video') => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}

export function ProfileModal({
  mode,
  currentUser,
  selfMeta,
  targetUserId,
  initialProfile,
  onClose,
  onSaved,
  onChat,
  onCall,
  onNotify
}: ProfileModalProps) {
  if (mode === 'edit_self') {
    return (
      <EditSelfProfileModal
        currentUser={currentUser || null}
        selfMeta={selfMeta || null}
        onClose={onClose}
        onSaved={onSaved}
        onNotify={onNotify}
      />
    );
  }

  return (
    <ViewPublicProfileModal
      userId={targetUserId || initialProfile?.id || ''}
      initialProfile={initialProfile}
      onClose={onClose}
      onChat={onChat}
      onCall={onCall}
      onNotify={onNotify}
    />
  );
}

function EditSelfProfileModal({
  currentUser,
  selfMeta,
  onClose,
  onSaved,
  onNotify
}: {
  currentUser: Profile | null;
  selfMeta: SelfMeta | null;
  onClose: () => void;
  onSaved?: (profile: Profile, selfMeta?: SelfMeta) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const splitPhone = splitE164PhoneNumber(selfMeta?.phoneNumber);
  const [displayName, setDisplayName] = useState(currentUser?.display_name || '');
  const [username, setUsername] = useState(currentUser?.username || '');
  const [bio, setBio] = useState(currentUser?.bio || '');
  const [gender, setGender] = useState(currentUser?.gender || 'Prefer not to say');
  const [country, setCountry] = useState(currentUser?.country || 'India');
  const [dialCode, setDialCode] = useState(splitPhone.dialCode);
  const [localPhone, setLocalPhone] = useState(splitPhone.localNumber);
  const [age, setAge] = useState(selfMeta?.age ? String(selfMeta.age) : '');

  const [avatarUrl, setAvatarUrl] = useState<string | null>(currentUser?.avatar_url || null);
  const [cloudinaryPublicId, setCloudinaryPublicId] = useState<string | null>(
    selfMeta?.cloudinaryPublicId || currentUser?.cloudinary_public_id || null
  );
  const [localPreview, setLocalPreview] = useState<string | null>(null);
  const [uploadingPhoto, setUploadingPhoto] = useState(false);
  const [photoSavedBadge, setPhotoSavedBadge] = useState(false);
  const fileRef = useRef<HTMLInputElement | null>(null);

  const [checkingUser, setCheckingUser] = useState(false);
  const [userCheckMsg, setUserCheckMsg] = useState<{ status: 'same' | 'available' | 'taken' | 'invalid'; text: string }>({
    status: 'same',
    text: 'Your current username'
  });

  const [saving, setSaving] = useState(false);
  const [savedNotice, setSavedNotice] = useState(false);
  const [error, setError] = useState('');

  // Ensure private meta is hydrated even if parent didn't pass selfMeta yet
  useEffect(() => {
    if (selfMeta?.phoneNumber || selfMeta?.age) return;
    apiRequest<{ selfMeta?: SelfMeta }>('/api/profiles/me')
      .then((res) => {
        if (res.selfMeta) {
          const parsed = splitE164PhoneNumber(res.selfMeta.phoneNumber);
          if (parsed.localNumber) {
            setDialCode(parsed.dialCode);
            setLocalPhone(parsed.localNumber);
          }
          if (res.selfMeta.age) setAge(String(res.selfMeta.age));
          if (res.selfMeta.cloudinaryPublicId) setCloudinaryPublicId(res.selfMeta.cloudinaryPublicId);
        }
      })
      .catch(() => {});
  }, []);

  useEffect(() => {
    return () => {
      if (localPreview) URL.revokeObjectURL(localPreview);
    };
  }, [localPreview]);

  useEffect(() => {
    const clean = username.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30);
    if (currentUser && clean === currentUser.username.toLowerCase()) {
      setUserCheckMsg({ status: 'same', text: 'Your current username' });
      setCheckingUser(false);
      return;
    }
    if (clean.length < 3) {
      setUserCheckMsg({ status: 'invalid', text: 'Minimum 3 characters (a-z, 0-9, _)' });
      setCheckingUser(false);
      return;
    }

    let cancelled = false;
    setCheckingUser(true);
    const timer = setTimeout(() => {
      void checkUsernameAvailability(clean, currentUser?.id)
        .then((res) => {
          if (cancelled) return;
          if (res.available) {
            setUserCheckMsg({ status: 'available', text: `✓ @${clean} is available!` });
          } else {
            setUserCheckMsg({ status: 'taken', text: `✕ @${clean} is already taken.` });
          }
        })
        .catch(() => {})
        .finally(() => {
          if (!cancelled) setCheckingUser(false);
        });
    }, 400);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [username, currentUser?.id, currentUser?.username]);

  const handlePhotoUpload = async (file: File | undefined) => {
    if (!file) return;
    setError('');
    setPhotoSavedBadge(false);
    if (!file.type.startsWith('image/')) {
      setError('Choose a valid image file (JPG, PNG, or WebP).');
      return;
    }
    const blobUrl = URL.createObjectURL(file);
    setLocalPreview(blobUrl);
    setUploadingPhoto(true);
    try {
      const uploaded = await replaceProfilePictureInCloudinary(file, cloudinaryPublicId);
      await preloadImage(uploaded.url);
      setAvatarUrl(uploaded.url);
      setCloudinaryPublicId(uploaded.cloudinaryPublicId || null);
      setLocalPreview(null);
      URL.revokeObjectURL(blobUrl);

      // Persist avatar immediately so user sees real "Photo saved" badge
      const res = await apiRequest<{ profile: Profile; selfMeta?: SelfMeta }>('/api/profiles/me', {
        method: 'PATCH',
        body: { avatarUrl: uploaded.url, cloudinaryPublicId: uploaded.cloudinaryPublicId || null }
      });
      onSaved?.(res.profile, res.selfMeta);
      setPhotoSavedBadge(true);
      setTimeout(() => setPhotoSavedBadge(false), 3000);
    } catch (err) {
      setLocalPreview(null);
      URL.revokeObjectURL(blobUrl);
      setError(err instanceof Error ? err.message : 'Unable to upload profile photo (max 1 MB).');
    } finally {
      setUploadingPhoto(false);
      if (fileRef.current) fileRef.current.value = '';
    }
  };

  const handleRemovePhoto = async () => {
    const oldId = cloudinaryPublicId;
    setAvatarUrl(null);
    setCloudinaryPublicId(null);
    setLocalPreview(null);
    setUploadingPhoto(true);
    try {
      if (oldId) void removeProfilePictureFromCloudinary(oldId).catch(() => {});
      const res = await apiRequest<{ profile: Profile; selfMeta?: SelfMeta }>('/api/profiles/me', {
        method: 'PATCH',
        body: { avatarUrl: null, cloudinaryPublicId: null }
      });
      onSaved?.(res.profile, res.selfMeta);
      setPhotoSavedBadge(true);
      setTimeout(() => setPhotoSavedBadge(false), 2500);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to remove photo.');
    } finally {
      setUploadingPhoto(false);
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSavedNotice(false);

    const cleanName = displayName.trim();
    const cleanUser = username.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30);
    const cleanBio = bio.trim();
    const phoneDigits = localPhone.replace(/\D/g, '');
    const parsedAge = age ? Number(age) : undefined;

    if (!cleanName) {
      setError('Display Name is required.');
      return;
    }
    if (cleanUser.length < 3 || userCheckMsg.status === 'taken') {
      setError('Please pick a valid, available @username.');
      return;
    }
    if (phoneDigits && (phoneDigits.length < 7 || phoneDigits.length > 15)) {
      setError('Enter a valid phone number (7–15 digits).');
      return;
    }
    if (parsedAge !== undefined && (!Number.isInteger(parsedAge) || parsedAge < 18 || parsedAge > 120)) {
      setError('Age must be between 18 and 120.');
      return;
    }

    setSaving(true);
    try {
      const checks = await Promise.all([
        validateTextAgainstBannedWords(cleanName, 'Display Name'),
        validateTextAgainstBannedWords(cleanUser, 'Username'),
        validateTextAgainstBannedWords(cleanBio, 'Bio')
      ]);
      const failed = checks.find((c) => !c.valid);
      if (failed) {
        setError(failed.error || 'Profile contains restricted wording.');
        setSaving(false);
        return;
      }

      const payload: Record<string, unknown> = {
        displayName: cleanName,
        username: cleanUser,
        bio: cleanBio,
        gender,
        country,
        avatarUrl,
        cloudinaryPublicId
      };
      if (phoneDigits) payload.phoneNumber = `${dialCode}${phoneDigits}`;
      if (parsedAge !== undefined) payload.age = parsedAge;

      const res = await apiRequest<{ profile: Profile; selfMeta?: SelfMeta }>('/api/profiles/me', {
        method: 'PATCH',
        body: payload
      });
      onSaved?.(res.profile, res.selfMeta);
      setSavedNotice(true);
      onNotify?.('Profile saved successfully', 'success');
      setTimeout(() => {
        onClose();
      }, 650);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to save profile changes.');
    } finally {
      setSaving(false);
    }
  };

  const previewUrl = localPreview || avatarUrl;

  return (
    <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-3 backdrop-blur-sm sm:p-6">
      <div className="flex max-h-[90vh] w-full max-w-lg flex-col overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between border-b border-neutral-200 px-5 py-4 dark:border-neutral-800">
          <div>
            <h3 className="text-base font-bold text-neutral-900 dark:text-white">Edit Profile</h3>
            <p className="text-xs text-neutral-500 dark:text-neutral-400">
              Update your photo, public bio, and private safety details
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close edit profile"
            className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            <X size={18} />
          </button>
        </div>

        <form onSubmit={handleSave} className="flex-1 space-y-4 overflow-y-auto p-5">
          {/* Avatar */}
          <div className="flex flex-wrap items-center gap-4 rounded-2xl border border-neutral-200 bg-neutral-50/70 p-4 dark:border-neutral-800 dark:bg-neutral-950/60">
            <div className="relative h-20 w-20 shrink-0 overflow-hidden rounded-3xl border-2 border-blue-500/30 bg-blue-50 dark:bg-blue-950/40">
              {previewUrl ? (
                <img src={previewUrl} alt="Avatar" className="h-full w-full object-cover" />
              ) : (
                <div className="flex h-full w-full items-center justify-center text-2xl font-bold text-blue-600 dark:text-blue-400">
                  {(displayName || username || 'U').slice(0, 1).toUpperCase()}
                </div>
              )}
              {uploadingPhoto && (
                <div className="absolute inset-0 flex items-center justify-center bg-black/50 text-white">
                  <Loader2 size={20} className="animate-spin" />
                </div>
              )}
            </div>
            <div className="space-y-2">
              <div className="flex flex-wrap items-center gap-2">
                <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl bg-blue-600 px-3.5 py-2 text-xs font-bold text-white shadow-sm hover:bg-blue-500">
                  <Camera size={14} /> {previewUrl ? 'Replace Photo' : 'Upload Photo'}
                  <input
                    ref={fileRef}
                    type="file"
                    accept="image/*"
                    className="hidden"
                    onChange={(e) => void handlePhotoUpload(e.target.files?.[0])}
                  />
                </label>
                {previewUrl && (
                  <button
                    type="button"
                    disabled={uploadingPhoto}
                    onClick={() => void handleRemovePhoto()}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-red-200 bg-white px-3 py-2 text-xs font-semibold text-red-600 hover:bg-red-50 dark:border-red-900/60 dark:bg-neutral-900 dark:text-red-400"
                  >
                    <Trash2 size={13} /> Remove Photo
                  </button>
                )}
              </div>
              <div className="flex items-center gap-2">
                <span className="text-[11px] text-neutral-500">Max 1 MB (auto-compressed)</span>
                {photoSavedBadge && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300">
                    <CheckCircle2 size={11} /> Photo saved
                  </span>
                )}
              </div>
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                Display Name
              </label>
              <input
                required
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                @username
              </label>
              <div className="relative">
                <span className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-sm text-neutral-400">@</span>
                <input
                  required
                  value={username}
                  onChange={(e) => setUsername(e.target.value.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30))}
                  className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 py-2.5 pl-8 pr-8 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
                />
                {checkingUser && (
                  <Loader2 size={14} className="absolute right-3 top-1/2 -translate-y-1/2 animate-spin text-neutral-400" />
                )}
              </div>
              <p
                className={`mt-1 text-[11px] font-medium ${
                  userCheckMsg.status === 'available'
                    ? 'text-emerald-600 dark:text-emerald-400'
                    : userCheckMsg.status === 'taken' || userCheckMsg.status === 'invalid'
                      ? 'text-red-600 dark:text-red-400'
                      : 'text-neutral-500 dark:text-neutral-400'
                }`}
              >
                {userCheckMsg.text}
              </p>
            </div>
          </div>

          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">Bio</label>
            <textarea
              rows={3}
              maxLength={300}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 p-3 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
          </div>

          <div>
            <label className="mb-1.5 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">Gender</label>
            <div className="grid grid-cols-2 gap-1.5 sm:grid-cols-5">
              {GENDER_OPTIONS.map((opt) => (
                <button
                  key={opt.value}
                  type="button"
                  onClick={() => setGender(opt.value)}
                  className={`rounded-xl border px-2 py-2 text-[11px] font-semibold transition ${
                    gender.toLowerCase() === opt.value.toLowerCase()
                      ? 'border-blue-600 bg-blue-50 text-blue-700 dark:bg-blue-950/60 dark:text-blue-300'
                      : 'border-neutral-200 bg-neutral-50 text-neutral-600 dark:border-neutral-700 dark:bg-neutral-950 dark:text-neutral-300'
                  }`}
                >
                  <div>{opt.emoji}</div>
                  <div className="mt-0.5 truncate">{opt.label}</div>
                </button>
              ))}
            </div>
          </div>

          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">Country</label>
            <select
              value={country}
              onChange={(e) => setCountry(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            >
              {WORLD_COUNTRIES.map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </select>
          </div>

          {/* Private Details */}
          <div className="space-y-3 rounded-2xl border border-neutral-200 bg-neutral-50/70 p-4 dark:border-neutral-800 dark:bg-neutral-950/60">
            <div className="flex items-center gap-1.5 text-xs font-bold text-neutral-800 dark:text-neutral-200">
              <Lock size={13} className="text-emerald-600 dark:text-emerald-400" /> Private Details (Never shown publicly)
            </div>
            <div className="grid gap-3 sm:grid-cols-3">
              <div className="sm:col-span-2">
                <label className="mb-1 block text-[11px] font-semibold text-neutral-600 dark:text-neutral-400">
                  Phone Number
                </label>
                <div className="flex gap-1.5">
                  <select
                    value={dialCode}
                    onChange={(e) => setDialCode(e.target.value)}
                    aria-label="Phone dial code"
                    className="w-24 shrink-0 rounded-xl border border-neutral-200 bg-white px-2 py-2 text-xs font-semibold dark:border-neutral-700 dark:bg-neutral-900 dark:text-white"
                  >
                    {PHONE_COUNTRIES.map((c) => (
                      <option key={`${c.iso}-${c.dial}`} value={c.dial}>
                        {c.flag} {c.dial}
                      </option>
                    ))}
                  </select>
                  <input
                    type="tel"
                    value={localPhone}
                    onChange={(e) => setLocalPhone(e.target.value.replace(/\D/g, '').slice(0, 15))}
                    placeholder="9876543210"
                    className="flex-1 rounded-xl border border-neutral-200 bg-white px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-900 dark:text-white"
                  />
                </div>
              </div>
              <div>
                <label className="mb-1 block text-[11px] font-semibold text-neutral-600 dark:text-neutral-400">
                  Age (18+)
                </label>
                <input
                  type="number"
                  min={18}
                  max={120}
                  value={age}
                  onChange={(e) => setAge(e.target.value)}
                  placeholder="18+"
                  className="w-full rounded-xl border border-neutral-200 bg-white px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-900 dark:text-white"
                />
              </div>
            </div>
          </div>

          {error && (
            <div className="flex items-start gap-2 rounded-2xl border border-red-200 bg-red-50 p-3 text-xs text-red-700 dark:border-red-900/60 dark:bg-red-950/40 dark:text-red-300">
              <AlertCircle size={14} className="mt-0.5 shrink-0" />
              <span>{error}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={saving || uploadingPhoto || userCheckMsg.status === 'taken'}
            className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-sm font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500 disabled:opacity-60"
          >
            {saving ? (
              <>
                <Loader2 size={16} className="animate-spin" /> Saving...
              </>
            ) : savedNotice ? (
              <>
                <CheckCircle2 size={16} /> Saved
              </>
            ) : (
              'Save Changes'
            )}
          </button>
        </form>
      </div>
    </div>
  );
}

function ViewPublicProfileModal({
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
  onChat?: (userId: string) => void;
  onCall?: (userId: string, type: 'audio' | 'video') => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [profile, setProfile] = useState<Profile | null>(
    initialProfile ? (initialProfile as Profile) : null
  );
  const [loading, setLoading] = useState(true);
  const [menuOpen, setMenuOpen] = useState(false);
  const [confirmBlock, setConfirmBlock] = useState(false);
  const [reporting, setReporting] = useState(false);
  const [reportReason, setReportReason] = useState('Harassment');
  const [qrOpen, setQrOpen] = useState(false);
  const [followsModal, setFollowsModal] = useState<'followers' | 'following' | null>(null);

  const load = async () => {
    if (!userId) return;
    setLoading(true);
    try {
      const res = await apiRequest<{ profile: Profile }>(`/api/users/${userId}`);
      setProfile(res.profile);
    } catch {}
    setLoading(false);
  };

  useEffect(() => {
    void load();
  }, [userId]);

  const toggleFollow = async () => {
    if (!profile) return;
    if (profile.isFollowing || profile.requestPending) {
      await apiRequest(`/api/users/${profile.id}/follow`, { method: 'DELETE' });
      onNotify?.(profile.requestPending ? 'Follow request canceled' : 'Unfollowed', 'info');
    } else {
      await apiRequest(`/api/users/${profile.id}/follow`, { method: 'POST' });
      onNotify?.(profile.is_private ? 'Follow request sent' : 'Now following', 'success');
    }
    void load();
  };

  const toggleBlock = async () => {
    if (!profile) return;
    if (profile.blockedByMe) {
      await apiRequest(`/api/blocks/${profile.id}`, { method: 'DELETE' });
      onNotify?.(`Unblocked @${profile.username}`, 'info');
      setConfirmBlock(false);
      void load();
    } else {
      await apiRequest(`/api/blocks/${profile.id}`, { method: 'POST' });
      onNotify?.(`Blocked @${profile.username}`, 'info');
      onClose();
    }
  };

  const submitReport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profile) return;
    await apiRequest('/api/reports/user', {
      method: 'POST',
      body: { reportedUserId: profile.id, reason: reportReason, description: 'Reported from public profile modal' }
    });
    setReporting(false);
    setMenuOpen(false);
    onNotify?.('Report submitted for moderation review', 'success');
  };

  const joinedYear = profile?.created_at ? new Date(profile.created_at).getFullYear() : new Date().getFullYear();

  return (
    <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
      <div className="relative w-full max-w-md rounded-3xl border border-neutral-200 bg-white p-6 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Profile</h3>
          <div className="flex items-center gap-1">
            {profile && (
              <button
                type="button"
                onClick={() => setQrOpen(true)}
                title="Share Profile QR"
                aria-label="Share Profile QR"
                className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-500 hover:bg-neutral-100 hover:text-blue-600 dark:hover:bg-neutral-800"
              >
                <QrCode size={16} />
              </button>
            )}
            {profile && (
              <div className="relative">
                <button
                  type="button"
                  onClick={() => setMenuOpen((v) => !v)}
                  aria-label="More profile options"
                  className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
                >
                  <MoreVertical size={16} />
                </button>
                {menuOpen && (
                  <div className="absolute right-0 top-10 z-20 w-44 overflow-hidden rounded-2xl border border-neutral-200 bg-white py-1 shadow-xl dark:border-neutral-700 dark:bg-neutral-900">
                    <button
                      type="button"
                      onClick={() => {
                        setMenuOpen(false);
                        setReporting(true);
                      }}
                      className="flex w-full items-center gap-2 px-3.5 py-2.5 text-left text-xs font-semibold text-amber-600 hover:bg-neutral-50 dark:hover:bg-neutral-800"
                    >
                      <Flag size={13} /> Report User
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setMenuOpen(false);
                        setConfirmBlock(true);
                      }}
                      className="flex w-full items-center gap-2 px-3.5 py-2.5 text-left text-xs font-semibold text-red-600 hover:bg-red-50 dark:hover:bg-red-950/30"
                    >
                      <Ban size={13} /> {profile.blockedByMe ? 'Unblock User' : 'Block User'}
                    </button>
                  </div>
                )}
              </div>
            )}
            <button
              type="button"
              onClick={onClose}
              aria-label="Close profile"
              className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
            >
              <X size={18} />
            </button>
          </div>
        </div>

        {loading && !profile ? (
          <div className="flex items-center justify-center py-12 text-xs text-neutral-500">
            <Loader2 size={16} className="mr-2 animate-spin" /> Loading profile...
          </div>
        ) : profile ? (
          <div className="mt-4">
            <div className="flex flex-col items-center text-center">
              <UserAvatar src={profile.avatar_url} name={profile.display_name} size="xl" online={Boolean(profile.is_online)} />
              <div className="mt-3 flex items-center gap-1.5">
                <h2 className="text-lg font-bold text-neutral-900 dark:text-white">{profile.display_name}</h2>
                {profile.is_verified && <VerifiedBadge size={17} />}
              </div>
              <span className="mt-0.5 rounded-full bg-neutral-100 px-2.5 py-0.5 text-xs font-medium text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300">
                @{profile.username}
              </span>
              {profile.bio && (
                <p className="mt-2.5 max-w-xs text-xs leading-relaxed text-neutral-600 dark:text-neutral-300">
                  {profile.bio}
                </p>
              )}

              {/* Clickable Followers & Following pills */}
              <div className="mt-4 flex items-center gap-2.5">
                <button
                  type="button"
                  onClick={() => setFollowsModal('followers')}
                  className="rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-1.5 text-xs transition hover:border-blue-400 hover:bg-blue-50/40 dark:border-neutral-800 dark:bg-neutral-950"
                >
                  <strong className="font-bold text-neutral-900 dark:text-white">{profile.followersCount ?? 0}</strong>{' '}
                  <span className="text-neutral-500">Followers</span>
                </button>
                <button
                  type="button"
                  onClick={() => setFollowsModal('following')}
                  className="rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-1.5 text-xs transition hover:border-blue-400 hover:bg-blue-50/40 dark:border-neutral-800 dark:bg-neutral-950"
                >
                  <strong className="font-bold text-neutral-900 dark:text-white">{profile.followingCount ?? 0}</strong>{' '}
                  <span className="text-neutral-500">Following</span>
                </button>
              </div>

              <div className="mt-3 flex flex-wrap items-center justify-center gap-1.5 text-[11px] text-neutral-500 dark:text-neutral-400">
                {profile.gender && (
                  <span className="rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                    {getGenderDisplay(profile.gender)}
                  </span>
                )}
                {profile.country && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                    <Globe size={11} /> {profile.country}
                  </span>
                )}
                <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                  <Calendar size={11} /> Joined {joinedYear}
                </span>
              </div>
            </div>

            {/* Action Buttons */}
            <div className="mt-5 grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => void toggleFollow()}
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
                  onChat?.(profile.id);
                }}
                className="flex items-center justify-center gap-1.5 rounded-2xl border border-neutral-200 bg-white py-2.5 text-xs font-semibold text-neutral-700 hover:bg-neutral-50 dark:border-neutral-700 dark:bg-neutral-800 dark:text-neutral-200"
              >
                <MessageSquare size={14} /> Message
              </button>
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => {
                    onClose();
                    onCall?.(profile.id, 'audio');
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
                    onCall?.(profile.id, 'video');
                  }}
                  aria-label="Video call"
                  className="flex items-center justify-center rounded-2xl border border-neutral-200 bg-white py-2.5 text-blue-600 hover:bg-blue-50 dark:border-neutral-700 dark:bg-neutral-800 dark:text-blue-400"
                >
                  <Video size={15} />
                </button>
              </div>
            </div>

            {confirmBlock && (
              <div className="mt-4 rounded-2xl border border-red-200 bg-red-50 p-3 text-xs dark:border-red-900/60 dark:bg-red-950/30">
                <p className="font-semibold text-red-700 dark:text-red-300">
                  {profile.blockedByMe
                    ? `Unblock @${profile.username}?`
                    : `Block @${profile.username}? They will no longer be able to message or call you.`}
                </p>
                <div className="mt-2.5 flex gap-2">
                  <button
                    type="button"
                    onClick={() => setConfirmBlock(false)}
                    className="flex-1 rounded-xl border border-neutral-200 bg-white py-1.5 font-semibold text-neutral-700 dark:border-neutral-700 dark:bg-neutral-900 dark:text-neutral-300"
                  >
                    Cancel
                  </button>
                  <button
                    type="button"
                    onClick={() => void toggleBlock()}
                    className="flex-1 rounded-xl bg-red-600 py-1.5 font-bold text-white"
                  >
                    {profile.blockedByMe ? 'Unblock' : 'Block'}
                  </button>
                </div>
              </div>
            )}

            {reporting && (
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
                  <button
                    type="button"
                    onClick={() => setReporting(false)}
                    className="flex-1 rounded-xl border border-neutral-200 py-1.5 text-xs dark:border-neutral-700 dark:text-neutral-300"
                  >
                    Cancel
                  </button>
                  <button type="submit" className="flex-1 rounded-xl bg-red-600 py-1.5 text-xs font-bold text-white">
                    Submit Report
                  </button>
                </div>
              </form>
            )}
          </div>
        ) : (
          <div className="py-12 text-center text-xs text-neutral-500">User not found.</div>
        )}
      </div>

      {qrOpen && profile && (
        <ProfileQrModal open={qrOpen} initialTab="my_qr" myProfile={profile} onClose={() => setQrOpen(false)} />
      )}
      {followsModal && profile && (
        <FollowsListModalByUser
          userId={profile.id}
          mode={followsModal}
          onClose={() => setFollowsModal(null)}
        />
      )}
    </div>
  );
}
