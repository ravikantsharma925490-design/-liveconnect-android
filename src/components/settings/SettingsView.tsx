import React, { useEffect, useState } from 'react';
import {
  Shield,
  Lock,
  Palette,
  Bell,
  KeyRound,
  LogOut,
  Trash2,
  Sun,
  Moon,
  FileText,
  Fingerprint,
  AlertTriangle,
  Globe
} from 'lucide-react';
import { startRegistration } from '@simplewebauthn/browser';
import { apiRequest } from '../../lib/api';
import type { Profile } from '../../lib/types';
import { BUBBLE_STYLES } from '../../lib/chatBubbles';
import { getLanguageEntry } from '../../lib/i18n';
import { LanguageModal } from '../common/LanguageModal';
import {
  ActiveSessionsAndAlertsPanel,
  OfficialSocialHandlesCard,
  StepUpConfirmModal
} from './SecurityExtraPanels';
import {
  playNotificationSound,
  setMessageAlertsEnabledCache,
  setSoundAlertsEnabledCache
} from '../../lib/soundAlerts';

export function SettingsView({
  profile,
  darkMode,
  languageCode,
  onChangeLanguage,
  onToggleTheme,
  onProfileUpdated,
  onNavigateRoute,
  onLogout
}: {
  profile: Profile | null;
  darkMode: boolean;
  languageCode: string;
  onChangeLanguage: (code: string) => void;
  onToggleTheme: () => void;
  onProfileUpdated: (next: Profile) => void;
  onNavigateRoute: (path: '/terms' | '/privacy' | '/delete-account' | '/admin') => void;
  onLogout: () => void;
}) {
  const [section, setSection] = useState<'privacy' | 'appearance' | 'notifications' | 'security' | 'account'>('privacy');
  const [blockedUsers, setBlockedUsers] = useState<Array<Record<string, any>>>([]);
  const [secState, setSecState] = useState<{
    twoStepEnabled: boolean;
    unusedBackupCodes: number;
    passkeys: Array<{ id: string; name: string; created_at: string }>;
    alerts: Array<{ id: string; title: string; detail: string; created_at: string }>;
  } | null>(null);

  const [totpSetup, setTotpSetup] = useState<{ secret: string; otpauthUri: string } | null>(null);
  const [totpVerifyCode, setTotpVerifyCode] = useState('');
  const [backupCodes, setBackupCodes] = useState<string[]>([]);
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [passkeyName, setPasskeyName] = useState('Web Browser Passkey');
  const [notifPrefs, setNotifPrefs] = useState({
    messages: true,
    calls: true,
    follows: true,
    families: true,
    announcements: true,
    soundEnabled: true
  });
  const [browserNotifStatus, setBrowserNotifStatus] = useState<string>(() =>
    typeof window !== 'undefined' && typeof Notification !== 'undefined' ? Notification.permission : 'unsupported'
  );
  const [langModalOpen, setLangModalOpen] = useState(false);
  const [stepUpState, setStepUpState] = useState<{ title: string; run: () => Promise<void> | void } | null>(null);
  const [feedback, setFeedback] = useState('');
  const [feedbackError, setFeedbackError] = useState('');

  const loadAll = async () => {
    try {
      const [blkRes, secRes, prefRes] = await Promise.all([
        apiRequest<{ blockedUsers: Array<Record<string, any>> }>('/api/blocks'),
        apiRequest<any>('/api/security/state'),
        apiRequest<{
          preferences: {
            messages: boolean;
            calls: boolean;
            follows: boolean;
            families: boolean;
            announcements: boolean;
            soundEnabled: boolean;
          };
        }>('/api/notifications/preferences')
      ]);
      setBlockedUsers(blkRes.blockedUsers || []);
      setSecState(secRes);
      if (prefRes?.preferences) {
        setNotifPrefs(prefRes.preferences);
        setSoundAlertsEnabledCache(prefRes.preferences.soundEnabled);
        setMessageAlertsEnabledCache(prefRes.preferences.messages);
      }
    } catch {}
  };

  const updateNotifPref = async (key: keyof typeof notifPrefs, value: boolean) => {
    const previous = notifPrefs;
    const next = { ...notifPrefs, [key]: value };
    setNotifPrefs(next);
    setFeedback('');
    setFeedbackError('');
    if (key === 'soundEnabled') setSoundAlertsEnabledCache(value);
    if (key === 'messages') setMessageAlertsEnabledCache(value);
    try {
      const res = await apiRequest<{ preferences: typeof notifPrefs }>('/api/notifications/preferences', {
        method: 'PUT',
        body: next
      });
      if (res?.preferences) {
        setNotifPrefs(res.preferences);
        setSoundAlertsEnabledCache(res.preferences.soundEnabled);
        setMessageAlertsEnabledCache(res.preferences.messages);
      }
      if (key === 'soundEnabled' && value) {
        playNotificationSound();
      }
      setFeedback('Notification preference saved.');
    } catch (err) {
      setNotifPrefs(previous);
      setSoundAlertsEnabledCache(previous.soundEnabled);
      setMessageAlertsEnabledCache(previous.messages);
      setFeedbackError(err instanceof Error ? err.message : 'Unable to save notification preference');
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  const requireStepUp = (title: string, action: () => Promise<void> | void) => {
    setStepUpState({ title, run: action });
  };

  const updatePrivacy = async (patch: Record<string, unknown>) => {
    const res = await apiRequest<{ profile: Profile }>('/api/profiles/me', {
      method: 'PATCH',
      body: patch
    });
    onProfileUpdated(res.profile);
    setFeedback('Preference saved.');
  };

  const unblock = async (id: string) => {
    await apiRequest(`/api/blocks/${id}`, { method: 'DELETE' });
    setBlockedUsers((prev) => prev.filter((b) => b.id !== id));
  };

  const beginTwoStep = async () => {
    const res = await apiRequest<{ secret: string; otpauthUri: string }>('/api/security/two-step/setup', { method: 'POST' });
    setTotpSetup(res);
  };

  const verifyTwoStep = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await apiRequest('/api/security/two-step/verify', { method: 'POST', body: { code: totpVerifyCode } });
      setTotpSetup(null);
      setTotpVerifyCode('');
      setFeedback('2-Step Verification enabled!');
      loadAll();
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : 'Invalid TOTP code');
    }
  };

  const registerPasskey = async () => {
    setFeedback('');
    setFeedbackError('');
    const label = passkeyName.trim() || 'Browser Passkey';
    if (typeof window === 'undefined' || !window.PublicKeyCredential || !navigator.credentials?.create) {
      setFeedbackError('Passkeys (WebAuthn) are not supported by this browser or context (HTTPS required).');
      return;
    }
    try {
      const optRes = await apiRequest<{ ok: boolean; challengeId: string; options: any }>(
        '/api/security/passkeys/register/options',
        { method: 'POST' }
      );
      const attResp = await startRegistration({ optionsJSON: optRes.options });
      await apiRequest('/api/security/passkeys/register', {
        method: 'POST',
        body: {
          challengeId: optRes.challengeId,
          response: attResp,
          name: label
        }
      });
      setFeedback('Passkey verified and registered!');
      loadAll();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Passkey registration cancelled or failed';
      setFeedbackError(msg);
    }
  };

  const currentLang = getLanguageEntry(languageCode);

  return (
    <div className="grid gap-5 md:grid-cols-[240px_1fr]">
      <div className="space-y-1.5 rounded-2xl border border-slate-800 bg-slate-950 p-3">
        {[
          { id: 'privacy', label: 'Privacy & Blocks', icon: Lock },
          { id: 'appearance', label: 'Appearance & Language', icon: Palette },
          { id: 'notifications', label: 'Notifications', icon: Bell },
          { id: 'security', label: 'Account Security', icon: KeyRound },
          { id: 'account', label: 'Legal & Danger Zone', icon: Shield }
        ].map((item) => {
          const Icon = item.icon;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => setSection(item.id as any)}
              className={`flex w-full items-center gap-2.5 rounded-xl px-3.5 py-2.5 text-left text-xs font-semibold ${
                section === item.id ? 'bg-blue-600 text-white' : 'text-slate-300 hover:bg-slate-900'
              }`}
            >
              <Icon size={15} /> {item.label}
            </button>
          );
        })}
      </div>

      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-6">
        {feedback && (
          <div className="mb-4 rounded-xl border border-blue-500/30 bg-blue-950/30 px-3.5 py-2 text-xs text-blue-200">
            {feedback}
          </div>
        )}
        {feedbackError && (
          <div className="mb-4 rounded-xl border border-red-500/40 bg-red-950/40 px-3.5 py-2 text-xs text-red-200">
            {feedbackError}
          </div>
        )}

        {section === 'privacy' && profile && (
          <div className="space-y-4">
            <h2 className="text-lg font-bold text-white">Privacy &amp; Discovery</h2>
            <label className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div>
                <div className="text-sm font-semibold text-white">Private Account</div>
                <div className="text-xs text-slate-400">Approve follow requests before people can follow or connect.</div>
              </div>
              <input
                type="checkbox"
                checked={profile.is_private}
                onChange={(e) => updatePrivacy({ isPrivate: e.target.checked })}
                className="h-4 w-4 accent-blue-600"
              />
            </label>
            <label className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div>
                <div className="text-sm font-semibold text-white">Show in Find Friends</div>
                <div className="text-xs text-slate-400">Allow suggestions to recommend your profile.</div>
              </div>
              <input
                type="checkbox"
                checked={profile.findFriendsEnabled !== false}
                onChange={(e) => updatePrivacy({ findFriendsEnabled: e.target.checked })}
                className="h-4 w-4 accent-blue-600"
              />
            </label>
            <label className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div>
                <div className="text-sm font-semibold text-white">Location Discovery (Nearby)</div>
                <div className="text-xs text-slate-400">Allow Nearby friends discovery using your city/region.</div>
              </div>
              <input
                type="checkbox"
                checked={profile.useMyLocation !== false}
                onChange={(e) => updatePrivacy({ useMyLocation: e.target.checked })}
                className="h-4 w-4 accent-blue-600"
              />
            </label>

            <div className="pt-2">
              <h3 className="text-sm font-bold text-white">Blocked Users ({blockedUsers.length})</h3>
              <div className="mt-2 space-y-2">
                {blockedUsers.map((b) => (
                  <div key={b.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs">
                    <span>{b.display_name} (@{b.username})</span>
                    <button type="button" onClick={() => unblock(b.id)} className="text-blue-400 hover:underline">
                      Unblock
                    </button>
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}

        {section === 'appearance' && profile && (
          <div className="space-y-5">
            <h2 className="text-lg font-bold text-white">Appearance, Language &amp; Chat Bubbles</h2>
            <div className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div>
                <div className="text-sm font-semibold text-white">Theme Mode</div>
                <div className="text-xs text-slate-400">Switch between Dark &amp; Light workspace surface</div>
              </div>
              <button
                type="button"
                onClick={onToggleTheme}
                className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-950 px-3.5 py-2 text-xs font-semibold text-white"
              >
                {darkMode ? <Moon size={14} /> : <Sun size={14} />}
                {darkMode ? 'Dark Mode' : 'Light Mode'}
              </button>
            </div>

            <div className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div>
                <div className="text-sm font-semibold text-white">App Language &amp; Script (LTR / RTL)</div>
                <div className="text-xs text-slate-400">
                  Active: {currentLang.nativeName} ({currentLang.name})
                </div>
              </div>
              <button
                type="button"
                onClick={() => setLangModalOpen(true)}
                className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-950 px-3.5 py-2 text-xs font-semibold text-blue-300"
              >
                <Globe size={14} /> Change Language
              </button>
            </div>

            <div>
              <div className="mb-2 text-sm font-bold text-white">Chat Bubble Style (24 Stickers &amp; Animals)</div>
              <div className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-4">
                {BUBBLE_STYLES.map((b) => (
                  <button
                    key={b.id}
                    type="button"
                    onClick={() => updatePrivacy({ bubbleStyle: b.id })}
                    className={`flex items-center gap-2 rounded-xl border px-3 py-2 text-xs font-medium ${
                      profile.bubble_style === b.id
                        ? 'border-blue-500 bg-blue-600/20 text-white'
                        : 'border-slate-800 bg-slate-900 text-slate-300'
                    }`}
                  >
                    <span className="h-3.5 w-3.5 rounded-full border border-white/20" style={{ background: b.body.fill }} />
                    <span className="truncate">{b.name}</span>
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}

        {section === 'notifications' && (
          <div className="space-y-3">
            <h2 className="text-lg font-bold text-white">Notification Preferences</h2>
            <p className="text-xs text-slate-400">Saved to your account and synced across Web sessions.</p>

            <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div>
                <div className="text-sm font-semibold text-white">Browser Push Alerts</div>
                <div className="text-xs text-slate-400">
                  Status: <span className="capitalize text-blue-300">{browserNotifStatus}</span>
                </div>
              </div>
              {browserNotifStatus !== 'unsupported' && browserNotifStatus !== 'granted' && (
                <button
                  type="button"
                  onClick={async () => {
                    try {
                      const status = await Notification.requestPermission();
                      setBrowserNotifStatus(status);
                      if (status === 'granted') playNotificationSound();
                    } catch {}
                  }}
                  className="rounded-xl bg-blue-600 px-3.5 py-2 text-xs font-semibold text-white"
                >
                  Allow Browser Alerts
                </button>
              )}
            </div>

            {([
              { key: 'messages', label: 'Direct & Group Messages', desc: 'Alert on new chat messages and mentions.' },
              { key: 'calls', label: 'Calls & Missed Calls', desc: 'Alert for incoming and missed audio/video calls.' },
              { key: 'follows', label: 'Follows & Requests', desc: 'Alert on new followers and private follow requests.' },
              { key: 'families', label: 'Family Groups', desc: 'Alert for Family messages, check-ins, and polls.' },
              { key: 'announcements', label: 'Official Announcements', desc: 'Updates from LiveConnect Support & Moderation.' },
              { key: 'soundEnabled', label: 'Sound Alerts (WebAudio Chime)', desc: 'Play subtle chime for incoming messages and alerts.' }
            ] as const).map((item) => (
              <label key={item.key} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/70 p-4">
                <div>
                  <div className="text-sm font-semibold text-white">{item.label}</div>
                  <div className="text-xs text-slate-400">{item.desc}</div>
                </div>
                <input
                  type="checkbox"
                  checked={notifPrefs[item.key]}
                  onChange={(e) => updateNotifPref(item.key, e.target.checked)}
                  className="h-4 w-4 accent-blue-600"
                />
              </label>
            ))}
          </div>
        )}

        {section === 'security' && (
          <div className="space-y-5">
            <h2 className="text-lg font-bold text-white">Account Security</h2>

            <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="text-sm font-bold text-white">2-Step Verification (TOTP)</div>
                  <div className="text-xs text-slate-400">
                    Status: {secState?.twoStepEnabled ? 'Enabled' : 'Off'} · Unused Backup Codes: {secState?.unusedBackupCodes ?? 0}
                  </div>
                </div>
                <div className="flex gap-2">
                  {secState?.twoStepEnabled ? (
                    <button
                      type="button"
                      onClick={() =>
                        requireStepUp('Disable 2-Step Verification', async () => {
                          await apiRequest('/api/security/two-step/disable', { method: 'POST' });
                          setFeedback('2-Step Verification disabled.');
                          loadAll();
                        })
                      }
                      className="rounded-xl bg-red-600/20 px-3 py-1.5 text-xs font-semibold text-red-300"
                    >
                      Disable 2-Step
                    </button>
                  ) : (
                    <button type="button" onClick={beginTwoStep} className="rounded-xl bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white">
                      Enable 2-Step
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() =>
                      requireStepUp('Generate Backup Codes', async () => {
                        const res = await apiRequest<{ codes: string[] }>('/api/security/backup-codes/generate', { method: 'POST' });
                        setBackupCodes(res.codes || []);
                        loadAll();
                      })
                    }
                    className="rounded-xl border border-slate-700 px-3 py-1.5 text-xs font-semibold text-slate-200"
                  >
                    Generate Backup Codes
                  </button>
                </div>
              </div>

              {totpSetup && (
                <form onSubmit={verifyTwoStep} className="mt-4 space-y-2 border-t border-slate-800 pt-3">
                  <div className="text-xs text-slate-300">
                    Add secret key in Google Authenticator / Authy: <code className="rounded bg-slate-950 px-2 py-0.5 text-blue-300">{totpSetup.secret}</code>
                  </div>
                  <div className="flex gap-2">
                    <input
                      value={totpVerifyCode}
                      onChange={(e) => setTotpVerifyCode(e.target.value)}
                      placeholder="6-digit code"
                      className="rounded-xl border border-slate-700 bg-slate-950 px-3 py-1.5 text-xs text-white"
                    />
                    <button type="submit" className="rounded-xl bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white">
                      Verify &amp; Activate
                    </button>
                  </div>
                </form>
              )}

              {backupCodes.length > 0 && (
                <div className="mt-3 rounded-xl border border-amber-500/30 bg-amber-950/20 p-3">
                  <div className="text-xs font-bold text-amber-300">Save these one-time backup codes safely:</div>
                  <div className="mt-2 grid grid-cols-2 gap-1.5 font-mono text-xs text-white sm:grid-cols-4">
                    {backupCodes.map((c) => (
                      <div key={c} className="rounded bg-slate-950 px-2 py-1 text-center">{c}</div>
                    ))}
                  </div>
                </div>
              )}
            </div>

            <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div className="flex items-center gap-2 text-sm font-bold text-white">
                <Fingerprint size={16} className="text-blue-400" /> Passkeys / WebAuthn ({secState?.passkeys?.length || 0})
              </div>
              <div className="mt-2 flex gap-2">
                <input
                  value={passkeyName}
                  onChange={(e) => setPasskeyName(e.target.value)}
                  className="flex-1 rounded-xl border border-slate-700 bg-slate-950 px-3 py-1.5 text-xs text-white"
                />
                <button type="button" onClick={registerPasskey} className="rounded-xl bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white">
                  Add Passkey
                </button>
              </div>
              <div className="mt-2 space-y-1.5">
                {secState?.passkeys?.map((p) => (
                  <div key={p.id} className="flex items-center justify-between rounded-lg bg-slate-950 px-3 py-2 text-xs">
                    <span>{p.name}</span>
                    <button
                      type="button"
                      onClick={() =>
                        requireStepUp('Remove Passkey', async () => {
                          await apiRequest(`/api/security/passkeys/${p.id}`, { method: 'DELETE' });
                          loadAll();
                        })
                      }
                      className="text-red-400 hover:underline"
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            </div>

            <ActiveSessionsAndAlertsPanel alerts={secState?.alerts || []} />

            <form
              onSubmit={(e) => {
                e.preventDefault();
                requireStepUp('Change Password', async () => {
                  try {
                    await apiRequest('/api/security/change-password', {
                      method: 'POST',
                      body: { currentPassword, newPassword }
                    });
                    setCurrentPassword('');
                    setNewPassword('');
                    setFeedback('Password updated cleanly.');
                  } catch (err) {
                    setFeedback(err instanceof Error ? err.message : 'Failed to change password');
                  }
                });
              }}
              className="space-y-2.5 rounded-xl border border-slate-800 bg-slate-900/70 p-4"
            >
              <div className="text-sm font-bold text-white">Change Password</div>
              <div className="grid gap-2 sm:grid-cols-2">
                <input
                  type="password"
                  value={currentPassword}
                  onChange={(e) => setCurrentPassword(e.target.value)}
                  placeholder="Current password"
                  className="rounded-xl border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
                />
                <input
                  required
                  minLength={6}
                  type="password"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="New password (6+ chars)"
                  className="rounded-xl border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
                />
              </div>
              <button type="submit" className="rounded-xl bg-slate-800 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-700">
                Update Password
              </button>
            </form>
          </div>
        )}

        {section === 'account' && (
          <div className="space-y-4">
            <h2 className="text-lg font-bold text-white">Legal Docs, Social Channels &amp; Account Actions</h2>
            <OfficialSocialHandlesCard />

            <div className="flex flex-wrap gap-2.5">
              <button
                type="button"
                onClick={() => onNavigateRoute('/terms')}
                className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 px-4 py-2.5 text-xs font-semibold text-slate-200 hover:bg-slate-800"
              >
                <FileText size={14} /> Terms of Use
              </button>
              <button
                type="button"
                onClick={() => onNavigateRoute('/privacy')}
                className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 px-4 py-2.5 text-xs font-semibold text-slate-200 hover:bg-slate-800"
              >
                <Lock size={14} /> Privacy Policy
              </button>
              <button
                type="button"
                onClick={onLogout}
                className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 px-4 py-2.5 text-xs font-semibold text-white hover:bg-slate-800"
              >
                <LogOut size={14} /> Log Out
              </button>
            </div>

            <div className="rounded-xl border border-red-500/30 bg-red-950/20 p-4">
              <div className="flex items-center gap-2 text-sm font-bold text-red-300">
                <AlertTriangle size={16} /> Delete Account
              </div>
              <p className="mt-1 text-xs text-red-200/80">
                Permanently remove your profile, conversations, security keys, and personal identifiers.
              </p>
              <button
                type="button"
                onClick={() => requireStepUp('Open Account Deletion Portal', () => onNavigateRoute('/delete-account'))}
                className="mt-3 flex items-center gap-1.5 rounded-xl bg-red-600 px-4 py-2 text-xs font-semibold text-white hover:bg-red-500"
              >
                <Trash2 size={14} /> Open Account Deletion Portal
              </button>
            </div>
          </div>
        )}
      </div>

      <LanguageModal
        open={langModalOpen}
        selectedCode={languageCode}
        onSelect={onChangeLanguage}
        onClose={() => setLangModalOpen(false)}
      />

      <StepUpConfirmModal
        open={Boolean(stepUpState)}
        actionTitle={stepUpState?.title || ''}
        onCancel={() => setStepUpState(null)}
        onVerified={async () => {
          const fn = stepUpState?.run;
          setStepUpState(null);
          if (fn) await fn();
        }}
      />
    </div>
  );
}
