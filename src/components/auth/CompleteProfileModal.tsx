import React, { useState } from 'react';
import { ShieldCheck, Lock, AlertCircle, Loader2, LogOut } from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { PHONE_COUNTRIES } from '../../lib/profileHelpers';
import type { Profile, SelfMeta } from '../../lib/types';

export function CompleteProfileModal({
  open,
  initialPhone,
  initialAge,
  onCompleted,
  onSignOut
}: {
  open: boolean;
  initialPhone?: string | null;
  initialAge?: number | null;
  onCompleted: (meta: SelfMeta, updatedProfile?: Profile) => void;
  onSignOut: () => void;
}) {
  const [dialCode, setDialCode] = useState('+91');
  const [phoneDigits, setPhoneDigits] = useState(
    initialPhone ? initialPhone.replace(/^\+\d{1,3}/, '').replace(/\D/g, '') : ''
  );
  const [age, setAge] = useState(initialAge && initialAge >= 18 ? String(initialAge) : '');
  const [confirmed18, setConfirmed18] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  if (!open) return null;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');

    const digits = phoneDigits.replace(/\D/g, '');
    const parsedAge = Number(age);

    if (digits.length < 7 || digits.length > 15) {
      setError('Enter a valid private phone number (7–15 digits).');
      return;
    }
    if (!Number.isInteger(parsedAge) || parsedAge < 18 || parsedAge > 120) {
      setError('Age must be an integer between 18 and 120.');
      return;
    }
    if (!confirmed18) {
      setError('Please check the box confirming you are 18 years or older.');
      return;
    }

    setBusy(true);
    try {
      const fullPhone = `${dialCode}${digits}`;
      const res = await apiRequest<{ ok: boolean; profile?: Profile; selfMeta?: SelfMeta }>(
        '/api/profiles/me',
        {
          method: 'PATCH',
          body: { phoneNumber: fullPhone, age: parsedAge }
        }
      );
      onCompleted(
        res.selfMeta || { phoneNumber: fullPhone, age: parsedAge, needsProfileCompletion: false },
        res.profile
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to save details. Please try again.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[100] flex items-center justify-center bg-black/75 p-4 backdrop-blur-md">
      <div className="w-full max-w-md overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex items-center gap-3 border-b border-neutral-200 px-6 py-4 dark:border-neutral-800">
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-lg shadow-blue-500/20">
            <ShieldCheck size={22} />
          </div>
          <div>
            <h2 className="text-base font-bold text-neutral-900 dark:text-white">Complete Your Safety Profile</h2>
            <p className="text-xs text-neutral-500 dark:text-neutral-400">
              Add your private phone number &amp; verify you are 18+
            </p>
          </div>
        </div>

        <form onSubmit={submit} className="space-y-4 p-6">
          <p className="rounded-2xl border border-emerald-200 bg-emerald-50/70 p-3 text-xs text-emerald-800 dark:border-emerald-900/50 dark:bg-emerald-950/30 dark:text-emerald-300">
            <Lock size={12} className="mr-1 inline-block" />
            Both your phone number and age are stored strictly privately (HMAC-hashed for uniqueness) and are never displayed on your public profile.
          </p>

          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              Private Phone Number *
            </label>
            <div className="flex gap-2">
              <select
                value={dialCode}
                onChange={(e) => setDialCode(e.target.value)}
                aria-label="Country dial code"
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

          <div>
            <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              Your Age (18+) *
            </label>
            <input
              required
              type="number"
              min={18}
              max={120}
              value={age}
              onChange={(e) => setAge(e.target.value)}
              placeholder="e.g. 22"
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
          </div>

          <label className="flex cursor-pointer items-start gap-2.5 rounded-2xl border border-neutral-200 bg-neutral-50 p-3 text-xs text-neutral-700 dark:border-neutral-800 dark:bg-neutral-950 dark:text-neutral-300">
            <input
              type="checkbox"
              checked={confirmed18}
              onChange={(e) => setConfirmed18(e.target.checked)}
              className="mt-0.5 h-4 w-4 accent-blue-600"
            />
            <span>I confirm I am 18 years or older and understand LiveConnect is an adults-only platform.</span>
          </label>

          {error && (
            <div className="flex items-start gap-2 rounded-2xl border border-red-200 bg-red-50 p-3 text-xs font-medium text-red-700 dark:border-red-900/60 dark:bg-red-950/40 dark:text-red-300">
              <AlertCircle size={15} className="mt-0.5 shrink-0" />
              <span>{error}</span>
            </div>
          )}

          <div className="space-y-2 pt-1">
            <button
              type="submit"
              disabled={busy}
              className="flex w-full items-center justify-center gap-2 rounded-2xl bg-blue-600 py-3 text-sm font-bold text-white shadow-lg shadow-blue-500/20 hover:bg-blue-500 disabled:opacity-60"
            >
              {busy ? <Loader2 size={16} className="animate-spin" /> : <ShieldCheck size={16} />}
              {busy ? 'Saving...' : 'Save & Continue'}
            </button>
            <button
              type="button"
              onClick={onSignOut}
              className="flex w-full items-center justify-center gap-1.5 rounded-2xl py-2.5 text-xs font-semibold text-neutral-500 hover:bg-neutral-100 hover:text-neutral-800 dark:text-neutral-400 dark:hover:bg-neutral-800 dark:hover:text-white"
            >
              <LogOut size={13} /> Sign Out Instead
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
