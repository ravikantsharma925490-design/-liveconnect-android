import React, { useEffect, useState } from 'react';
import {
  Pencil,
  QrCode,
  Settings,
  Globe,
  Sun,
  Moon,
  Lock,
  MapPin,
  Bell,
  Mic,
  ShieldCheck,
  BadgeCheck,
  LifeBuoy,
  Ban,
  HelpCircle,
  ChevronRight,
  LogOut,
  Calendar,
  User
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { AuthUser, Profile } from '../../lib/types';
import { getLanguageFlag, ToggleSwitch, UserAvatar, VerifiedBadge } from '../common/UiPrimitives';
import { ProfileQrModal } from '../social/ProfileQrModal';
import {
  AccountStatusModal,
  BlockedUsersModal,
  EditProfileModal,
  FollowsListModal,
  HelpCenterModal,
  NotificationsModal,
  PermissionsModal,
  RequestVerificationModal,
  SettingsPrivacyPanel,
  SupportTicketsModal
} from './ProfileModals';

export function ProfileTab({
  user,
  profile,
  darkMode,
  languageCode,
  onToggleTheme,
  onOpenLanguage,
  onProfileUpdated,
  onNavigateRoute,
  onLogout,
  onNotify
}: {
  user: AuthUser | null;
  profile: Profile | null;
  darkMode: boolean;
  languageCode: string;
  onToggleTheme: () => void;
  onOpenLanguage: () => void;
  onProfileUpdated: (p: Profile) => void;
  onNavigateRoute: (path: string) => void;
  onLogout: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [editOpen, setEditOpen] = useState(false);
  const [qrOpen, setQrOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [followsModal, setFollowsModal] = useState<'followers' | 'following' | null>(null);
  const [notifOpen, setNotifOpen] = useState(false);
  const [permsOpen, setPermsOpen] = useState(false);
  const [statusOpen, setStatusOpen] = useState(false);
  const [verifyOpen, setVerifyOpen] = useState(false);
  const [supportOpen, setSupportOpen] = useState(false);
  const [blockedOpen, setBlockedOpen] = useState(false);
  const [helpOpen, setHelpOpen] = useState(false);
  const [confirmLogout, setConfirmLogout] = useState(false);

  const [blockedCount, setBlockedCount] = useState(0);
  const [verificationStatus, setVerificationStatus] = useState<string | null>(null);

  useEffect(() => {
    apiRequest<{ blocks: unknown[] }>('/api/blocks')
      .then((res) => setBlockedCount(res.blocks?.length || 0))
      .catch(() => {});
    apiRequest<{ request?: { status?: string } | null }>('/api/verification-requests/me')
      .then((res) => setVerificationStatus(res.request?.status || null))
      .catch(() => {});
  }, []);

  const toggleProfileField = async (patch: Record<string, boolean>, label: string) => {
    try {
      const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
        method: 'PATCH',
        body: patch
      });
      onProfileUpdated(res.profile);
      onNotify?.(`${label} updated`, 'success');
    } catch (err) {
      onNotify?.(err instanceof Error ? err.message : 'Update failed', 'error');
    }
  };

  const joinedYear = user?.created_at ? new Date(user.created_at).getFullYear() : new Date().getFullYear();

  return (
    <div className="mx-auto max-w-2xl space-y-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-bold text-neutral-900 dark:text-white">Profile</h1>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setEditOpen(true)}
            className="flex items-center gap-1.5 rounded-2xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-700 hover:bg-neutral-50 dark:border-neutral-800 dark:bg-neutral-900 dark:text-neutral-200"
          >
            <Pencil size={13} /> Edit Profile
          </button>
          <button
            type="button"
            onClick={() => setQrOpen(true)}
            title="Share / QR Code"
            aria-label="Share QR Code"
            className="flex h-9 w-9 items-center justify-center rounded-2xl border border-neutral-200 bg-white text-blue-600 hover:bg-blue-50 dark:border-neutral-800 dark:bg-neutral-900 dark:text-blue-400"
          >
            <QrCode size={16} />
          </button>
          <button
            type="button"
            onClick={() => setSettingsOpen(true)}
            title="Settings & Privacy"
            aria-label="Settings and Privacy"
            className="flex h-9 w-9 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-md shadow-blue-500/20 hover:bg-blue-500"
          >
            <Settings size={16} />
          </button>
        </div>
      </div>

      {/* Hero Profile Card */}
      <div className="rounded-3xl border border-neutral-200 bg-white p-6 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="flex flex-col items-center gap-4 sm:flex-row sm:items-start">
          <UserAvatar
            src={profile?.avatar_url}
            name={profile?.display_name || user?.email}
            size="xl"
            online
          />
          <div className="min-w-0 flex-1 text-center sm:text-left">
            <div className="flex flex-wrap items-center justify-center gap-1.5 sm:justify-start">
              <h2 className="text-xl font-bold text-neutral-900 dark:text-white">
                {profile?.display_name || 'LiveConnect User'}
              </h2>
              {profile?.is_verified && <VerifiedBadge size={18} />}
            </div>
            <p className="text-xs font-medium text-neutral-500 dark:text-neutral-400">
              @{profile?.username || user?.email?.split('@')[0]}
            </p>
            {profile?.bio && (
              <p className="mt-2 text-sm text-neutral-700 dark:text-neutral-300">{profile.bio}</p>
            )}

            <div className="mt-4 flex flex-wrap items-center justify-center gap-4 sm:justify-start">
              <button
                type="button"
                onClick={() => setFollowsModal('followers')}
                className="text-left hover:underline"
              >
                <span className="text-base font-bold text-neutral-900 dark:text-white">
                  {profile?.followersCount ?? 0}
                </span>{' '}
                <span className="text-xs text-neutral-500 dark:text-neutral-400">Followers</span>
              </button>
              <button
                type="button"
                onClick={() => setFollowsModal('following')}
                className="text-left hover:underline"
              >
                <span className="text-base font-bold text-neutral-900 dark:text-white">
                  {profile?.followingCount ?? 0}
                </span>{' '}
                <span className="text-xs text-neutral-500 dark:text-neutral-400">Following</span>
              </button>
            </div>

            <div className="mt-3 flex flex-wrap items-center justify-center gap-2 text-[11px] text-neutral-500 dark:text-neutral-400 sm:justify-start">
              {profile?.country && (
                <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                  <Globe size={11} /> {profile.country}
                </span>
              )}
              {profile?.gender && (
                <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 capitalize dark:bg-neutral-800">
                  <User size={11} /> {profile.gender}
                </span>
              )}
              <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                <Calendar size={11} /> Joined {joinedYear}
              </span>
            </div>
          </div>
        </div>
      </div>

      {/* Exact 10-Row Grouped Menu Card */}
      <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
        {/* 1. App Language */}
        <button
          type="button"
          onClick={onOpenLanguage}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
              <Globe size={17} />
            </span>
            App Language
          </span>
          <span className="flex items-center gap-2 text-xs font-semibold text-neutral-500 dark:text-neutral-400">
            <span>{getLanguageFlag(languageCode)} {languageCode.toUpperCase()}</span>
            <ChevronRight size={16} />
          </span>
        </button>

        {/* 2. Dark / Light Theme toggle */}
        <div className="flex items-center justify-between px-5 py-4">
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-indigo-50 text-indigo-600 dark:bg-indigo-950/60 dark:text-indigo-400">
              {darkMode ? <Moon size={17} /> : <Sun size={17} />}
            </span>
            Dark Mode
          </span>
          <ToggleSwitch checked={darkMode} onChange={() => onToggleTheme()} label="Toggle dark mode" />
        </div>

        {/* 3. Private Account + Use My Location toggles */}
        <div className="space-y-3.5 px-5 py-4">
          <div className="flex items-center justify-between">
            <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
              <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-amber-50 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400">
                <Lock size={17} />
              </span>
              Private Account
            </span>
            <ToggleSwitch
              checked={Boolean(profile?.is_private)}
              onChange={(v) => void toggleProfileField({ is_private: v }, 'Private account')}
              label="Private Account"
            />
          </div>
          <div className="flex items-center justify-between pl-12">
            <span className="flex items-center gap-2 text-xs font-semibold text-neutral-600 dark:text-neutral-300">
              <MapPin size={14} className="text-emerald-600 dark:text-emerald-400" /> Use My Location
            </span>
            <ToggleSwitch
              checked={Boolean(profile?.useMyLocation)}
              onChange={(v) => void toggleProfileField({ useMyLocation: v }, 'Location preference')}
              label="Use My Location"
            />
          </div>
        </div>

        {/* 4. Notifications */}
        <button
          type="button"
          onClick={() => setNotifOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-sky-50 text-sky-600 dark:bg-sky-950/60 dark:text-sky-400">
              <Bell size={17} />
            </span>
            Notifications
          </span>
          <ChevronRight size={16} className="text-neutral-400" />
        </button>

        {/* 5. Permissions */}
        <button
          type="button"
          onClick={() => setPermsOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-purple-50 text-purple-600 dark:bg-purple-950/60 dark:text-purple-400">
              <Mic size={17} />
            </span>
            Permissions
          </span>
          <ChevronRight size={16} className="text-neutral-400" />
        </button>

        {/* 6. Account Status & Strikes */}
        <button
          type="button"
          onClick={() => setStatusOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400">
              <ShieldCheck size={17} />
            </span>
            Account Status &amp; Strikes
          </span>
          <span className="flex items-center gap-2 text-xs font-semibold text-emerald-600 dark:text-emerald-400">
            {user?.strike_count ? `${user.strike_count} strike(s)` : 'Good standing'}
            <ChevronRight size={16} className="text-neutral-400" />
          </span>
        </button>

        {/* 7. Request Verification (hidden if already verified) */}
        {!profile?.is_verified && (
          <button
            type="button"
            onClick={() => setVerifyOpen(true)}
            className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
          >
            <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
              <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
                <BadgeCheck size={17} />
              </span>
              Request Verification
            </span>
            <span className="flex items-center gap-2">
              {verificationStatus === 'pending' && (
                <span className="rounded-full bg-amber-100 px-2.5 py-0.5 text-[10px] font-bold uppercase text-amber-700 dark:bg-amber-950 dark:text-amber-300">
                  Pending
                </span>
              )}
              {verificationStatus === 'rejected' && (
                <span className="rounded-full bg-red-100 px-2.5 py-0.5 text-[10px] font-bold uppercase text-red-700 dark:bg-red-950 dark:text-red-300">
                  Rejected
                </span>
              )}
              <ChevronRight size={16} className="text-neutral-400" />
            </span>
          </button>
        )}

        {/* 8. Support Tickets */}
        <button
          type="button"
          onClick={() => setSupportOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-teal-50 text-teal-600 dark:bg-teal-950/60 dark:text-teal-400">
              <LifeBuoy size={17} />
            </span>
            Support Tickets
          </span>
          <ChevronRight size={16} className="text-neutral-400" />
        </button>

        {/* 9. Blocked Accounts */}
        <button
          type="button"
          onClick={() => setBlockedOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-red-50 text-red-600 dark:bg-red-950/60 dark:text-red-400">
              <Ban size={17} />
            </span>
            Blocked Accounts
          </span>
          <span className="flex items-center gap-2">
            {blockedCount > 0 && (
              <span className="rounded-full bg-neutral-100 px-2.5 py-0.5 text-[11px] font-bold text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300">
                {blockedCount}
              </span>
            )}
            <ChevronRight size={16} className="text-neutral-400" />
          </span>
        </button>

        {/* 10. Help Center & Privacy */}
        <button
          type="button"
          onClick={() => setHelpOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-neutral-100 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300">
              <HelpCircle size={17} />
            </span>
            Help Center &amp; Privacy
          </span>
          <ChevronRight size={16} className="text-neutral-400" />
        </button>
      </div>

      {/* Bottom Log Out Card with inline confirmation */}
      <div className="rounded-3xl border border-neutral-200 bg-white p-4 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        {confirmLogout ? (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <span className="text-xs font-semibold text-neutral-700 dark:text-neutral-300">
              Sign out of LiveConnect on this device?
            </span>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setConfirmLogout(false)}
                className="rounded-xl border border-neutral-200 px-3.5 py-2 text-xs font-semibold text-neutral-600 hover:bg-neutral-50 dark:border-neutral-700 dark:text-neutral-300"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={onLogout}
                className="rounded-xl bg-red-600 px-3.5 py-2 text-xs font-bold text-white hover:bg-red-500"
              >
                Confirm Sign Out
              </button>
            </div>
          </div>
        ) : (
          <button
            type="button"
            onClick={() => setConfirmLogout(true)}
            className="flex w-full items-center justify-center gap-2 rounded-2xl py-2.5 text-sm font-bold text-red-600 transition hover:bg-red-50 dark:text-red-400 dark:hover:bg-red-950/30"
          >
            <LogOut size={17} /> Log Out
          </button>
        )}
      </div>

      {/* Modals */}
      {editOpen && <EditProfileModal profile={profile} onClose={() => setEditOpen(false)} onSaved={onProfileUpdated} onNotify={onNotify} />}
      {qrOpen && <ProfileQrModal open={qrOpen} initialTab="my_qr" myProfile={profile} onClose={() => setQrOpen(false)} />}
      {followsModal && <FollowsListModal mode={followsModal} onClose={() => setFollowsModal(null)} />}
      {notifOpen && <NotificationsModal onClose={() => setNotifOpen(false)} onNotify={onNotify} />}
      {permsOpen && <PermissionsModal onClose={() => setPermsOpen(false)} />}
      {statusOpen && <AccountStatusModal user={user} onClose={() => setStatusOpen(false)} />}
      {verifyOpen && <RequestVerificationModal onClose={() => setVerifyOpen(false)} onSubmitted={setVerificationStatus} onNotify={onNotify} />}
      {supportOpen && <SupportTicketsModal onClose={() => setSupportOpen(false)} />}
      {blockedOpen && <BlockedUsersModal onClose={() => setBlockedOpen(false)} onCountChange={setBlockedCount} onNotify={onNotify} />}
      {helpOpen && <HelpCenterModal onClose={() => setHelpOpen(false)} onNavigateRoute={onNavigateRoute} onOpenSupport={() => setSupportOpen(true)} />}
      {settingsOpen && (
        <SettingsPrivacyPanel
          profile={profile}
          onClose={() => setSettingsOpen(false)}
          onProfileUpdated={onProfileUpdated}
          onNavigateRoute={onNavigateRoute}
          onNotify={onNotify}
        />
      )}
    </div>
  );
}
