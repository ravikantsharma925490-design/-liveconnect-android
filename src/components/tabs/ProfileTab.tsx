import React, { useEffect, useState } from 'react';
import {
  User,
  Edit3,
  QrCode,
  Menu,
  Globe,
  Sun,
  Moon,
  Lock,
  MapPin,
  Bell,
  Shield,
  ShieldCheck,
  LifeBuoy,
  UserX,
  HelpCircle,
  ChevronRight,
  LogOut
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { getCurrentLocationSafe } from '../../lib/capacitorPlugins';
import { getLanguageEntry } from '../../lib/i18n';
import { getGenderDisplay } from '../../lib/profileHelpers';
import type { AuthUser, Profile, SelfMeta } from '../../lib/types';
import { getLanguageFlag, ToggleSwitch, VerifiedBadge } from '../common/UiPrimitives';
import { ProfileQrModal } from '../social/ProfileQrModal';
import { FollowsListModalByUser, ProfileModal } from '../profile/ProfileModal';
import { SettingsPrivacyPanel } from '../profile/SettingsPrivacyPanel';
import {
  AccountStatusModal,
  BlockedUsersModal,
  HelpCenterModal,
  NotificationsModal,
  PermissionsModal,
  RequestVerificationModal,
  SupportTicketsModal
} from './ProfileModals';

export function ProfileTab({
  user,
  profile,
  selfMeta,
  darkMode,
  languageCode,
  onToggleTheme,
  onSetDarkMode,
  onOpenLanguage,
  onProfileUpdated,
  onSelfMetaUpdated,
  onNavigateRoute,
  onLogout,
  onAccountDeleted,
  onNotify
}: {
  user: AuthUser | null;
  profile: Profile | null;
  selfMeta?: SelfMeta | null;
  darkMode: boolean;
  languageCode: string;
  onToggleTheme: () => void;
  onSetDarkMode?: (nextDark: boolean) => void;
  onOpenLanguage: () => void;
  onProfileUpdated: (p: Profile) => void;
  onSelfMetaUpdated?: (m: SelfMeta) => void;
  onNavigateRoute: (path: string) => void;
  onLogout: (saveLoginInfo?: boolean) => void;
  onAccountDeleted?: () => void;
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
  const [unreadAlertsCount, setUnreadAlertsCount] = useState(0);
  const [localSelfMeta, setLocalSelfMeta] = useState<SelfMeta | null>(selfMeta || null);

  useEffect(() => {
    if (selfMeta) setLocalSelfMeta(selfMeta);
  }, [selfMeta]);

  useEffect(() => {
    apiRequest<{ blocks: unknown[] }>('/api/blocks')
      .then((res) => setBlockedCount(res.blocks?.length || 0))
      .catch(() => {});
    apiRequest<{ request?: { status?: string } | null }>('/api/verification-requests/me')
      .then((res) => setVerificationStatus(res.request?.status || null))
      .catch(() => {});
    apiRequest<{ unreadAlertsCount?: number; alerts?: Array<{ read_at?: string | null }> }>('/api/security/state')
      .then((res) => {
        const unread = Number(
          res.unreadAlertsCount ?? (res.alerts || []).filter((a) => !a.read_at).length
        );
        setUnreadAlertsCount(unread);
      })
      .catch(() => {});
    apiRequest<{ profile?: Profile; selfMeta?: SelfMeta }>('/api/profiles/me')
      .then((res) => {
        if (res.profile) onProfileUpdated(res.profile);
        if (res.selfMeta) {
          setLocalSelfMeta(res.selfMeta);
          onSelfMetaUpdated?.(res.selfMeta);
        }
      })
      .catch(() => {});
  }, []);

  const updatePrivacy = async (patch: Record<string, boolean>, label: string) => {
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

  const handleToggleLocation = async (next: boolean) => {
    if (next) {
      const coords = await getCurrentLocationSafe();
      if (coords) {
        onNotify?.('Location synced for Nearby discovery', 'info');
      }
    }
    await updatePrivacy({ useMyLocation: next }, 'Use my location');
  };

  const joinedYear = user?.created_at ? new Date(user.created_at).getFullYear() : new Date().getFullYear();
  const currentLang = getLanguageEntry(languageCode);
  const avatarInitial = (profile?.display_name || user?.email || 'U').slice(0, 1).toUpperCase();

  return (
    <div className="mx-auto max-w-2xl space-y-5">
      {/* Exact Top Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
            <User size={20} />
          </div>
          <div>
            <h1 className="text-xl font-bold text-neutral-900 dark:text-white">My Profile</h1>
            <p className="text-xs text-neutral-500 dark:text-neutral-400">
              Identity, privacy controls &amp; account settings
            </p>
          </div>
        </div>

        {/* Exact right button order: (1) Edit Profile, (2) Share Profile QR, (3) Settings & Privacy Menu */}
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setEditOpen(true)}
            className="flex items-center gap-1.5 rounded-2xl bg-blue-600 px-3.5 py-2 text-xs font-bold text-white shadow-md shadow-blue-500/20 transition hover:bg-blue-500"
          >
            <Edit3 size={14} /> Edit Profile
          </button>
          <button
            type="button"
            onClick={() => setQrOpen(true)}
            title="Share Profile"
            aria-label="Share Profile QR Code"
            className="flex h-10 w-10 items-center justify-center rounded-2xl border border-neutral-200 bg-white text-blue-600 transition hover:bg-blue-50 dark:border-neutral-800 dark:bg-neutral-900 dark:text-blue-400"
          >
            <QrCode size={17} />
          </button>
          <button
            type="button"
            onClick={() => setSettingsOpen(true)}
            title="Settings & Privacy"
            aria-label="Settings and Privacy Menu"
            className="relative flex h-10 w-10 items-center justify-center rounded-2xl border border-neutral-200 bg-white text-neutral-700 transition hover:bg-neutral-100 dark:border-neutral-800 dark:bg-neutral-900 dark:text-neutral-200 dark:hover:bg-neutral-800"
          >
            <Menu size={18} />
            {unreadAlertsCount > 0 && (
              <span
                aria-label={`${unreadAlertsCount} unread security alerts`}
                className="absolute right-2 top-2 h-2.5 w-2.5 rounded-full bg-blue-600 ring-2 ring-white dark:ring-neutral-900"
              />
            )}
          </button>
        </div>
      </div>

      {/* Hero Profile Card */}
      <div className="overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <div className="p-6">
          <div className="flex flex-col items-center gap-5 sm:flex-row sm:items-start">
            <div className="relative h-24 w-24 shrink-0">
              {profile?.avatar_url ? (
                <img
                  src={profile.avatar_url}
                  alt={profile.display_name}
                  className="h-24 w-24 rounded-3xl object-cover shadow-md ring-2 ring-blue-500/20"
                />
              ) : (
                <div className="flex h-24 w-24 items-center justify-center rounded-3xl bg-blue-600 text-3xl font-bold text-white shadow-md">
                  {avatarInitial}
                </div>
              )}
              <span className="absolute -bottom-1 -right-1 h-5 w-5 rounded-full bg-emerald-500 ring-4 ring-white dark:ring-neutral-900" />
            </div>

            <div className="min-w-0 flex-1 text-center sm:text-left">
              <div className="flex flex-wrap items-center justify-center gap-1.5 sm:justify-start">
                <h2 className="text-xl font-bold text-neutral-900 dark:text-white">
                  {profile?.display_name || 'LiveConnect User'}
                </h2>
                {profile?.is_verified && <VerifiedBadge size={18} />}
              </div>

              <span className="mt-1 inline-flex items-center rounded-full bg-neutral-100 px-3 py-0.5 text-xs font-semibold text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300">
                @{profile?.username || user?.email?.split('@')[0]}
              </span>

              {profile?.bio && (
                <p className="mt-2.5 text-sm leading-relaxed text-neutral-700 dark:text-neutral-300">
                  {profile.bio}
                </p>
              )}

              {/* Clickable Followers & Following pill buttons */}
              <div className="mt-4 flex flex-wrap items-center justify-center gap-2.5 sm:justify-start">
                <button
                  type="button"
                  onClick={() => setFollowsModal('followers')}
                  className="rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-1.5 text-xs transition hover:border-blue-400 hover:bg-blue-50/40 dark:border-neutral-800 dark:bg-neutral-950"
                >
                  <strong className="font-bold text-neutral-900 dark:text-white">
                    {profile?.followersCount ?? 0}
                  </strong>{' '}
                  <span className="text-neutral-500 dark:text-neutral-400">Followers</span>
                </button>
                <button
                  type="button"
                  onClick={() => setFollowsModal('following')}
                  className="rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-1.5 text-xs transition hover:border-blue-400 hover:bg-blue-50/40 dark:border-neutral-800 dark:bg-neutral-950"
                >
                  <strong className="font-bold text-neutral-900 dark:text-white">
                    {profile?.followingCount ?? 0}
                  </strong>{' '}
                  <span className="text-neutral-500 dark:text-neutral-400">Following</span>
                </button>
              </div>

              {/* Gender & Country Badges */}
              <div className="mt-3 flex flex-wrap items-center justify-center gap-2 text-[11px] font-medium text-neutral-600 dark:text-neutral-300 sm:justify-start">
                {profile?.gender && (
                  <span className="rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                    {getGenderDisplay(profile.gender)}
                  </span>
                )}
                {profile?.country && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 dark:bg-neutral-800">
                    <Globe size={11} /> {profile.country}
                  </span>
                )}
              </div>
            </div>
          </div>
        </div>
        <div className="flex items-center justify-center gap-2 border-t border-neutral-100 bg-neutral-50/70 px-6 py-2.5 text-[11px] font-semibold text-neutral-500 dark:border-neutral-800 dark:bg-neutral-950/60 dark:text-neutral-400 sm:justify-start">
          <span className="h-2 w-2 animate-pulse rounded-full bg-emerald-500" />
          <span className="text-emerald-600 dark:text-emerald-400">Online</span>
          <span>•</span>
          <span>Active Now</span>
          <span>•</span>
          <span>Joined {joinedYear}</span>
        </div>
      </div>

      {/* Exact 11-Row Quick Settings & Preferences Card */}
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
          <span className="flex items-center gap-2 text-xs font-semibold text-neutral-600 dark:text-neutral-300">
            <span>
              {getLanguageFlag(languageCode)} {currentLang.nativeName}
            </span>
            <ChevronRight size={16} className="text-neutral-400" />
          </span>
        </button>

        {/* 2. Dark Mode Theme */}
        <div className="flex items-center justify-between px-5 py-4">
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-indigo-50 text-indigo-600 dark:bg-indigo-950/60 dark:text-indigo-400">
              {darkMode ? <Moon size={17} /> : <Sun size={17} />}
            </span>
            Dark Mode Theme
          </span>
          <ToggleSwitch checked={darkMode} onChange={() => onToggleTheme()} label="Dark Mode Theme" />
        </div>

        {/* 3. Private Account */}
        <div className="flex items-center justify-between px-5 py-4">
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-amber-50 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400">
              <Lock size={17} />
            </span>
            <span>Private Account</span>
            <span
              className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                profile?.is_private
                  ? 'bg-amber-100 text-amber-700 dark:bg-amber-950/60 dark:text-amber-300'
                  : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
              }`}
            >
              {profile?.is_private ? 'Private' : 'Public'}
            </span>
          </span>
          <ToggleSwitch
            checked={Boolean(profile?.is_private)}
            onChange={(v) => void updatePrivacy({ isPrivate: v }, 'Private Account')}
            label="Private Account"
          />
        </div>

        {/* 4. Use my location */}
        <div className="flex items-center justify-between px-5 py-4">
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400">
              <MapPin size={17} />
            </span>
            Use my location
          </span>
          <ToggleSwitch
            checked={Boolean(profile?.useMyLocation)}
            onChange={(v) => void handleToggleLocation(v)}
            label="Use my location"
          />
        </div>

        {/* 5. Notifications */}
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

        {/* 6. Permissions */}
        <button
          type="button"
          onClick={() => setPermsOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-purple-50 text-purple-600 dark:bg-purple-950/60 dark:text-purple-400">
              <Shield size={17} />
            </span>
            Permissions
          </span>
          <ChevronRight size={16} className="text-neutral-400" />
        </button>

        {/* 7. Account Status & Strikes */}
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

        {/* 8. Request Verification (hidden if verified) */}
        {!profile?.is_verified && (
          <button
            type="button"
            onClick={() => setVerifyOpen(true)}
            className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
          >
            <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
              <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-blue-50 dark:bg-blue-950/60">
                <VerifiedBadge size={18} />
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

        {/* 9. Support Tickets */}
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

        {/* 10. Blocked Accounts */}
        <button
          type="button"
          onClick={() => setBlockedOpen(true)}
          className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
        >
          <span className="flex items-center gap-3 text-sm font-semibold text-neutral-900 dark:text-white">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-red-50 text-red-600 dark:bg-red-950/60 dark:text-red-400">
              <UserX size={17} />
            </span>
            Blocked Accounts
          </span>
          <span className="flex items-center gap-2">
            {blockedCount > 0 && (
              <span className="rounded-full bg-red-100 px-2.5 py-0.5 text-[11px] font-bold text-red-700 dark:bg-red-950/60 dark:text-red-300">
                {blockedCount}
              </span>
            )}
            <ChevronRight size={16} className="text-neutral-400" />
          </span>
        </button>

        {/* 11. Help Center & Privacy */}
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

      {/* Bottom Log Out Card with inline 2-button confirmation */}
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
                onClick={() => onLogout(true)}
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

      {/* Modals & Sub-Panels */}
      {editOpen && (
        <ProfileModal
          mode="edit_self"
          currentUser={profile}
          selfMeta={localSelfMeta}
          onClose={() => setEditOpen(false)}
          onSaved={(p, m) => {
            onProfileUpdated(p);
            if (m) {
              setLocalSelfMeta(m);
              onSelfMetaUpdated?.(m);
            }
          }}
          onNotify={onNotify}
        />
      )}
      {qrOpen && <ProfileQrModal open={qrOpen} initialTab="my_qr" myProfile={profile} onClose={() => setQrOpen(false)} />}
      {followsModal && profile && (
        <FollowsListModalByUser userId={profile.id} mode={followsModal} onClose={() => setFollowsModal(null)} />
      )}
      {notifOpen && <NotificationsModal onClose={() => setNotifOpen(false)} onNotify={onNotify} />}
      {permsOpen && <PermissionsModal onClose={() => setPermsOpen(false)} />}
      {statusOpen && <AccountStatusModal user={user} onClose={() => setStatusOpen(false)} />}
      {verifyOpen && (
        <RequestVerificationModal onClose={() => setVerifyOpen(false)} onSubmitted={setVerificationStatus} onNotify={onNotify} />
      )}
      {supportOpen && <SupportTicketsModal onClose={() => setSupportOpen(false)} />}
      {blockedOpen && (
        <BlockedUsersModal onClose={() => setBlockedOpen(false)} onCountChange={setBlockedCount} onNotify={onNotify} />
      )}
      {helpOpen && (
        <HelpCenterModal
          onClose={() => setHelpOpen(false)}
          onNavigateRoute={onNavigateRoute}
          onOpenSupport={() => setSupportOpen(true)}
        />
      )}
      {settingsOpen && (
        <SettingsPrivacyPanel
          user={user}
          profile={profile}
          selfMeta={localSelfMeta}
          darkMode={darkMode}
          languageCode={languageCode}
          blockedCount={blockedCount}
          verificationStatus={verificationStatus}
          onClose={() => setSettingsOpen(false)}
          onToggleTheme={(next) => (onSetDarkMode ? onSetDarkMode(next) : onToggleTheme())}
          onOpenLanguage={onOpenLanguage}
          onOpenBlocked={() => setBlockedOpen(true)}
          onOpenAccountStatus={() => setStatusOpen(true)}
          onOpenVerification={() => setVerifyOpen(true)}
          onOpenNotifications={() => setNotifOpen(true)}
          onOpenPermissions={() => setPermsOpen(true)}
          onOpenSupport={() => setSupportOpen(true)}
          onOpenHelpCenter={() => setHelpOpen(true)}
          onProfileUpdated={onProfileUpdated}
          onSelfMetaUpdated={(m) => {
            setLocalSelfMeta(m);
            onSelfMetaUpdated?.(m);
          }}
          onUnreadAlertsChange={setUnreadAlertsCount}
          onLogout={onLogout}
          onAccountDeleted={() => {
            setSettingsOpen(false);
            if (onAccountDeleted) onAccountDeleted();
            else onLogout(false);
          }}
          onNotify={onNotify}
        />
      )}
    </div>
  );
}
