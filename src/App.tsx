import { useEffect, useState } from 'react';
import {
  MessageCircle,
  Phone,
  Users,
  Search,
  Bell,
  Megaphone,
  LifeBuoy,
  User as UserIcon,
  Settings as SettingsIcon,
  Shield,
  ShieldCheck,
  AlertTriangle,
  PhoneIncoming,
  PhoneOff
} from 'lucide-react';
import { signOut } from 'firebase/auth';
import { apiRequest, getStoredToken, setAdminPinToken, setStoredToken } from './lib/api';
import { firebaseAuth } from './lib/firebase';
import { applyDocumentLanguage, getSavedLanguageCode, translateUi } from './lib/i18n';
import type { AdminRole, AuthUser, CallRecord, Profile } from './lib/types';
import { AuthView } from './components/auth/AuthView';
import { OnboardingModal } from './components/auth/OnboardingModal';
import { ChatsView } from './components/chats/ChatsView';
import { CallsView } from './components/calls/CallsView';
import { FamiliesView } from './components/families/FamiliesView';
import { FindFriendsView, ProfileView } from './components/social/FindFriendsAndProfile';
import { NotificationsView } from './components/notifications/NotificationsView';
import { HelpCenterView, OfficialChatView } from './components/support/HelpAndOfficialView';
import { SettingsView } from './components/settings/SettingsView';
import { AdminView } from './components/admin/AdminView';
import { DeleteAccountPage, LegalDocumentPage } from './components/legal/LegalViews';

type NavTab =
  | 'chats'
  | 'calls'
  | 'families'
  | 'friends'
  | 'notifications'
  | 'official'
  | 'help'
  | 'profile'
  | 'settings';

