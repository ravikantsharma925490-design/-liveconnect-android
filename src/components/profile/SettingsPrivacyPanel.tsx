import React, { useEffect, useState } from 'react';
import {
  ArrowLeft,
  UserCog,
  ShieldAlert,
  Lock,
  Globe,
  UserX,
  ShieldCheck,
  BadgeCheck,
  Sun,
  Moon,
  Palette,
  Bell,
  Shield,
  Download,
  LifeBuoy,
  HelpCircle,
  Trash2,
  LogOut,
  Share2,
  ChevronRight,
  MapPin,
  Copy,
  ExternalLink,
  AlertTriangle,
  Loader2,
  Check,
  Mail,
  KeyRound,
  Fingerprint
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { getCurrentLocationSafe, isNativePlatform } from '../../lib/capacitorPlugins';
import { BUBBLE_STYLES } from '../../lib/chatBubbles';
import { getLanguageEntry } from '../../lib/i18n';
import type { AuthUser, Profile, SelfMeta } from '../../lib/types';
import { getLanguageFlag, ToggleSwitch } from '../common/UiPrimitives';
import type { SocialHandle } from '../settings/SecurityExtraPanels';
import {
  AccountInfoSubView,
  AccountPasskeysSubView,
  AccountPasswordSubView,
  LightDarkStepUpModal,
  SecurityAlertsSubView,
  SecurityBackupCodesSubView,
  SecurityDevicesSubView,
  SecurityTwoStepSubView,
  type SecurityStateData
} from './AccountSecuritySubViews';

export type SettingsSubView =
  | 'menu'
  | 'account_menu'
  | 'account_info'
  | 'account_password'
  | 'account_passkeys'
  | 'security_menu'
  | 'security_alerts'
  | 'security_devices'
  | 'security_two_step'
  | 'security_backup_codes'
  | 'account_privacy'
  | 'appearance'
  | 'delete_account'
  | 'logout'
  | 'social_handles';

const TITLES: Record<SettingsSubView, string> = {
  menu: 'Settings & Privacy',
  account_menu: 'Account',
  account_info: 'Account Information',
  account_password: 'Password',
  account_passkeys: 'Passkeys',
  security_menu: 'Security',
  security_alerts: 'Security Alerts',
  security_devices: 'Active Devices',
  security_two_step: '2-Step Verification',
  security_backup_codes: 'Backup Codes',
  account_privacy: 'Account Privacy',
  appearance: 'Appearance & Theme',
  delete_account: 'Delete Account',
  logout: 'Log Out',
  social_handles: 'Social Media Handles'
};

function MenuRow({
  icon,
  iconBg,
  title,
  subtitle,
  right,
  danger,
  onClick
}: {
  icon: React.ReactNode;
  iconBg: string;
  title: string;
  subtitle?: string;
  right?: React.ReactNode;
  danger?: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex w-full items-center justify-between gap-3 px-4 py-3.5 text-left transition hover:bg-neutral-50 dark:hover:bg-neutral-800/50"
    >
      <span className="flex min-w-0 items-center gap-3">
        <span className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl ${iconBg}`}>
          {icon}
        </span>
        <span className="min-w-0">
          <span className={`block truncate text-sm font-semibold ${danger ? 'text-red-600 dark:text-red-400' : 'text-neutral-900 dark:text-white'}`}>
            {title}
          </span>
          {subtitle && (
            <span className="block truncate text-[11px] text-neutral-500 dark:text-neutral-400">{subtitle}</span>
          )}
        </span>
      </span>
      <span className="flex shrink-0 items-center gap-2">
        {right}
        <ChevronRight size={16} className="text-neutral-400" />
      </span>
    </button>
  );
}

export function SettingsPrivacyPanel({
  user,
  profile,
  selfMeta,
  darkMode,
  languageCode,
  blockedCount,
  verificationStatus,
  onClose,
  onToggleTheme,
  onOpenLanguage,
  onOpenBlocked,
  onOpenAccountStatus,
  onOpenVerification,
  onOpenNotifications,
  onOpenPermissions,
  onOpenSupport,
  onOpenHelpCenter,
  onProfileUpdated,
  onSelfMetaUpdated,
  onUnreadAlertsChange,
  onLogout,
  onAccountDeleted,
  onNotify
}: {
  user: AuthUser | null;
  profile: Profile | null;
  selfMeta: SelfMeta | null;
  darkMode: boolean;
  languageCode: string;
  blockedCount: number;
  verificationStatus: string | null;
  onClose: () => void;
  onToggleTheme: (nextDark: boolean) => void;
  onOpenLanguage: () => void;
  onOpenBlocked: () => void;
  onOpenAccountStatus: () => void;
  onOpenVerification: () => void;
  onOpenNotifications: () => void;
  onOpenPermissions: () => void;
  onOpenSupport: () => void;
  onOpenHelpCenter: () => void;
  onProfileUpdated: (p: Profile) => void;
  onSelfMetaUpdated: (m: SelfMeta) => void;
  onUnreadAlertsChange?: (count: number) => void;
  onLogout: (saveLoginInfo?: boolean) => void;
  onAccountDeleted: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [subView, setSubView] = useState<SettingsSubView>('menu');
  const [bubblePickerOpen, setBubblePickerOpen] = useState(false);
  const [secState, setSecState] = useState<SecurityStateData>({
    twoStepEnabled: false,
    twoStepMethod: null,
    unusedBackupCodes: 0,
    unreadAlertsCount: 0,
    passkeys: [],
    alerts: [],
    hasPassword: true
  });
  const [socialHandles, setSocialHandles] = useState<SocialHandle[]>([]);
  const [copiedUrl, setCopiedUrl] = useState('');

  // Step-up re-auth modal state
  const [stepUpState, setStepUpState] = useState<{
    open: boolean;
    title: string;
    action: (() => Promise<void>) | null;
  }>({ open: false, title: '', action: null });

  // Delete account state
  const [deleteConfirmText, setDeleteConfirmText] = useState('');
  const [deletePassword, setDeletePassword] = useState('');
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [deleteError, setDeleteError] = useState('');

  // Logout save-login checkbox
  const [saveLoginInfo, setSaveLoginInfo] = useState(true);

  // PWA install prompt support
  const [pwaPrompt, setPwaPrompt] = useState<any>(null);
  const [isInstalledPwa, setIsInstalledPwa] = useState(false);

  const loadSecurity = () => {
    apiRequest<any>('/api/security/state')
      .then((res) => {
        const unread = Number(res.unreadAlertsCount ?? (res.alerts || []).filter((a: any) => !a.read_at).length);
        setSecState({
          twoStepEnabled: Boolean(res.twoStepEnabled),
          twoStepMethod: res.twoStepMethod || null,
          unusedBackupCodes: Number(res.unusedBackupCodes ?? res.backupCodesCount ?? 0),
          unreadAlertsCount: unread,
          passkeys: res.passkeys || [],
          alerts: res.alerts || [],
          hasPassword: res.hasPassword !== false
        });
        onUnreadAlertsChange?.(unread);
      })
      .catch(() => {});
  };

  useEffect(() => {
    loadSecurity();
    apiRequest<{ socialHandles?: SocialHandle[] }>('/api/config/public')
      .then((res) => setSocialHandles(res.socialHandles || []))
      .catch(() => {});

    if (typeof window !== 'undefined') {
      const standalone =
        window.matchMedia?.('(display-mode: standalone)').matches || (window.navigator as any)?.standalone === true;
      setIsInstalledPwa(Boolean(standalone));
      const handler = (e: Event) => {
        e.preventDefault();
        setPwaPrompt(e);
      };
      window.addEventListener('beforeinstallprompt', handler);
      return () => window.removeEventListener('beforeinstallprompt', handler);
    }
  }, []);

  const handleBack = () => {
    if (bubblePickerOpen) {
      setBubblePickerOpen(false);
      return;
    }
    if (subView === 'menu') {
      onClose();
    } else if (subView === 'account_info' || subView === 'account_password' || subView === 'account_passkeys') {
      setSubView('account_menu');
    } else if (
      subView === 'security_alerts' ||
      subView === 'security_devices' ||
      subView === 'security_two_step' ||
      subView === 'security_backup_codes'
    ) {
      setSubView('security_menu');
    } else {
      setSubView('menu');
    }
  };

  // Escape & Android Capacitor hardware backbutton handling
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        handleBack();
      }
    };
    const onBackButton = (e: Event) => {
      e.preventDefault();
      handleBack();
    };
    window.addEventListener('keydown', onKeyDown);
    document.addEventListener('backbutton', onBackButton);
    return () => {
      window.removeEventListener('keydown', onKeyDown);
      document.removeEventListener('backbutton', onBackButton);
    };
  });

  const requestStepUp = (title: string, action: () => Promise<void>) => {
    setStepUpState({ open: true, title, action });
  };

  const togglePrivacy = async (patch: Record<string, unknown>, label: string) => {
    try {
      const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
        method: 'PATCH',
        body: patch
      });
      onProfileUpdated(res.profile);
      onNotify?.(`${label} updated`, 'success');
    } catch (err) {
      onNotify?.(err instanceof Error ? err.message : 'Unable to update setting', 'error');
    }
  };

  const handleToggleLocation = async (next: boolean) => {
    if (next) {
      const coords = await getCurrentLocationSafe();
      if (coords) {
        onNotify?.('Location synced for Nearby suggestions', 'info');
      }
    }
    await togglePrivacy({ useMyLocation: next }, 'Use my location');
  };

  const saveBubbleStyle = async (id: string) => {
    try {
      const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
        method: 'PATCH',
        body: { bubbleStyle: id }
      });
      onProfileUpdated(res.profile);
      setBubblePickerOpen(false);
      onNotify?.('Chat bubble style updated', 'success');
    } catch {
      onNotify?.('Unable to update chat bubble style', 'error');
    }
  };

  const handleDeleteAccount = async (e: React.FormEvent) => {
    e.preventDefault();
    setDeleteError('');
    if (deleteConfirmText.trim() !== 'DELETE') {
      setDeleteError('Please type DELETE in uppercase to confirm.');
      return;
    }
    setDeleteBusy(true);
    try {
      await apiRequest('/api/account/delete', {
        method: 'POST',
        body: { confirmText: 'DELETE', password: deletePassword }
      });
      try {
        localStorage.removeItem('liveconnect_token');
        sessionStorage.clear();
      } catch {}
      onNotify?.('Your account has been permanently deleted.', 'info');
      onAccountDeleted();
    } catch (err) {
      setDeleteError(err instanceof Error ? err.message : 'Unable to delete account.');
    } finally {
      setDeleteBusy(false);
    }
  };

  const currentLang = getLanguageEntry(languageCode);
  const activeBubble = BUBBLE_STYLES.find((b) => b.id === (profile?.bubble_style || 'classic')) || BUBBLE_STYLES[0];
  const showInstallRow = !isInstalledPwa && !isNativePlatform() && Boolean(pwaPrompt);

  return (
    <div className="fixed inset-0 z-[65] flex flex-col bg-neutral-50 dark:bg-neutral-950">
      {/* Sticky Header with Back arrow + Dynamic title */}
      <header className="sticky top-0 z-10 flex items-center gap-3 border-b border-neutral-200 bg-white px-4 py-3.5 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
        <button
          type="button"
          onClick={handleBack}
          aria-label="Back"
          className="flex h-10 w-10 items-center justify-center rounded-2xl text-neutral-700 hover:bg-neutral-100 dark:text-neutral-200 dark:hover:bg-neutral-800"
        >
          <ArrowLeft size={20} />
        </button>
        <div className="min-w-0 flex-1">
          <h2 className="truncate text-base font-bold text-neutral-900 dark:text-white">{TITLES[subView]}</h2>
          <p className="truncate text-[11px] text-neutral-500 dark:text-neutral-400">
            {subView === 'menu' ? 'Manage your account, security, privacy, and preferences' : 'LiveConnect Settings'}
          </p>
        </div>
      </header>

      {/* Scrollable Content */}
      <div className="flex-1 overflow-y-auto px-4 py-5">
        <div className="mx-auto max-w-2xl space-y-5 pb-12">
          {/* ========= MAIN MENU (EXACT 6 CARD GROUPS) ========= */}
          {subView === 'menu' && (
            <>
              {/* Group 1: Top — Account & Security */}
              <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
                <MenuRow
                  icon={<UserCog size={17} />}
                  iconBg="bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400"
                  title="Account"
                  subtitle="Account information, password, passkey"
                  onClick={() => setSubView('account_menu')}
                />
                <MenuRow
                  icon={<ShieldAlert size={17} />}
                  iconBg="bg-indigo-50 text-indigo-600 dark:bg-indigo-950/60 dark:text-indigo-400"
                  title="Security"
                  subtitle="Security alerts, devices, 2-step, backup codes"
                  right={
                    secState.unreadAlertsCount > 0 ? (
                      <span className="inline-flex h-5 min-w-[20px] items-center justify-center rounded-full bg-blue-600 px-1.5 text-[10px] font-bold text-white">
                        {secState.unreadAlertsCount}
                      </span>
                    ) : null
                  }
                  onClick={() => setSubView('security_menu')}
                />
              </div>

              {/* Group 2: PRIVACY & SAFETY */}
              <div className="space-y-2">
                <div className="px-2 text-[11px] font-bold uppercase tracking-wider text-neutral-400">
                  Privacy &amp; Safety
                </div>
                <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
                  <MenuRow
                    icon={profile?.is_private ? <Lock size={17} /> : <Globe size={17} />}
                    iconBg="bg-amber-50 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400"
                    title="Account Privacy"
                    right={
                      <span className={`rounded-full px-2.5 py-0.5 text-[10px] font-bold ${profile?.is_private ? 'bg-amber-100 text-amber-700 dark:bg-amber-950/60 dark:text-amber-300' : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'}`}>
                        {profile?.is_private ? 'Private' : 'Public'}
                      </span>
                    }
                    onClick={() => setSubView('account_privacy')}
                  />
                  <MenuRow
                    icon={<UserX size={17} />}
                    iconBg="bg-red-50 text-red-600 dark:bg-red-950/60 dark:text-red-400"
                    title="Blocked Accounts"
                    right={
                      blockedCount > 0 ? (
                        <span className="rounded-full bg-red-100 px-2.5 py-0.5 text-[10px] font-bold text-red-700 dark:bg-red-950/60 dark:text-red-300">
                          {blockedCount}
                        </span>
                      ) : null
                    }
                    onClick={onOpenBlocked}
                  />
                  <MenuRow
                    icon={<ShieldCheck size={17} />}
                    iconBg="bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400"
                    title="Account Status & Strikes"
                    onClick={onOpenAccountStatus}
                  />
                  {!profile?.is_verified && (
                    <MenuRow
                      icon={<BadgeCheck size={17} />}
                      iconBg="bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400"
                      title="Request Verification"
                      right={
                        verificationStatus === 'pending' ? (
                          <span className="rounded-full bg-amber-100 px-2.5 py-0.5 text-[10px] font-bold text-amber-700 dark:bg-amber-950 dark:text-amber-300">
                            Pending
                          </span>
                        ) : verificationStatus === 'rejected' ? (
                          <span className="rounded-full bg-red-100 px-2.5 py-0.5 text-[10px] font-bold text-red-700 dark:bg-red-950 dark:text-red-300">
                            Rejected
                          </span>
                        ) : null
                      }
                      onClick={onOpenVerification}
                    />
                  )}
                </div>
              </div>

              {/* Group 3: APP & PREFERENCES */}
              <div className="space-y-2">
                <div className="px-2 text-[11px] font-bold uppercase tracking-wider text-neutral-400">
                  App &amp; Preferences
                </div>
                <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
                  <MenuRow
                    icon={<Globe size={17} />}
                    iconBg="bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400"
                    title="App Language"
                    right={
                      <span className="rounded-full bg-neutral-100 px-2.5 py-0.5 text-[11px] font-semibold text-neutral-700 dark:bg-neutral-800 dark:text-neutral-200">
                        {getLanguageFlag(languageCode)} {currentLang.nativeName}
                      </span>
                    }
                    onClick={onOpenLanguage}
                  />
                  <MenuRow
                    icon={darkMode ? <Moon size={17} /> : <Sun size={17} />}
                    iconBg="bg-indigo-50 text-indigo-600 dark:bg-indigo-950/60 dark:text-indigo-400"
                    title="Appearance & Theme"
                    right={
                      <span className="text-xs font-medium text-neutral-500">
                        {darkMode ? 'Dark' : 'Light'}
                      </span>
                    }
                    onClick={() => setSubView('appearance')}
                  />
                  <MenuRow
                    icon={<Palette size={17} />}
                    iconBg="bg-pink-50 text-pink-600 dark:bg-pink-950/60 dark:text-pink-400"
                    title="Chat Bubble"
                    right={
                      <span className="text-xs font-medium text-neutral-500">{activeBubble?.name || 'Classic'}</span>
                    }
                    onClick={() => setBubblePickerOpen(true)}
                  />
                  <MenuRow
                    icon={<Bell size={17} />}
                    iconBg="bg-sky-50 text-sky-600 dark:bg-sky-950/60 dark:text-sky-400"
                    title="Notifications"
                    onClick={onOpenNotifications}
                  />
                  <MenuRow
                    icon={<Shield size={17} />}
                    iconBg="bg-purple-50 text-purple-600 dark:bg-purple-950/60 dark:text-purple-400"
                    title="Device Permissions"
                    onClick={onOpenPermissions}
                  />
                  {showInstallRow && (
                    <MenuRow
                      icon={<Download size={17} />}
                      iconBg="bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400"
                      title="Install LiveConnect"
                      subtitle="Add app to your home screen"
                      onClick={async () => {
                        if (!pwaPrompt) return;
                        await pwaPrompt.prompt();
                        setPwaPrompt(null);
                      }}
                    />
                  )}
                </div>
              </div>

              {/* Group 4: SUPPORT & HELP */}
              <div className="space-y-2">
                <div className="px-2 text-[11px] font-bold uppercase tracking-wider text-neutral-400">
                  Support &amp; Help
                </div>
                <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
                  <MenuRow
                    icon={<LifeBuoy size={17} />}
                    iconBg="bg-teal-50 text-teal-600 dark:bg-teal-950/60 dark:text-teal-400"
                    title="Support Tickets"
                    onClick={onOpenSupport}
                  />
                  <MenuRow
                    icon={<HelpCircle size={17} />}
                    iconBg="bg-neutral-100 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300"
                    title="Help Center, Privacy Policy & Terms"
                    onClick={onOpenHelpCenter}
                  />
                </div>
              </div>

              {/* Group 5: ACCOUNT ACTIONS */}
              <div className="space-y-2">
                <div className="px-2 text-[11px] font-bold uppercase tracking-wider text-neutral-400">
                  Account Actions
                </div>
                <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
                  <MenuRow
                    icon={<Trash2 size={17} />}
                    iconBg="bg-red-50 text-red-600 dark:bg-red-950/60 dark:text-red-400"
                    title="Delete Account"
                    danger
                    onClick={() => setSubView('delete_account')}
                  />
                  <MenuRow
                    icon={<LogOut size={17} />}
                    iconBg="bg-red-50 text-red-600 dark:bg-red-950/60 dark:text-red-400"
                    title="Log Out"
                    danger
                    onClick={() => setSubView('logout')}
                  />
                </div>
              </div>

              {/* Group 6: OFFICIAL CHANNELS */}
              <div className="space-y-2">
                <div className="px-2 text-[11px] font-bold uppercase tracking-wider text-neutral-400">
                  Official Channels
                </div>
                <div className="overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
                  <MenuRow
                    icon={<Share2 size={17} />}
                    iconBg="bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400"
                    title="Social Media Handles"
                    subtitle={
                      socialHandles.length > 0
                        ? socialHandles.map((h) => h.platform).slice(0, 3).join(' • ')
                        : 'Official LiveConnect channels'
                    }
                    onClick={() => setSubView('social_handles')}
                  />
                </div>
              </div>
            </>
          )}

          {/* ========= ACCOUNT SUB-MENU ========= */}
          {subView === 'account_menu' && (
            <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
              <MenuRow
                icon={<Mail size={17} />}
                iconBg="bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400"
                title="Account Information"
                subtitle={selfMeta?.email || user?.email || 'Email & private phone number'}
                onClick={() => setSubView('account_info')}
              />
              <MenuRow
                icon={<Lock size={17} />}
                iconBg="bg-indigo-50 text-indigo-600 dark:bg-indigo-950/60 dark:text-indigo-400"
                title="Password"
                subtitle={secState.hasPassword ? 'Change your account password' : 'Set a password for email sign-in'}
                onClick={() => setSubView('account_password')}
              />
              <MenuRow
                icon={<Fingerprint size={17} />}
                iconBg="bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400"
                title="Passkeys"
                subtitle={`${secState.passkeys.length} registered passkey(s)`}
                onClick={() => setSubView('account_passkeys')}
              />
            </div>
          )}

          {subView === 'account_info' && (
            <AccountInfoSubView user={user} selfMeta={selfMeta} onMetaUpdated={onSelfMetaUpdated} onNotify={onNotify} />
          )}
          {subView === 'account_password' && (
            <AccountPasswordSubView
              hasPassword={secState.hasPassword}
              requestStepUp={requestStepUp}
              onPasswordChanged={loadSecurity}
            />
          )}
          {subView === 'account_passkeys' && (
            <AccountPasskeysSubView
              passkeys={secState.passkeys}
              requestStepUp={requestStepUp}
              onRefresh={loadSecurity}
            />
          )}

          {/* ========= SECURITY SUB-MENU ========= */}
          {subView === 'security_menu' && (
            <div className="divide-y divide-neutral-100 overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
              <MenuRow
                icon={<ShieldAlert size={17} />}
                iconBg="bg-amber-50 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400"
                title="Security Alerts"
                subtitle="Sign-in notices and account changes"
                right={
                  secState.unreadAlertsCount > 0 ? (
                    <span className="rounded-full bg-blue-600 px-2 py-0.5 text-[10px] font-bold text-white">
                      {secState.unreadAlertsCount}
                    </span>
                  ) : null
                }
                onClick={() => setSubView('security_alerts')}
              />
              <MenuRow
                icon={<Shield size={17} />}
                iconBg="bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400"
                title="Active Devices & Sessions"
                subtitle="Review and sign out other devices"
                onClick={() => setSubView('security_devices')}
              />
              <MenuRow
                icon={<KeyRound size={17} />}
                iconBg="bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400"
                title="2-Step Verification"
                subtitle={secState.twoStepEnabled ? 'Enabled' : 'Not enabled'}
                onClick={() => setSubView('security_two_step')}
              />
              <MenuRow
                icon={<Lock size={17} />}
                iconBg="bg-purple-50 text-purple-600 dark:bg-purple-950/60 dark:text-purple-400"
                title="Backup Codes"
                subtitle={`${secState.unusedBackupCodes} / 8 unused recovery codes`}
                onClick={() => setSubView('security_backup_codes')}
              />
            </div>
          )}

          {subView === 'security_alerts' && (
            <SecurityAlertsSubView alerts={secState.alerts} onRefresh={loadSecurity} />
          )}
          {subView === 'security_devices' && <SecurityDevicesSubView onNotify={onNotify} />}
          {subView === 'security_two_step' && (
            <SecurityTwoStepSubView
              twoStepEnabled={secState.twoStepEnabled}
              twoStepMethod={secState.twoStepMethod}
              requestStepUp={requestStepUp}
              onRefresh={loadSecurity}
              onNotify={onNotify}
            />
          )}
          {subView === 'security_backup_codes' && (
            <SecurityBackupCodesSubView
              unusedCount={secState.unusedBackupCodes}
              requestStepUp={requestStepUp}
              onRefresh={loadSecurity}
              onNotify={onNotify}
            />
          )}

          {/* ========= ACCOUNT PRIVACY ========= */}
          {subView === 'account_privacy' && (
            <div className="space-y-4">
              <div className="divide-y divide-neutral-100 rounded-3xl border border-neutral-200 bg-white p-5 shadow-sm dark:divide-neutral-800 dark:border-neutral-800 dark:bg-neutral-900">
                <div className="flex items-center justify-between gap-4 pb-4">
                  <div className="flex items-start gap-3">
                    <span className="flex h-10 w-10 items-center justify-center rounded-2xl bg-amber-50 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400">
                      {profile?.is_private ? <Lock size={18} /> : <Globe size={18} />}
                    </span>
                    <div>
                      <div className="text-sm font-bold text-neutral-900 dark:text-white">Private Account</div>
                      <p className="text-xs text-neutral-500">
                        Only approved followers can see your followers list and follow you directly.
                      </p>
                    </div>
                  </div>
                  <ToggleSwitch
                    checked={Boolean(profile?.is_private)}
                    onChange={(v) => void togglePrivacy({ isPrivate: v }, 'Private account')}
                    label="Private Account"
                  />
                </div>
                <div className="flex items-center justify-between gap-4 pt-4">
                  <div className="flex items-start gap-3">
                    <span className="flex h-10 w-10 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400">
                      <MapPin size={18} />
                    </span>
                    <div>
                      <div className="text-sm font-bold text-neutral-900 dark:text-white">Use my location</div>
                      <p className="text-xs text-neutral-500">
                        Share coarse city coordinates to discover nearby LiveConnect users.
                      </p>
                    </div>
                  </div>
                  <ToggleSwitch
                    checked={Boolean(profile?.useMyLocation)}
                    onChange={(v) => void handleToggleLocation(v)}
                    label="Use my location"
                  />
                </div>
              </div>
            </div>
          )}

          {/* ========= APPEARANCE & THEME ========= */}
          {subView === 'appearance' && (
            <div className="grid gap-3 sm:grid-cols-2">
              <button
                type="button"
                onClick={() => onToggleTheme(false)}
                className={`flex flex-col items-center gap-3 rounded-3xl border p-6 transition ${
                  !darkMode
                    ? 'border-blue-600 bg-blue-50/70 text-blue-700 shadow-md dark:bg-blue-950/40 dark:text-blue-300'
                    : 'border-neutral-200 bg-white text-neutral-700 hover:bg-neutral-50 dark:border-neutral-800 dark:bg-neutral-900 dark:text-neutral-300'
                }`}
              >
                <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-amber-100 text-amber-600">
                  <Sun size={26} />
                </div>
                <div className="text-sm font-bold">Light Mode</div>
                <p className="text-xs text-neutral-500">Crisp daylight contrast</p>
              </button>
              <button
                type="button"
                onClick={() => onToggleTheme(true)}
                className={`flex flex-col items-center gap-3 rounded-3xl border p-6 transition ${
                  darkMode
                    ? 'border-blue-600 bg-blue-50/70 text-blue-700 shadow-md dark:bg-blue-950/40 dark:text-blue-300'
                    : 'border-neutral-200 bg-white text-neutral-700 hover:bg-neutral-50 dark:border-neutral-800 dark:bg-neutral-900 dark:text-neutral-300'
                }`}
              >
                <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-indigo-100 text-indigo-600 dark:bg-indigo-950 dark:text-indigo-300">
                  <Moon size={26} />
                </div>
                <div className="text-sm font-bold">Dark Mode</div>
                <p className="text-xs text-neutral-500">Easy on the eyes at night</p>
              </button>
            </div>
          )}

          {/* ========= DELETE ACCOUNT ========= */}
          {subView === 'delete_account' && (
            <form
              onSubmit={handleDeleteAccount}
              className="space-y-4 rounded-3xl border border-red-200 bg-white p-6 shadow-sm dark:border-red-900/50 dark:bg-neutral-900"
            >
              <div className="flex items-start gap-3">
                <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl bg-red-100 text-red-600 dark:bg-red-950/60 dark:text-red-400">
                  <AlertTriangle size={22} />
                </div>
                <div>
                  <h3 className="text-base font-bold text-red-700 dark:text-red-300">Permanently Delete Account</h3>
                  <p className="mt-1 text-xs leading-relaxed text-neutral-600 dark:text-neutral-400">
                    This action cannot be undone. Your profile, followers, messages, and private safety details will be permanently removed from LiveConnect.
                  </p>
                </div>
              </div>

              {secState.hasPassword && (
                <div>
                  <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                    Current Password (recommended)
                  </label>
                  <input
                    type="password"
                    value={deletePassword}
                    onChange={(e) => setDeletePassword(e.target.value)}
                    placeholder="Enter current password"
                    className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
                  />
                </div>
              )}

              <div>
                <label className="mb-1 block text-xs font-semibold text-neutral-700 dark:text-neutral-300">
                  Type <strong className="font-mono text-red-600">DELETE</strong> to confirm
                </label>
                <input
                  required
                  value={deleteConfirmText}
                  onChange={(e) => setDeleteConfirmText(e.target.value)}
                  placeholder="DELETE"
                  className="w-full rounded-2xl border border-red-300 bg-red-50/40 px-3.5 py-2.5 font-mono text-sm font-bold text-red-700 focus:outline-none dark:border-red-900 dark:bg-red-950/20 dark:text-red-300"
                />
              </div>

              {deleteError && <p className="text-xs font-medium text-red-600 dark:text-red-400">{deleteError}</p>}

              <button
                type="submit"
                disabled={deleteBusy || deleteConfirmText.trim() !== 'DELETE'}
                className="flex w-full items-center justify-center gap-2 rounded-2xl bg-red-600 py-3 text-sm font-bold text-white shadow-sm hover:bg-red-500 disabled:opacity-50"
              >
                {deleteBusy ? <Loader2 size={16} className="animate-spin" /> : <Trash2 size={16} />}
                Permanently Delete My Account
              </button>
            </form>
          )}

          {/* ========= LOG OUT ========= */}
          {subView === 'logout' && (
            <div className="space-y-4 rounded-3xl border border-neutral-200 bg-white p-6 shadow-sm dark:border-neutral-800 dark:bg-neutral-900">
              <div className="flex items-center gap-3">
                <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-red-50 text-red-600 dark:bg-red-950/50 dark:text-red-400">
                  <LogOut size={20} />
                </div>
                <div>
                  <h3 className="text-base font-bold text-neutral-900 dark:text-white">Sign out of LiveConnect?</h3>
                  <p className="text-xs text-neutral-500">You can sign back in anytime with your email, passkey, or Google account.</p>
                </div>
              </div>

              <label className="flex cursor-pointer items-center gap-2.5 rounded-2xl border border-neutral-200 bg-neutral-50 p-3.5 text-xs font-medium text-neutral-700 dark:border-neutral-800 dark:bg-neutral-950 dark:text-neutral-300">
                <input
                  type="checkbox"
                  checked={saveLoginInfo}
                  onChange={(e) => setSaveLoginInfo(e.target.checked)}
                  className="h-4 w-4 accent-blue-600"
                />
                Save login email on this device for faster sign-in next time
              </label>

              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => setSubView('menu')}
                  className="flex-1 rounded-2xl border border-neutral-200 py-3 text-xs font-bold text-neutral-700 dark:border-neutral-700 dark:text-neutral-200"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => onLogout(saveLoginInfo)}
                  className="flex-1 rounded-2xl bg-red-600 py-3 text-xs font-bold text-white hover:bg-red-500"
                >
                  Confirm Log Out
                </button>
              </div>
            </div>
          )}

          {/* ========= SOCIAL HANDLES ========= */}
          {subView === 'social_handles' && (
            <div className="space-y-3">
              {socialHandles.length === 0 ? (
                <div className="rounded-3xl border border-neutral-200 bg-white p-8 text-center text-xs text-neutral-500 dark:border-neutral-800 dark:bg-neutral-900">
                  Official LiveConnect social links will appear here once published.
                </div>
              ) : (
                socialHandles.map((h, i) => (
                  <div
                    key={`${h.platform}-${i}`}
                    className="flex items-center justify-between gap-3 rounded-3xl border border-neutral-200 bg-white p-4 shadow-sm dark:border-neutral-800 dark:bg-neutral-900"
                  >
                    <div className="min-w-0">
                      <div className="text-sm font-bold capitalize text-neutral-900 dark:text-white">{h.platform}</div>
                      <div className="truncate text-xs text-neutral-500">{h.handle}</div>
                    </div>
                    <div className="flex shrink-0 items-center gap-2">
                      <button
                        type="button"
                        onClick={async () => {
                          await navigator.clipboard.writeText(h.url).catch(() => {});
                          setCopiedUrl(h.url);
                          setTimeout(() => setCopiedUrl(''), 1800);
                        }}
                        aria-label={`Copy ${h.platform} link`}
                        className="flex h-9 w-9 items-center justify-center rounded-xl border border-neutral-200 text-neutral-600 hover:bg-neutral-100 dark:border-neutral-700 dark:text-neutral-300"
                      >
                        {copiedUrl === h.url ? <Check size={14} className="text-emerald-600" /> : <Copy size={14} />}
                      </button>
                      <a
                        href={h.url}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1.5 rounded-xl bg-blue-600 px-3 py-2 text-xs font-bold text-white hover:bg-blue-500"
                      >
                        Open <ExternalLink size={12} />
                      </a>
                    </div>
                  </div>
                ))
              )}
            </div>
          )}
        </div>
      </div>

      {/* Chat Bubble Style Picker Modal */}
      {bubblePickerOpen && (
        <div className="fixed inset-0 z-[80] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <div className="flex max-h-[82vh] w-full max-w-lg flex-col overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <div className="flex items-center justify-between border-b border-neutral-200 px-5 py-4 dark:border-neutral-800">
              <h3 className="text-base font-bold text-neutral-900 dark:text-white">Choose Chat Bubble Style</h3>
              <button
                type="button"
                onClick={() => setBubblePickerOpen(false)}
                aria-label="Close bubble picker"
                className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
              >
                <ArrowLeft size={17} />
              </button>
            </div>
            <div className="grid grid-cols-2 gap-2.5 overflow-y-auto p-5 sm:grid-cols-3">
              {BUBBLE_STYLES.map((b) => {
                const selected = (profile?.bubble_style || 'classic') === b.id;
                return (
                  <button
                    key={b.id}
                    type="button"
                    onClick={() => void saveBubbleStyle(b.id)}
                    className={`rounded-2xl border p-3 text-left transition ${
                      selected
                        ? 'border-blue-600 bg-blue-50 dark:bg-blue-950/50'
                        : 'border-neutral-200 hover:bg-neutral-50 dark:border-neutral-800 dark:hover:bg-neutral-800/40'
                    }`}
                  >
                    <div className="text-xs font-bold text-neutral-900 dark:text-white">{b.name}</div>
                    <div className="mt-1 truncate text-[10px] text-neutral-500">{selected ? 'Active' : 'Tap to apply'}</div>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Step-Up Confirmation Modal */}
      <LightDarkStepUpModal
        open={stepUpState.open}
        hasPassword={secState.hasPassword}
        actionTitle={stepUpState.title}
        onCancel={() => setStepUpState({ open: false, title: '', action: null })}
        onVerified={() => {
          const fn = stepUpState.action;
          setStepUpState({ open: false, title: '', action: null });
          if (fn) void fn();
        }}
      />
    </div>
  );
}
