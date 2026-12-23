import React, { useEffect, useRef, useState } from 'react';
import {
  Camera,
  CheckCircle2,
  AlertCircle,
  Loader2,
  LogOut,
  Radio,
  ShieldCheck,
  Trash2,
  Lock
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import {
  checkUsernameAvailability,
  deriveInitialUsername,
  GENDER_OPTIONS,
  PHONE_COUNTRIES,
  preloadImage,
  removeProfilePictureFromCloudinary,
  replaceProfilePictureInCloudinary,
  validateTextAgainstBannedWords,
  WORLD_COUNTRIES
} from '../../lib/profileHelpers';
import type { AuthUser, Profile, SelfMeta } from '../../lib/types';

export interface OnboardingScreenProps {
  existingProfile?: Profile | null;
  prefillName?: string | null;
  prefillEmail?: string | null;
  prefillAvatar?: string | null;
  onCompleted: (payload: { user: AuthUser; profile: Profile; selfMeta?: SelfMeta }) => void;
  onSignOut: () => void;
}

export function OnboardingScreen({
  existingProfile,
  prefillName,
  prefillEmail,
  prefillAvatar,
  onCompleted,
  onSignOut
}: OnboardingScreenProps) {
  const initialName = prefillName || existingProfile?.display_name || '';
  const initialAvatar = prefillAvatar || existingProfile?.avatar_url || null;
  const initialUsername = existingProfile?.username || deriveInitialUsername(prefillEmail, initialName);

  const [displayName, setDisplayName] = useState(initialName);
  const [username, setUsername] = useState(initialUsername);
  const [gender, setGender] = useState(existingProfile?.gender || 'Prefer not to say');
  const [country, setCountry] = useState(existingProfile?.country || 'India');
  const [dialCode, setDialCode] = useState('+91');
  const [phoneDigits, setPhoneDigits] = useState('');
  const [age, setAge] = useState('');
  const [confirmed18Plus, setConfirmed18Plus] = useState(false);
  const [bio, setBio] = useState(existingProfile?.bio || 'Hey there! I am using LiveConnect.');

  // Avatar state with instant local preview + Cloudinary public ID tracking
  const [avatarUrl, setAvatarUrl] = useState<string | null>(initialAvatar);
  const [cloudinaryPublicId, setCloudinaryPublicId] = useState<string | null>(
    existingProfile?.cloudinary_public_id || null
  );
  const [localPreview, setLocalPreview] = useState<string | null>(null);
  const [uploadingAvatar, setUploadingAvatar] = useState(false);
  const [avatarNotice, setAvatarNotice] = useState('');
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  // Debounced live username check
  const [checkingUsername, setCheckingUsername] = useState(false);
  const [usernameState, setUsernameState] = useState<{
    status: 'idle' | 'available' | 'taken' | 'invalid';
    message: string;
    suggestion?: string;
  }>({ status: 'idle', message: '' });

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    return () => {
      if (localPreview) URL.revokeObjectURL(localPreview);
    };
  }, [localPreview]);

  useEffect(() => {
    const clean = username.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30);
    if (!clean) {
      setUsernameState({ status: 'idle', message: '' });
      return;
    }
    if (clean.length < 3) {
      setUsernameState({
        status: 'invalid',
        message: 'Username must be at least 3 characters (letters, numbers, underscore).'
      });
      return;
    }

    let cancelled = false;
    setCheckingUsername(true);
    const timer = setTimeout(() => {
      void checkUsernameAvailability(clean, existingProfile?.id)
        .then((res) => {
          if (cancelled) return;
          if (res.available) {
            setUsernameState({ status: 'available', message: `@${clean} is available!` });
          } else {
            setUsernameState({
              status: 'taken',
              message: res.reason || `@${clean} is already taken.`,
              suggestion: res.suggestion
            });
          }
        })
        .catch(() => {
          if (!cancelled) setUsernameState({ status: 'idle', message: '' });
        })
        .finally(() => {
          if (!cancelled) setCheckingUsername(false);
        });
    }, 400);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [username, existingProfile?.id]);

  const handlePhotoChange = async (file: File | undefined) => {
    if (!file) return;
    setError('');
    setAvatarNotice('');
    if (!file.type.startsWith('image/')) {
      setError('Please select a valid image file (JPG, PNG, or WebP).');
      return;
    }
    const blobUrl = URL.createObjectURL(file);
    setLocalPreview(blobUrl);
    setUploadingAvatar(true);
    try {
      const uploaded = await replaceProfilePictureInCloudinary(file, cloudinaryPublicId);
      await preloadImage(uploaded.url);
      setAvatarUrl(uploaded.url);
      setCloudinaryPublicId(uploaded.cloudinaryPublicId || null);
      setLocalPreview(null);
      URL.revokeObjectURL(blobUrl);
      setAvatarNotice('Photo ready');
    } catch (err) {
      setLocalPreview(null);
      URL.revokeObjectURL(blobUrl);
      setError(err instanceof Error ? err.message : 'Unable to upload profile photo (max 1 MB).');
    } finally {
      setUploadingAvatar(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  };

  const handleRemovePhoto = async () => {
    const oldId = cloudinaryPublicId;
    setAvatarUrl(null);
    setCloudinaryPublicId(null);
    setLocalPreview(null);
    setAvatarNotice('');
    if (oldId) {
      void removeProfilePictureFromCloudinary(oldId).catch(() => {});
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');

    const cleanName = displayName.trim();
    const cleanUser = username.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30);
    const cleanDigits = phoneDigits.replace(/\D/g, '');
    const parsedAge = Number(age);
    const cleanBio = bio.trim() || 'Hey there! I am using LiveConnect.';

    if (!cleanName) {
      setError('Display Name is required.');
      return;
    }
    if (cleanUser.length < 3) {
      setError('Choose a @username with at least 3 characters (a-z, 0-9, _).');
      return;
    }
    if (cleanDigits.length < 7 || cleanDigits.length > 15) {
      setError('Enter a valid private phone number (7–15 digits).');
      return;
    }
    if (!Number.isInteger(parsedAge) || parsedAge < 18 || parsedAge > 120) {
      setError('You must enter a valid age between 18 and 120.');
      return;
    }
    if (!confirmed18Plus) {
      setError('Please confirm that you are 18 years or older.');
      return;
    }

    setBusy(true);
    try {
      // Banned-word checks on display name, username, and bio
      const nameCheck = await validateTextAgainstBannedWords(cleanName, 'Display Name');
      if (!nameCheck.valid) {
        setError(nameCheck.error || 'Display Name contains restricted wording.');
        setBusy(false);
        return;
      }
      const userCheck = await validateTextAgainstBannedWords(cleanUser, 'Username');
      if (!userCheck.valid) {
        setError(userCheck.error || 'Username contains restricted wording.');
        setBusy(false);
        return;
      }
      const bioCheck = await validateTextAgainstBannedWords(cleanBio, 'Bio');
      if (!bioCheck.valid) {
        setError(bioCheck.error || 'Bio contains restricted wording.');
        setBusy(false);
        return;
      }

      // Re-verify username availability on submit
      const avail = await checkUsernameAvailability(cleanUser, existingProfile?.id);
      if (!avail.available) {
        setUsernameState({
          status: 'taken',
          message: avail.reason || `@${cleanUser} is already taken.`,
          suggestion: avail.suggestion
        });
        setError(`@${cleanUser} is no longer available. Please choose another username.`);
        setBusy(false);
        return;
      }

      const fullPhone = `${dialCode}${cleanDigits}`;
      const res = await apiRequest<{ user: AuthUser; profile: Profile }>('/api/auth/onboarding/complete', {
        method: 'POST',
        body: {
          displayName: cleanName,
          username: cleanUser,
          gender,
          country,
          phoneNumber: fullPhone,
          age: parsedAge,
          bio: cleanBio,
          avatarUrl,
          cloudinaryPublicId
        }
      });

      onCompleted({
        user: res.user,
        profile: res.profile,
        selfMeta: {
          email: res.user.email,
          phoneNumber: fullPhone,
          age: parsedAge,
          cloudinaryPublicId,
          needsProfileCompletion: false
        }
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to save your profile. Please try again.');
    } finally {
      setBusy(false);
    }
  };

  const displayedPhoto = localPreview || avatarUrl;

  return (
    <div className="flex min-h-screen items-center justify-center bg-neutral-50/50 p-4 text-neutral-900 dark:bg-neutral-950 dark:text-neutral-100">
      <div className="w-full max-w-xl overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-xl dark:border-neutral-800 dark:bg-neutral-900">
        {/* Top Header */}
        <div className="flex items-center justify-between border-b border-neutral-200 px-6 py-4 dark:border-neutral-800">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-lg shadow-blue-500/20">
              <Radio size={20} />
            </div>
            <div>
              <h1 className="text-lg font-bold text-neutral-900 dark:text-white">Set Up Your Profile</h1>
              <p className="text-xs text-neutral-500 dark:text-neutral-400">
                Personalize your LiveConnect identity to get started
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onSignOut}
            className="flex min-h-[40px] items-center gap-1.5 rounded-xl px-3 text-xs font-semibold text-neutral-500 hover:bg-neutral-100 hover:text-neutral-900 dark:text-neutral-400 dark:hover:bg-neutral-800 dark:hover:text-white"
          >
            <LogOut size={14} /> Sign Out
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4 p-6">
          {/* Avatar Uploader */}
          <div className="flex flex-wrap items-center gap-4 rounded-2xl border border-neutral-200 bg-neutral-50/70 p-4 dark:border-neutral-800 dark:bg-neutral-950/60">
            <div className="relative h-20 w-20 shrink-0 overflow-hidden rounded-3xl border-2 border-blue-500/30 bg-blue-50 dark:bg-blue-950/40">
              {displayedPhoto ? (
                <img src={displayedPhoto} alt="Profile preview" className="h-full w-full object-cover" />
              ) : (
                <div className="flex h-full w-full items-center justify-center text-2xl font-bold text-blue-600 dark:text-blue-400">
                  {(displayName || username || 'U').slice(0, 1).toUpperCase()}
                </div>
              )}
              {uploadingAvatar && (
                <div className="absolute inset-0 flex items-center justify-center bg-black/50 text-white">
                  <Loader2 size={20} className="animate-spin" />
                </div>
              )}
            </div>
            <div className="min-w-0 flex-1 space-y-2">
              <div>
                <div className="text-sm font-bold text-neutral-900 dark:text-white">Profile Photo</div>
                <p className="text-xs text-neutral-500 dark:text-neutral-400">
                  Auto-compressed to 1 MB max (JPG, PNG, WebP)
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl bg-blue-600 px-3.5 py-2 text-xs font-bold text-white shadow-sm shadow-blue-500/20 hover:bg-blue-500">
                  <Camera size={14} /> {displayedPhoto ? 'Change Photo' : 'Upload Photo'}
                  <input
                    ref={fileInputRef}
                    type="file"
                    accept="image/*"
                    className="hidden"
                    onChange={(e) => void handlePhotoChange(e.target.files?.[0])}
                  />
                </label>
                {displayedPhoto && (
                  <button
                    type="button"
                    onClick={() => void handleRemovePhoto()}
                    disabled={uploadingAvatar}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-red-200 bg-white px-3 py-2 text-xs font-semibold text-red-600 hover:bg-red-50 dark:border-red-900/60 dark:bg-neutral-900 dark:text-red-400 dark:hover:bg-red-950/30"
                  >
                    <Trash2 size={13} /> Remove Photo
                  </button>
                )}
                {avatarNotice && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2.5 py-1 text-[11px] font-bold text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300">
                    <CheckCircle2 size={12} /> {avatarNotice}
                  </span>
                )}
              </div>
            </div>
          </div>

          {/* Display Name & Username */}
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                Display Name *
              </label>
              <input
                required
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                placeholder="Your full name"
                className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                @username *
              </label>
              <div className="relative">
                <span className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-sm font-semibold text-neutral-400">
                  @
                </span>
                <input
                  required
                  value={username}
                  onChange={(e) =>
                    setUsername(e.target.value.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30))
                  }
                  placeholder="your_handle"
                  className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 py-2.5 pl-8 pr-8 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
                />
                {checkingUsername && (
                  <Loader2
                    size={14}
                    className="absolute right-3 top-1/2 -translate-y-1/2 animate-spin text-neutral-400"
                  />
                )}
              </div>
              {usernameState.status !== 'idle' && (
                <div
                  className={`mt-1 flex items-center gap-1 text-[11px] font-medium ${
                    usernameState.status === 'available'
                      ? 'text-emerald-600 dark:text-emerald-400'
                      : 'text-red-600 dark:text-red-400'
                  }`}
                >
                  {usernameState.status === 'available' ? (
                    <CheckCircle2 size={12} />
                  ) : (
                    <AlertCircle size={12} />
                  )}
                  <span>{usernameState.message}</span>
                  {usernameState.status === 'taken' && usernameState.suggestion && (
                    <button
                      type="button"
                      onClick={() => setUsername(usernameState.suggestion!)}
                      className="ml-1 font-bold text-blue-600 underline dark:text-blue-400"
                    >
                      Use @{usernameState.suggestion}
                    </button>
                  )}
                </div>
              )}
            </div>
          </div>

          {/* Gender */}
          <div>
            <label className="mb-1.5 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              Gender *
            </label>
            <div className="grid grid-cols-2 gap-2 sm:grid-cols-5">
              {GENDER_OPTIONS.map((opt) => {
                const selected = gender === opt.value;
                return (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => setGender(opt.value)}
                    className={`flex flex-col items-center justify-center rounded-2xl border px-2 py-2.5 text-center text-[11px] font-semibold transition ${
                      selected
                        ? 'border-blue-600 bg-blue-50 text-blue-700 shadow-sm dark:bg-blue-950/60 dark:text-blue-300'
                        : 'border-neutral-200 bg-neutral-50 text-neutral-600 hover:bg-neutral-100 dark:border-neutral-700 dark:bg-neutral-950 dark:text-neutral-300'
                    }`}
                  >
                    <span className="text-base leading-none">{opt.emoji}</span>
                    <span className="mt-1 leading-tight">{opt.label}</span>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Country & Age */}
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                Country *
              </label>
              <select
                value={country}
                onChange={(e) => {
                  const val = e.target.value;
                  setCountry(val);
                  const matched = PHONE_COUNTRIES.find((c) => c.name === val);
                  if (matched) setDialCode(matched.dial);
                }}
                className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              >
                {WORLD_COUNTRIES.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                Age (18+) *
              </label>
              <input
                required
                type="number"
                min={18}
                max={120}
                value={age}
                onChange={(e) => setAge(e.target.value)}
                placeholder="e.g. 24"
                className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
            </div>
          </div>

          {/* Private Phone Number */}
          <div>
            <div className="mb-1 flex items-center justify-between">
              <label className="text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                Phone Number (Private) *
              </label>
              <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-emerald-600 dark:text-emerald-400">
                <Lock size={10} /> 1 account / phone • Never shown publicly
              </span>
            </div>
            <div className="flex gap-2">
              <select
                value={dialCode}
                onChange={(e) => setDialCode(e.target.value)}
                aria-label="Phone country code"
                className="w-32 shrink-0 rounded-2xl border border-neutral-200 bg-neutral-50 px-2.5 py-2.5 text-xs font-semibold text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              >
                {PHONE_COUNTRIES.map((c) => (
                  <option key={`${c.iso}-${c.dial}`} value={c.dial}>
                    {c.flag} {c.dial} ({c.iso})
                  </option>
                ))}
              </select>
              <input
                required
                type="tel"
                value={phoneDigits}
                onChange={(e) => setPhoneDigits(e.target.value.replace(/\D/g, '').slice(0, 15))}
                placeholder="9876543210"
                className="flex-1 rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
            </div>
          </div>

          {/* Bio */}
          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              Bio (optional)
            </label>
            <textarea
              rows={2}
              maxLength={300}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder="Hey there! I am using LiveConnect."
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
          </div>

          {/* 18+ Confirmation Checkbox */}
          <label className="flex cursor-pointer items-start gap-2.5 rounded-2xl border border-neutral-200 bg-neutral-50 p-3.5 text-xs text-neutral-700 dark:border-neutral-800 dark:bg-neutral-950 dark:text-neutral-300">
            <input
              type="checkbox"
              checked={confirmed18Plus}
              onChange={(e) => setConfirmed18Plus(e.target.checked)}
              className="mt-0.5 h-4 w-4 accent-blue-600"
            />
            <span className="leading-relaxed">
              <strong className="text-neutral-900 dark:text-white">I confirm I am 18 years or older</strong> and agree to LiveConnect’s Terms of Use &amp; Privacy Policy. My phone number and age stay strictly private.
            </span>
          </label>

          {error && (
            <div className="flex items-start gap-2 rounded-2xl border border-red-200 bg-red-50 p-3 text-xs font-medium text-red-700 dark:border-red-900/60 dark:bg-red-950/40 dark:text-red-300">
              <AlertCircle size={15} className="mt-0.5 shrink-0" />
              <span>{error}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={busy || uploadingAvatar || usernameState.status === 'taken'}
            className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-sm font-bold text-white shadow-lg shadow-blue-500/20 transition hover:bg-blue-500 disabled:opacity-60"
          >
            {busy ? <Loader2 size={16} className="animate-spin" /> : <ShieldCheck size={16} />}
            {busy ? 'Saving Your Profile...' : 'Complete Setup & Continue'}
          </button>
        </form>
      </div>
    </div>
  );
}
