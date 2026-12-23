import React, { useState } from 'react';
import { ShieldCheck, Camera, CheckCircle2, AlertCircle, LogOut } from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { COUNTRIES_WITH_DIAL } from '../../lib/i18n';
import type { AuthUser, Profile } from '../../lib/types';

export function OnboardingModal({
  existingProfile,
  onCompleted,
  onSignOut
}: {
  existingProfile: Profile | null;
  onCompleted: (payload: { user: AuthUser; profile: Profile }) => void;
  onSignOut: () => void;
}) {
  const [displayName, setDisplayName] = useState(existingProfile?.display_name || '');
  const [username, setUsername] = useState(existingProfile?.username || '');
  const [bio, setBio] = useState(existingProfile?.bio || 'Hey there! I am using LiveConnect.');
  const [country, setCountry] = useState(existingProfile?.country || 'India');
  const [dialCode, setDialCode] = useState('+91');
  const [phoneDigits, setPhoneDigits] = useState('');
  const [age, setAge] = useState('21');
  const [gender, setGender] = useState(existingProfile?.gender || 'Prefer not to say');
  const [avatarUrl, setAvatarUrl] = useState<string | null>(existingProfile?.avatar_url || null);
  const [acceptedTerms, setAcceptedTerms] = useState(false);

  const [usernameStatus, setUsernameStatus] = useState<{ available?: boolean; suggestion?: string }>({});
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const checkUsername = async (raw: string) => {
    const clean = raw.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30);
    setUsername(clean);
    if (clean.length < 3) {
      setUsernameStatus({ available: false });
      return;
    }
    try {
      const res = await apiRequest<{ available: boolean; suggestion?: string }>('/api/auth/check-username', {
        method: 'POST',
        body: { username: clean }
      });
      setUsernameStatus({ available: res.available || clean === existingProfile?.username, suggestion: res.suggestion });
    } catch {}
  };

  const handleAvatarUpload = async (file: File | undefined) => {
    if (!file) return;
    const reader = new FileReader();
    reader.onload = async () => {
      try {
        const res = await apiRequest<{ url: string }>('/api/media/upload', {
          method: 'POST',
          body: { dataBase64: String(reader.result || ''), mimeType: file.type, fileName: file.name }
        });
        setAvatarUrl(res.url);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Photo upload failed');
      }
    };
    reader.readAsDataURL(file);
  };

  const submitOnboarding = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    if (Number(age) < 18) {
      setError('You must be 18 or older to use LiveConnect.');
      return;
    }
    if (!acceptedTerms) {
      setError('Please confirm that you are 18+ and accept Terms & Privacy Policy.');
      return;
    }
    setBusy(true);
    try {
      const cleanPhone = `${dialCode}${phoneDigits.replace(/\D/g, '')}`;
      const res = await apiRequest<{ user: AuthUser; profile: Profile }>('/api/auth/onboarding/complete', {
        method: 'POST',
        body: {
          displayName,
          username,
          bio,
          country,
          gender,
          avatarUrl,
          age: Number(age),
          phoneNumber: cleanPhone
        }
      });
      onCompleted(res);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to save onboarding profile');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-[#03050c] p-4 text-slate-100">
      <div className="w-full max-w-lg rounded-3xl border border-slate-800 bg-slate-950 p-6 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 pb-4">
          <div className="flex items-center gap-2.5">
            <ShieldCheck size={22} className="text-blue-400" />
            <div>
              <h1 className="text-lg font-bold text-white">Complete Your Profile</h1>
              <p className="text-xs text-slate-400">Age (18+) &amp; phone number stay strictly private.</p>
            </div>
          </div>
          <button type="button" onClick={onSignOut} className="flex items-center gap-1 text-xs text-slate-400 hover:text-white">
            <LogOut size={14} /> Sign Out
          </button>
        </div>

        <form onSubmit={submitOnboarding} className="mt-5 space-y-3.5">
          <div className="flex items-center gap-4">
            <label className="relative flex h-16 w-16 cursor-pointer items-center justify-center overflow-hidden rounded-full border border-blue-500/40 bg-slate-900 text-blue-400 hover:bg-slate-800">
              {avatarUrl ? (
                <img src={avatarUrl} alt="Avatar" className="h-full w-full object-cover" />
              ) : (
                <Camera size={22} />
              )}
              <input type="file" accept="image/*" className="hidden" onChange={(e) => handleAvatarUpload(e.target.files?.[0])} />
            </label>
            <div className="text-xs text-slate-400">
              <div className="font-semibold text-white">Profile Photo (optional)</div>
              <div>Tap circle to upload an avatar image.</div>
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="text-xs font-semibold text-slate-300">Display Name *</label>
              <input
                required
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">@username *</label>
              <input
                required
                value={username}
                onChange={(e) => checkUsername(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white"
              />
              {username.length >= 3 && (
                <div className={`mt-1 flex items-center gap-1 text-[11px] ${usernameStatus.available === false ? 'text-amber-400' : 'text-emerald-400'}`}>
                  {usernameStatus.available === false ? <AlertCircle size={12} /> : <CheckCircle2 size={12} />}
                  {usernameStatus.available === false
                    ? `Taken (try @${usernameStatus.suggestion})`
                    : 'Available'}
                </div>
              )}
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-slate-300">Bio / Status</label>
            <input
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white"
            />
          </div>

          <div className="grid gap-3 sm:grid-cols-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">Country *</label>
              <select
                value={country}
                onChange={(e) => {
                  const next = COUNTRIES_WITH_DIAL.find((c) => c.name === e.target.value);
                  setCountry(e.target.value);
                  if (next) setDialCode(next.dial);
                }}
                className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-2.5 py-2 text-xs text-white"
              >
                {COUNTRIES_WITH_DIAL.map((c) => (
                  <option key={c.name} value={c.name}>
                    {c.name} ({c.dial})
                  </option>
                ))}
              </select>
            </div>
            <div className="sm:col-span-2">
              <label className="text-xs font-semibold text-slate-300">Private Phone Number *</label>
              <div className="mt-1 flex gap-1.5">
                <span className="flex items-center rounded-xl border border-slate-800 bg-slate-900 px-2.5 text-xs text-slate-300">
                  {dialCode}
                </span>
                <input
                  required
                  value={phoneDigits}
                  onChange={(e) => setPhoneDigits(e.target.value.replace(/\D/g, ''))}
                  placeholder="9876543210"
                  className="flex-1 rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white"
                />
              </div>
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="text-xs font-semibold text-slate-300">Age (18+) *</label>
              <input
                required
                type="number"
                min={18}
                max={120}
                value={age}
                onChange={(e) => setAge(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-white"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Gender</label>
              <select
                value={gender}
                onChange={(e) => setGender(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white"
              >
                <option value="Prefer not to say">Prefer not to say</option>
                <option value="Female">Female</option>
                <option value="Male">Male</option>
                <option value="Non-binary">Non-binary</option>
              </select>
            </div>
          </div>

          <label className="flex items-start gap-2.5 rounded-xl border border-slate-800 bg-slate-900/60 p-3 text-xs text-slate-300">
            <input
              type="checkbox"
              checked={acceptedTerms}
              onChange={(e) => setAcceptedTerms(e.target.checked)}
              className="mt-0.5 h-4 w-4 accent-blue-600"
            />
            <span>I confirm I am 18 or older and agree to LiveConnect’s Terms of Use &amp; Privacy Policy.</span>
          </label>

          {error && <div className="rounded-xl border border-red-500/30 bg-red-950/40 p-3 text-xs text-red-200">{error}</div>}

          <button
            type="submit"
            disabled={busy}
            className="w-full rounded-xl bg-blue-600 py-2.5 text-sm font-semibold text-white hover:bg-blue-500 disabled:opacity-50"
          >
            {busy ? 'Saving Profile...' : 'Complete Setup & Enter LiveConnect'}
          </button>
        </form>
      </div>
    </div>
  );
}