export default function App() {
  const [routePath, setRoutePath] = useState<string>(() =>
    typeof window !== 'undefined' ? window.location.pathname : '/'
  );
  const [activeTab, setActiveTab] = useState<NavTab>('chats');
  const [darkMode, setDarkMode] = useState(true);
  const [languageCode, setLanguageCode] = useState<string>(() => getSavedLanguageCode());

  const [booting, setBooting] = useState(true);
  const [user, setUser] = useState<AuthUser | null>(null);
  const [profile, setProfile] = useState<Profile | null>(null);
  const [needsOnboarding, setNeedsOnboarding] = useState(false);
  const [adminRole, setAdminRole] = useState<AdminRole>('none');
  const [unreadNotifications, setUnreadNotifications] = useState(0);
  const [maintenanceMode, setMaintenanceMode] = useState(false);
  const [activeCall, setActiveCall] = useState<CallRecord | null>(null);
  const [incomingCall, setIncomingCall] = useState<CallRecord | null>(null);
  const [warnings, setWarnings] = useState<Array<{ id: string; reason: string; rule_broken?: string; created_at: string }>>([]);
  const [appealText, setAppealText] = useState('');
  const [appealSent, setAppealSent] = useState(false);

  const navigateRoute = (nextPath: string) => {
    if (typeof window !== 'undefined') {
      window.history.pushState({}, '', nextPath);
      setRoutePath(nextPath);
    }
  };

  const changeLanguage = (code: string) => {
    setLanguageCode(code);
    applyDocumentLanguage(code);
  };

  useEffect(() => {
    applyDocumentLanguage(languageCode);
    const onPop = () => setRoutePath(window.location.pathname);
    window.addEventListener('popstate', onPop);
    return () => window.removeEventListener('popstate', onPop);
  }, []);

  const hydrateSession = async () => {
    const token = getStoredToken();
    if (!token) {
      setBooting(false);
      return;
    }
    try {
      const res = await apiRequest<{
        user: AuthUser;
        profile: Profile | null;
        needsOnboarding?: boolean;
        adminRole: AdminRole;
        unreadNotifications: number;
        maintenanceMode: boolean;
      }>('/api/auth/me');
      setUser(res.user);
      setProfile(res.profile);
      setNeedsOnboarding(Boolean(res.needsOnboarding));
      setAdminRole(res.adminRole || res.user?.admin_role || 'none');
      setUnreadNotifications(res.unreadNotifications || 0);
      setMaintenanceMode(Boolean(res.maintenanceMode));
    } catch {
      setStoredToken(null);
      setUser(null);
      setProfile(null);
    } finally {
      setBooting(false);
    }
  };

  useEffect(() => {
    hydrateSession();
  }, []);

  useEffect(() => {
    if (!user) return;
    apiRequest('/api/presence/heartbeat', { method: 'POST', body: { isOnline: true } }).catch(() => {});
    apiRequest<{ warnings: typeof warnings }>('/api/warnings/me')
      .then((res) => setWarnings(res.warnings || []))
      .catch(() => {});

    const pollIncoming = () => {
      apiRequest<{ incoming: CallRecord[] }>('/api/calls/incoming')
        .then((res) => setIncomingCall(res.incoming?.[0] || null))
        .catch(() => {});
    };
    pollIncoming();

    const hbTimer = setInterval(() => {
      apiRequest('/api/presence/heartbeat', { method: 'POST', body: { isOnline: true } }).catch(() => {});
    }, 45000);
    const callTimer = setInterval(pollIncoming, 3000);
    return () => {
      clearInterval(hbTimer);
      clearInterval(callTimer);
    };
  }, [user?.id]);

  const handleLogout = async () => {
    await apiRequest('/api/auth/logout', { method: 'POST' }).catch(() => {});
    await signOut(firebaseAuth).catch(() => {});
    setStoredToken(null);
    setAdminPinToken(null);
    setUser(null);
    setProfile(null);
    setNeedsOnboarding(false);
    setAdminRole('none');
    navigateRoute('/');
  };

  const handleOpenDirectChat = async (targetUserId: string) => {
    try {
      await apiRequest('/api/chats/direct', { method: 'POST', body: { targetUserId } });
      setActiveTab('chats');
      if (routePath !== '/') navigateRoute('/');
    } catch {}
  };

  const handleStartCall = async (calleeId: string, callType: 'audio' | 'video') => {
    try {
      const res = await apiRequest<{ call: CallRecord }>('/api/calls', {
        method: 'POST',
        body: { calleeId, callType }
      });
      setActiveCall(res.call);
      setActiveTab('calls');
      if (routePath !== '/') navigateRoute('/');
    } catch {}
  };

  if (routePath === '/terms' || routePath === '/privacy') {
    return (
      <LegalDocumentPage
        docType={routePath === '/terms' ? 'terms' : 'privacy'}
        onBack={() => navigateRoute('/')}
        onSwitchDoc={(doc) => navigateRoute(doc === 'terms' ? '/terms' : '/privacy')}
      />
    );
  }

  if (routePath === '/delete-account' || routePath === '/app/help/delete-account') {
    return (
      <DeleteAccountPage
        signedInEmail={user?.email || null}
        onBack={() => navigateRoute('/')}
        onAccountDeleted={() => {
          setStoredToken(null);
          setUser(null);
          setProfile(null);
        }}
      />
    );
  }

  if (booting) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#03050c] text-sm text-slate-300">
        Loading LiveConnect...
      </div>
    );
  }

  if (!user) {
    return (
      <AuthView
        languageCode={languageCode}
        onChangeLanguage={changeLanguage}
        onAuthSuccess={(payload) => {
          setUser(payload.user);
          setProfile(payload.profile);
          setNeedsOnboarding(Boolean(payload.needsOnboarding));
          setAdminRole(payload.user.admin_role || 'none');
          if (routePath !== '/admin') navigateRoute('/');
        }}
        onNavigateRoute={(p) => navigateRoute(p)}
      />
    );
  }

  if (user.status === 'suspended' || user.status === 'disabled') {
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#03050c] p-4 text-slate-100">
        <div className="w-full max-w-md rounded-2xl border border-red-500/30 bg-slate-950 p-6 shadow-2xl">
          <div className="flex items-center gap-2 text-red-400">
            <AlertTriangle size={22} />
            <h1 className="text-lg font-bold text-white">Account {user.status}</h1>
          </div>
          <p className="mt-2 text-xs text-slate-300">
            Reason: {user.ban_reason || 'Safety policy enforcement'} · Strikes: {user.strike_count}
          </p>
          {appealSent ? (
            <div className="mt-4 rounded-xl border border-emerald-500/30 bg-emerald-950/30 p-3 text-xs text-emerald-200">
              Your appeal has been submitted for moderator review.
            </div>
          ) : (
            <form
              onSubmit={async (e) => {
                e.preventDefault();
                await apiRequest('/api/appeals', { method: 'POST', body: { reason: appealText } });
                setAppealSent(true);
              }}
              className="mt-4 space-y-3"
            >
              <textarea
                required
                rows={3}
                value={appealText}
                onChange={(e) => setAppealText(e.target.value)}
                placeholder="Submit an appeal explaining why access should be restored..."
                className="w-full rounded-xl border border-slate-800 bg-slate-900 p-3 text-xs text-white"
              />
              <button type="submit" className="w-full rounded-xl bg-blue-600 py-2 text-xs font-semibold text-white">
                Submit Appeal
              </button>
            </form>
          )}
          <button
            type="button"
            onClick={handleLogout}
            className="mt-3 w-full rounded-xl border border-slate-700 py-2 text-xs text-slate-300"
          >
            Sign Out
          </button>
        </div>
      </div>
    );
  }

  if (needsOnboarding) {
    return (
      <OnboardingModal
        existingProfile={profile}
        onCompleted={(payload) => {
          setUser(payload.user);
          setProfile(payload.profile);
          setNeedsOnboarding(false);
        }}
        onSignOut={handleLogout}
      />
    );
  }

  const navItems: Array<{ id: NavTab; label: string; icon: typeof MessageCircle; badge?: number }> = [
    { id: 'chats', label: translateUi(languageCode, 'nav.chats', 'Chats'), icon: MessageCircle },
    { id: 'calls', label: translateUi(languageCode, 'nav.calls', 'Calls'), icon: Phone },
    { id: 'families', label: translateUi(languageCode, 'nav.families', 'Families'), icon: Users },
    { id: 'friends', label: translateUi(languageCode, 'nav.friends', 'Find Friends'), icon: Search },
    { id: 'notifications', label: translateUi(languageCode, 'nav.notifications', 'Alerts'), icon: Bell, badge: unreadNotifications },
    { id: 'official', label: translateUi(languageCode, 'nav.official', 'Official'), icon: Megaphone },
    { id: 'help', label: translateUi(languageCode, 'nav.help', 'Help Center'), icon: LifeBuoy },
    { id: 'profile', label: translateUi(languageCode, 'nav.profile', 'Profile'), icon: UserIcon },
    { id: 'settings', label: translateUi(languageCode, 'nav.settings', 'Settings'), icon: SettingsIcon }
  ];

  const isStaff = adminRole === 'super_admin' || adminRole === 'moderator' || adminRole === 'support';

  return (
    <div className={darkMode ? 'min-h-screen bg-[#03050c] text-slate-100' : 'min-h-screen bg-slate-100 text-slate-900'}>
      {maintenanceMode && adminRole !== 'super_admin' && (
        <div className="bg-amber-500 px-4 py-2 text-center text-xs font-bold text-slate-950">
          Scheduled maintenance is active. Some write actions may be temporarily limited.
        </div>
      )}

      {warnings.length > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-amber-500/30 bg-amber-950/70 px-4 py-2.5 text-xs text-amber-100">
          <div className="flex items-center gap-2">
            <AlertTriangle size={16} className="text-amber-400" />
            <span>
              <strong>Safety Warning:</strong> {warnings[0].reason}
              {warnings[0].rule_broken ? ` (Rule: ${warnings[0].rule_broken})` : ''}
            </span>
          </div>
          <button
            type="button"
            onClick={async () => {
              await apiRequest(`/api/warnings/${warnings[0].id}/ack`, { method: 'POST' });
              setWarnings((prev) => prev.slice(1));
            }}
            className="rounded-lg bg-amber-500 px-3 py-1 font-bold text-slate-950"
          >
            Acknowledge
          </button>
        </div>
      )}

      {incomingCall && (!activeCall || activeCall.id !== incomingCall.id) && (
        <div className="fixed right-4 top-4 z-50 flex items-center gap-3 rounded-2xl border border-emerald-500/40 bg-slate-950 p-4 shadow-2xl">
          <PhoneIncoming size={20} className="animate-bounce text-emerald-400" />
          <div>
            <div className="text-xs font-bold text-white">
              Incoming {incomingCall.call_type} call from {incomingCall.caller_display_name || 'Friend'}
            </div>
            <div className="text-[11px] text-slate-400">Tap Answer to connect WebRTC stream</div>
          </div>
          <button
            type="button"
            onClick={async () => {
              const res = await apiRequest<{ call: CallRecord }>(`/api/calls/${incomingCall.id}`, {
                method: 'PATCH',
                body: { status: 'connected' }
              });
              setActiveCall(res.call);
              setIncomingCall(null);
              setActiveTab('calls');
            }}
            className="rounded-xl bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white"
          >
            Answer
          </button>
          <button
            type="button"
            onClick={async () => {
              await apiRequest(`/api/calls/${incomingCall.id}`, { method: 'PATCH', body: { status: 'rejected' } });
              setIncomingCall(null);
            }}
            className="rounded-xl bg-red-600 p-2 text-white"
            aria-label="Decline"
          >
            <PhoneOff size={14} />
          </button>
        </div>
      )}

      <div className="mx-auto flex min-h-screen max-w-7xl flex-col md:flex-row">
        <aside className="hidden w-60 shrink-0 flex-col border-r border-slate-800/80 bg-slate-950/90 p-4 md:flex">
          <div className="mb-6 flex items-center gap-2.5 px-2">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-blue-500 to-indigo-600 text-white">
              <ShieldCheck size={20} />
            </div>
            <div>
              <div className="text-base font-bold text-white">LiveConnect</div>
              <div className="truncate text-[11px] text-slate-400">@{profile?.username || user.email}</div>
            </div>
          </div>

          <nav className="flex-1 space-y-1">
            {navItems.map((item) => {
              const Icon = item.icon;
              const active = routePath !== '/admin' && activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    if (routePath === '/admin') navigateRoute('/');
                    setActiveTab(item.id);
                  }}
                  className={`flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-xs font-semibold transition ${
                    active ? 'bg-blue-600 text-white' : 'text-slate-300 hover:bg-slate-900 hover:text-white'
                  }`}
                >
                  <span className="flex items-center gap-2.5">
                    <Icon size={16} />
                    {item.label}
                  </span>
                  {item.badge ? (
                    <span className="rounded-full bg-red-500 px-2 py-0.5 text-[10px] font-bold text-white">
                      {item.badge}
                    </span>
                  ) : null}
                </button>
              );
            })}

            {isStaff && (
              <button
                type="button"
                onClick={() => navigateRoute('/admin')}
                className={`mt-3 flex w-full items-center gap-2.5 rounded-xl border px-3 py-2.5 text-xs font-semibold transition ${
                  routePath === '/admin'
                    ? 'border-indigo-500 bg-indigo-600 text-white'
                    : 'border-indigo-500/30 bg-indigo-950/30 text-indigo-300 hover:bg-indigo-950/50'
                }`}
              >
                <Shield size={16} /> {translateUi(languageCode, 'nav.admin', 'Admin Panel')}
              </button>
            )}
          </nav>
        </aside>

        <header className="flex items-center justify-between border-b border-slate-800 bg-slate-950 px-4 py-3 md:hidden">
          <div className="flex items-center gap-2">
            <ShieldCheck size={20} className="text-blue-400" />
            <span className="font-bold text-white">LiveConnect</span>
          </div>
          <div className="flex items-center gap-2">
            <button type="button" onClick={() => setActiveTab('notifications')} className="relative rounded-lg p-2 text-slate-300">
              <Bell size={18} />
              {unreadNotifications > 0 && <span className="absolute right-1 top-1 h-2 w-2 rounded-full bg-red-500" />}
            </button>
            {isStaff && (
              <button type="button" onClick={() => navigateRoute('/admin')} className="rounded-lg bg-indigo-600/20 px-2.5 py-1 text-xs font-semibold text-indigo-300">
                Admin
              </button>
            )}
          </div>
        </header>

        <main className="flex-1 overflow-y-auto p-3 pb-20 sm:p-5 md:pb-5">
          {routePath === '/admin' ? (
            <AdminView onExitAdmin={() => navigateRoute('/')} />
          ) : activeTab === 'chats' ? (
            <ChatsView
              myUserId={user.id}
              darkMode={darkMode}
              onOpenOfficialTab={() => setActiveTab('official')}
              onStartCall={handleStartCall}
              onFindFriends={() => setActiveTab('friends')}
            />
          ) : activeTab === 'calls' ? (
            <CallsView myUserId={user.id} activeCall={activeCall} onClearActiveCall={() => setActiveCall(null)} />
          ) : activeTab === 'families' ? (
            <FamiliesView myUserId={user.id} />
          ) : activeTab === 'friends' ? (
            <FindFriendsView myProfile={profile} onOpenChat={handleOpenDirectChat} onStartCall={handleStartCall} />
          ) : activeTab === 'notifications' ? (
            <NotificationsView myUserId={user.id} onUnreadChange={setUnreadNotifications} onNavigateTab={(t) => setActiveTab(t as NavTab)} />
          ) : activeTab === 'official' ? (
            <OfficialChatView />
          ) : activeTab === 'help' ? (
            <HelpCenterView />
          ) : activeTab === 'profile' ? (
            <ProfileView profile={profile} onProfileUpdated={(p) => setProfile(p)} />
          ) : (
            <SettingsView
              profile={profile}
              darkMode={darkMode}
              languageCode={languageCode}
              onChangeLanguage={changeLanguage}
              onToggleTheme={() => setDarkMode(!darkMode)}
              onProfileUpdated={(p) => setProfile(p)}
              onNavigateRoute={(p) => navigateRoute(p)}
              onLogout={handleLogout}
            />
          )}
        </main>

        <nav className="fixed bottom-0 left-0 right-0 z-30 flex items-center justify-around border-t border-slate-800 bg-slate-950/95 py-1.5 backdrop-blur md:hidden">
          {[
            { id: 'chats', icon: MessageCircle, label: 'Chats' },
            { id: 'calls', icon: Phone, label: 'Calls' },
            { id: 'families', icon: Users, label: 'Family' },
            { id: 'friends', icon: Search, label: 'Friends' },
            { id: 'settings', icon: SettingsIcon, label: 'More' }
          ].map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id && routePath !== '/admin';
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => {
                  navigateRoute('/');
                  setActiveTab(item.id as NavTab);
                }}
                className={`flex flex-col items-center px-2 py-1 text-[10px] font-semibold ${active ? 'text-blue-400' : 'text-slate-400'}`}
              >
                <Icon size={18} />
                <span className="mt-0.5">{item.label}</span>
              </button>
            );
          })}
        </nav>
      </div>
    </div>
  );
}
