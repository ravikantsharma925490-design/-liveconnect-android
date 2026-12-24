import { useEffect, useState } from 'react';
import { X } from 'lucide-react';
import { onAuthStateChanged, signOut } from 'firebase/auth';
import {
  ApiError,
  apiRequest,
  getCachedAuthSnapshot,
  getStoredToken,
  setAdminPinToken,
  setCachedAuthSnapshot,
  setStoredToken
} from './lib/api';
import { firebaseAuth } from './lib/firebase';
import { applyDocumentLanguage, getSavedLanguageCode } from './lib/i18n';
import type { AdminRole, AuthUser, CallRecord, Profile, SelfMeta } from './lib/types';
import {
  playNotificationSound,
  setMessageAlertsEnabledCache,
  setSoundAlertsEnabledCache,
  showBrowserNotification
} from './lib/soundAlerts';
import { AuthView } from './components/auth/AuthView';
import { OnboardingScreen } from './components/auth/OnboardingScreen';
import { CompleteProfileModal } from './components/auth/CompleteProfileModal';
import { AdminView } from './components/admin/AdminView';
import { DeleteAccountPage, LegalDocumentPage } from './components/legal/LegalViews';
import { BottomNav, MainTab, MobileHeader, SidebarNav } from './components/layout/AppShell';
import { ChatsView } from './components/chats/ChatsView';
import { FamiliesView } from './components/families/FamiliesView';
import { SearchTab } from './components/tabs/SearchTab';
import { CallsTab } from './components/tabs/CallsTab';
import { ProfileTab } from './components/tabs/ProfileTab';
import { NotificationsView } from './components/notifications/NotificationsView';
import { PushBanner } from './components/notifications/PushBanner';
import { OfficialChatView } from './components/support/HelpAndOfficialView';
import { LanguageModal } from './components/common/LanguageModal';
import { AddFriendsScreen } from './components/social/AddFriendsScreen';
import { Toast, ToastMessage } from './components/common/UiPrimitives';
import {
  AccountRestoredModal,
  AudioCallScreen,
  BannedScreen,
  CallEndedPanel,
  IncomingCallModal,
  PwaInstallBanner,
  PwaUpdateToast,
  UnderMaintenanceScreen,
  VideoCallScreen,
  WarningsBannerModal
} from './components/overlays/GlobalOverlays';

export default function App() {
  const [routePath, setRoutePath] = useState<string>(() =>
    typeof window !== 'undefined' ? window.location.pathname : '/'
  );
  const [activeTab, setActiveTab] = useState<MainTab>('messages');
  const [darkMode, setDarkMode] = useState<boolean>(() => {
    try {
      const saved = localStorage.getItem('lc_theme');
      if (saved === 'light') return false;
      if (saved === 'dark') return true;
      return window.matchMedia?.('(prefers-color-scheme: dark)').matches ?? false;
    } catch {
      return false;
    }
  });
  const [languageCode, setLanguageCode] = useState<string>(() => getSavedLanguageCode());

  const [booting, setBooting] = useState(true);
  const [user, setUser] = useState<AuthUser | null>(null);
  const [profile, setProfile] = useState<Profile | null>(null);
  const [selfMeta, setSelfMeta] = useState<SelfMeta | null>(null);
  const [needsOnboarding, setNeedsOnboarding] = useState(false);
  const [adminRole, setAdminRole] = useState<AdminRole>('none');
  const [unreadNotifications, setUnreadNotifications] = useState(0);
  const [unreadMessages, setUnreadMessages] = useState(0);
  const [missedCallsBadge, setMissedCallsBadge] = useState(0);
  const [maintenanceMode, setMaintenanceMode] = useState(false);

  // Mobile auto-hide chrome flags
  const [chatOpenOnMobile, setChatOpenOnMobile] = useState(false);
  const [familyOpenOnMobile, setFamilyOpenOnMobile] = useState(false);

  // Overlays & Modals
  const [langModalOpen, setLangModalOpen] = useState(false);
  const [notifModalOpen, setNotifModalOpen] = useState(false);
  const [officialModalOpen, setOfficialModalOpen] = useState(false);
  const [addFriendsOpen, setAddFriendsOpen] = useState(false);
  const [restoredModalOpen, setRestoredModalOpen] = useState(false);
  const [toast, setToast] = useState<ToastMessage | null>(null);

  // Calls & Safety Warnings
  const [activeCall, setActiveCall] = useState<CallRecord | null>(null);
  const [incomingCall, setIncomingCall] = useState<CallRecord | null>(null);
  const [callEndedSummary, setCallEndedSummary] = useState<CallRecord | null>(null);
  const [warnings, setWarnings] = useState<Array<{ id: string; reason: string; rule_broken?: string; created_at: string }>>([]);

  const showToast = (message: string, type: 'success' | 'error' | 'info' = 'success') => {
    const id = Date.now();
    setToast({ id, message, type });
    setTimeout(() => {
      setToast((prev) => (prev?.id === id ? null : prev));
    }, 3400);
  };

  useEffect(() => {
    if (typeof document !== 'undefined') {
      document.documentElement.classList.toggle('dark', darkMode);
    }
    try {
      localStorage.setItem('lc_theme', darkMode ? 'dark' : 'light');
    } catch {}
  }, [darkMode]);

  const navigateRoute = (nextPath: string) => {
    if (typeof window !== 'undefined') {
      window.history.pushState({}, '', nextPath);
      setRoutePath(nextPath);
    }
  };

  const changeLanguage = (code: string) => {
    setLanguageCode(code);
    applyDocumentLanguage(code);
    showToast(`Language updated (${code.toUpperCase()})`, 'info');
  };

  useEffect(() => {
    applyDocumentLanguage(languageCode);
    const onPop = () => setRoutePath(window.location.pathname);
    const onForceLogout = () => {
      setStoredToken(null);
      setCachedAuthSnapshot(null);
      setAdminPinToken(null);
      setUser(null);
      setProfile(null);
      setNeedsOnboarding(false);
      setAdminRole('none');
      void signOut(firebaseAuth).catch(() => {});
      navigateRoute('/');
    };
    window.addEventListener('popstate', onPop);
    window.addEventListener('liveconnect_force_logout', onForceLogout);
    return () => {
      window.removeEventListener('popstate', onPop);
      window.removeEventListener('liveconnect_force_logout', onForceLogout);
    };
  }, []);

  const waitForFirebaseUser = () =>
    new Promise<typeof firebaseAuth.currentUser>((resolve) => {
      if (firebaseAuth.currentUser) {
        resolve(firebaseAuth.currentUser);
        return;
      }
      let settled = false;
      const timer = setTimeout(() => {
        if (!settled) {
          settled = true;
          unsub();
          resolve(firebaseAuth.currentUser);
        }
      }, 2500);
      const unsub = onAuthStateChanged(firebaseAuth, (fbUser) => {
        if (!settled) {
          settled = true;
          clearTimeout(timer);
          unsub();
          resolve(fbUser);
        }
      });
    });

  const recoverViaFirebaseAuth = async (): Promise<'ok' | 'transient' | 'none'> => {
    try {
      const fbUser = await waitForFirebaseUser();
      if (!fbUser || !fbUser.email) return 'none';
      const synced = await apiRequest<{
        token: string;
        user: AuthUser;
        profile: Profile | null;
        needsOnboarding?: boolean;
        adminRole?: AdminRole;
      }>('/api/auth/firebase-sync', {
        method: 'POST',
        body: {
          uid: fbUser.uid,
          email: fbUser.email,
          displayName: fbUser.displayName,
          photoURL: fbUser.photoURL,
          provider: fbUser.providerData?.[0]?.providerId === 'password' ? 'email' : 'google',
          currentToken: getStoredToken() || undefined
        }
      });
      if (!synced?.token || !synced?.user) return 'transient';
      setStoredToken(synced.token);
      setUser(synced.user);
      setProfile((prev) => synced.profile || prev);
      setNeedsOnboarding(Boolean(synced.needsOnboarding));
      setAdminRole(synced.adminRole || synced.user.admin_role || 'none');
      setCachedAuthSnapshot({
        user: synced.user,
        profile: synced.profile || getCachedAuthSnapshot()?.profile || null,
        adminRole: synced.adminRole || synced.user.admin_role || 'none',
        needsOnboarding: Boolean(synced.needsOnboarding)
      });
      return 'ok';
    } catch (err) {
      const apiErr = err instanceof ApiError ? err : null;
      if (!apiErr || apiErr.isNetworkError || apiErr.status === 0 || apiErr.status >= 500 || apiErr.status === 429) {
        return 'transient';
      }
      return 'none';
    }
  };

  const hydrateSession = async (retryCount = 0) => {
    const token = getStoredToken();
    const cached = getCachedAuthSnapshot();

    // Immediately restore cached session snapshot so Render cold starts/redeploys never kick users out
    if (token && cached?.user) {
      setUser((prev) => prev || cached.user);
      setProfile((prev) => prev || cached.profile);
      setNeedsOnboarding(Boolean(cached.needsOnboarding));
      setAdminRole(cached.adminRole || cached.user.admin_role || 'none');
      setBooting(false);
    }

    if (!token) {
      // Try seamless recovery from persistent Firebase Auth session if token was cleared
      const status = await recoverViaFirebaseAuth();
      if (status === 'none' && cached?.user) {
        setCachedAuthSnapshot(null);
      } else if (status === 'transient' && retryCount < 3) {
        setTimeout(() => {
          void hydrateSession(retryCount + 1);
        }, (retryCount + 1) * 3000);
      }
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
      const nextAdminRole = res.adminRole || res.user?.admin_role || 'none';
      const nextProfile = res.profile || cached?.profile || null;
      const nextNeedsOnboarding = res.profile ? Boolean(res.needsOnboarding) : Boolean(cached?.needsOnboarding && !nextProfile);
      setUser(res.user);
      setProfile(nextProfile);
      setNeedsOnboarding(nextNeedsOnboarding);
      setAdminRole(nextAdminRole);
      setUnreadNotifications(res.unreadNotifications || 0);
      setMaintenanceMode(Boolean(res.maintenanceMode));
      setCachedAuthSnapshot({
        user: res.user,
        profile: nextProfile,
        adminRole: nextAdminRole,
        needsOnboarding: nextNeedsOnboarding
      });
      apiRequest<{ profile?: Profile; selfMeta?: SelfMeta }>('/api/profiles/me')
        .then((me) => {
          if (me.profile) {
            setProfile(me.profile);
            setCachedAuthSnapshot({
              user: res.user,
              profile: me.profile,
              adminRole: nextAdminRole,
              needsOnboarding: nextNeedsOnboarding
            });
          }
          if (me.selfMeta) setSelfMeta(me.selfMeta);
        })
        .catch(() => {});
    } catch (err) {
      const apiErr = err instanceof ApiError ? err : null;
      // Only log out when server explicitly enforces FORCE_LOGOUT
      if (apiErr?.forceLogout || apiErr?.code === 'FORCE_LOGOUT') {
        setStoredToken(null);
        setCachedAuthSnapshot(null);
        setUser(null);
        setProfile(null);
        setBooting(false);
        return;
      }

      // Network error / Render deploy / 502 / 503 / 504 / timeout: NEVER log out! Keep session alive and retry.
      if (!apiErr || apiErr.isNetworkError || apiErr.status === 0 || apiErr.status >= 500 || apiErr.status === 429) {
        if (retryCount < 3) {
          setTimeout(() => {
            void hydrateSession(retryCount + 1);
          }, (retryCount + 1) * 3000);
        }
        setBooting(false);
        return;
      }

      // On non-forced 401 (e.g. token from an old wiped deploy), try silent Firebase session recovery first
      if (apiErr.status === 401) {
        const status = await recoverViaFirebaseAuth();
        if (status === 'ok') {
          setBooting(false);
          return;
        }
        if (status === 'transient' && retryCount < 3) {
          setTimeout(() => {
            void hydrateSession(retryCount + 1);
          }, (retryCount + 1) * 3000);
          setBooting(false);
          return;
        }
        // Only clear local session token when unrecoverable AND no cached user exists (never on transient errors)
        if (status === 'none' && !cached?.user) {
          setStoredToken(null);
          setCachedAuthSnapshot(null);
          setUser(null);
          setProfile(null);
        }
      }
    } finally {
      setBooting(false);
    }
  };

  useEffect(() => {
    void hydrateSession();
  }, []);

  useEffect(() => {
    if (!user) return;
    apiRequest('/api/presence/heartbeat', { method: 'POST', body: { isOnline: true } }).catch(() => {});
    apiRequest<{ warnings: typeof warnings }>('/api/warnings/me')
      .then((res) => setWarnings(res.warnings || []))
      .catch(() => {});
    apiRequest<{ preferences?: { messages: boolean; soundEnabled: boolean } }>('/api/notifications/preferences')
      .then((res) => {
        if (res?.preferences) {
          setSoundAlertsEnabledCache(res.preferences.soundEnabled);
          setMessageAlertsEnabledCache(res.preferences.messages);
        }
      })
      .catch(() => {});

    let prevUnread = unreadNotifications;
    const pollIncoming = () => {
      apiRequest<{ incoming: CallRecord[] }>('/api/calls/incoming')
        .then((res) => {
          const first = res.incoming?.[0] || null;
          setIncomingCall(first);
          setMissedCallsBadge(res.incoming?.length || 0);
        })
        .catch(() => {});
    };
    const pollNotifCount = () => {
      apiRequest<{ unreadCount: number }>('/api/notifications')
        .then((res) => {
          const nextCount = Number(res.unreadCount || 0);
          if (nextCount > prevUnread) {
            playNotificationSound();
            showBrowserNotification('LiveConnect', `You have ${nextCount} unread notification(s).`, 'lc-unread');
          }
          prevUnread = nextCount;
          setUnreadNotifications(nextCount);
        })
        .catch(() => {});
    };
    pollIncoming();

    const hbTimer = setInterval(() => {
      apiRequest('/api/presence/heartbeat', { method: 'POST', body: { isOnline: true } }).catch(() => {});
    }, 45000);
    const callTimer = setInterval(pollIncoming, 3000);
    const notifTimer = setInterval(pollNotifCount, 12000);
    return () => {
      clearInterval(hbTimer);
      clearInterval(callTimer);
      clearInterval(notifTimer);
    };
  }, [user?.id]);

  const handleLogout = async (saveLoginInfo = true) => {
    const emailToSave = user?.email || '';
    await apiRequest('/api/auth/logout', { method: 'POST' }).catch(() => {});
    await signOut(firebaseAuth).catch(() => {});
    setStoredToken(null);
    setCachedAuthSnapshot(null);
    setAdminPinToken(null);
    try {
      if (saveLoginInfo && emailToSave) localStorage.setItem('lc_saved_login_email', emailToSave);
      else localStorage.removeItem('lc_saved_login_email');
    } catch {}
    setUser(null);
    setProfile(null);
    setSelfMeta(null);
    setNeedsOnboarding(false);
    setAdminRole('none');
    setActiveCall(null);
    setIncomingCall(null);
    navigateRoute('/');
  };

  const handleOpenDirectChat = async (targetUserId: string) => {
    try {
      await apiRequest('/api/chats/direct', { method: 'POST', body: { targetUserId } });
      setActiveTab('messages');
      if (routePath !== '/') navigateRoute('/');
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Unable to start chat', 'error');
    }
  };

  const handleStartCall = async (calleeId: string, callType: 'audio' | 'video') => {
    try {
      const res = await apiRequest<{ call: CallRecord }>('/api/calls', {
        method: 'POST',
        body: { calleeId, callType }
      });
      setActiveCall(res.call);
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Unable to place call', 'error');
    }
  };

  const handleAcceptCall = async (call: CallRecord) => {
    try {
      const res = await apiRequest<{ call: CallRecord }>(`/api/calls/${call.id}`, {
        method: 'PATCH',
        body: { status: 'connected' }
      });
      setIncomingCall(null);
      setActiveCall(res.call || call);
    } catch {}
  };

  const handleDeclineCall = async (call: CallRecord) => {
    await apiRequest(`/api/calls/${call.id}`, { method: 'PATCH', body: { status: 'rejected' } }).catch(() => {});
    setIncomingCall(null);
  };

  const handleEndCall = async (call: CallRecord) => {
    try {
      const res = await apiRequest<{ call: CallRecord }>(`/api/calls/${call.id}`, {
        method: 'PATCH',
        body: { status: 'ended' }
      });
      setCallEndedSummary(res.call || call);
    } catch {
      setCallEndedSummary(call);
    }
    setActiveCall(null);
  };

  // Standalone Public Routes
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
          setCachedAuthSnapshot(null);
          setUser(null);
          setProfile(null);
        }}
      />
    );
  }

  if (booting) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-neutral-50 text-sm font-semibold text-neutral-600 dark:bg-neutral-950 dark:text-neutral-300">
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
          const nextRole = payload.user.admin_role || 'none';
          const nextOnboard = Boolean(payload.needsOnboarding);
          setUser(payload.user);
          setProfile(payload.profile);
          setNeedsOnboarding(nextOnboard);
          setAdminRole(nextRole);
          setCachedAuthSnapshot({
            user: payload.user,
            profile: payload.profile,
            adminRole: nextRole,
            needsOnboarding: nextOnboard
          });
          if (routePath !== '/admin') navigateRoute('/');
        }}
        onNavigateRoute={(p) => navigateRoute(p)}
      />
    );
  }

  if (user.status === 'suspended' || user.status === 'disabled') {
    return (
      <BannedScreen
        status={user.status}
        reason={user.ban_reason}
        strikeCount={user.strike_count}
        onLogout={handleLogout}
      />
    );
  }

  if (maintenanceMode && adminRole !== 'super_admin' && routePath !== '/admin') {
    return <UnderMaintenanceScreen onRetry={() => void hydrateSession()} />;
  }

  if (needsOnboarding) {
    return (
      <OnboardingScreen
        existingProfile={profile}
        prefillName={profile?.display_name || user.email.split('@')[0]}
        prefillEmail={user.email}
        prefillAvatar={profile?.avatar_url}
        onCompleted={(payload) => {
          setUser(payload.user);
          setProfile(payload.profile);
          if (payload.selfMeta) setSelfMeta(payload.selfMeta);
          setNeedsOnboarding(false);
        }}
        onSignOut={() => void handleLogout(false)}
      />
    );
  }

  // Standalone Admin Route
  if (routePath === '/admin') {
    return (
      <div className="min-h-screen bg-neutral-50 p-4 dark:bg-neutral-950">
        <AdminView onExitAdmin={() => navigateRoute('/')} />
        <Toast toast={toast} onDismiss={() => setToast(null)} />
      </div>
    );
  }

  const isStaff = adminRole === 'super_admin' || adminRole === 'moderator' || adminRole === 'support';
  const hideMobileChrome =
    (activeTab === 'messages' && chatOpenOnMobile) || (activeTab === 'family' && familyOpenOnMobile);
  const badges = { messages: unreadMessages, calls: missedCallsBadge, family: 0 };

  return (
    <div className="flex min-h-screen bg-neutral-50/50 text-neutral-900 dark:bg-neutral-950 dark:text-neutral-100">
      {/* Desktop Left Sidebar */}
      <SidebarNav
        activeTab={activeTab}
        onSelectTab={(tab) => setActiveTab(tab)}
        profile={profile}
        email={user.email}
        languageCode={languageCode}
        unreadNotifications={unreadNotifications}
        badges={badges}
        isStaff={isStaff}
        onOpenLanguage={() => setLangModalOpen(true)}
        onOpenNotifications={() => setNotifModalOpen(true)}
        onOpenAdmin={() => navigateRoute('/admin')}
        onLogout={handleLogout}
      />

      {/* Main Content Area */}
      <div className="flex min-w-0 flex-1 flex-col">
        <MobileHeader
          hidden={hideMobileChrome}
          languageCode={languageCode}
          unreadNotifications={unreadNotifications}
          onOpenLanguage={() => setLangModalOpen(true)}
          onOpenNotifications={() => setNotifModalOpen(true)}
        />

        <main
          className={`flex-1 ${
            hideMobileChrome ? 'p-0' : 'p-3 pb-24 sm:p-5 md:pb-5'
          }`}
        >
          {!hideMobileChrome && (
            <div className="mx-auto max-w-5xl">
              <PwaInstallBanner />
              <PushBanner />
            </div>
          )}

          {activeTab === 'messages' && (
            <ChatsView
              myUserId={user.id}
              darkMode={darkMode}
              onOpenOfficialTab={() => setOfficialModalOpen(true)}
              onStartCall={handleStartCall}
              onFindFriends={() => setActiveTab('search')}
              onOpenAddFriends={() => setAddFriendsOpen(true)}
              onActiveChatChange={setChatOpenOnMobile}
              onUnreadTotalChange={setUnreadMessages}
              onNotify={showToast}
            />
          )}

          {activeTab === 'search' && (
            <SearchTab
              myProfile={profile}
              onOpenChat={handleOpenDirectChat}
              onStartCall={handleStartCall}
              onNotify={showToast}
            />
          )}

          {activeTab === 'calls' && (
            <CallsTab
              myUserId={user.id}
              onStartCall={handleStartCall}
              onOpenChat={handleOpenDirectChat}
              onOpenSearch={() => setActiveTab('search')}
              onNotify={showToast}
            />
          )}

          {activeTab === 'family' && (
            <FamiliesView
              myUserId={user.id}
              onActiveFamilyChange={setFamilyOpenOnMobile}
              onNotify={showToast}
            />
          )}

          {activeTab === 'profile' && (
            <ProfileTab
              user={user}
              profile={profile}
              selfMeta={selfMeta}
              darkMode={darkMode}
              languageCode={languageCode}
              onToggleTheme={() => setDarkMode((prev) => !prev)}
              onSetDarkMode={(next) => setDarkMode(next)}
              onOpenLanguage={() => setLangModalOpen(true)}
              onProfileUpdated={(p) => setProfile(p)}
              onSelfMetaUpdated={(m) => setSelfMeta(m)}
              onNavigateRoute={navigateRoute}
              onLogout={(save) => void handleLogout(save)}
              onAccountDeleted={() => {
                setStoredToken(null);
                setCachedAuthSnapshot(null);
                setAdminPinToken(null);
                setUser(null);
                setProfile(null);
                setSelfMeta(null);
                setNeedsOnboarding(false);
                navigateRoute('/');
              }}
              onNotify={showToast}
            />
          )}
        </main>

        <BottomNav
          hidden={hideMobileChrome}
          activeTab={activeTab}
          onSelectTab={(tab) => setActiveTab(tab)}
          badges={badges}
        />
      </div>

      {/* Blocking safety modal if existing account lacks private phone or 18+ age */}
      <CompleteProfileModal
        open={Boolean(selfMeta?.needsProfileCompletion)}
        initialPhone={selfMeta?.phoneNumber}
        initialAge={selfMeta?.age}
        onCompleted={(meta, updatedProfile) => {
          setSelfMeta(meta);
          if (updatedProfile) setProfile(updatedProfile);
          showToast('Safety profile completed!', 'success');
        }}
        onSignOut={() => void handleLogout(false)}
      />

      {/* Modals */}
      <LanguageModal
        open={langModalOpen}
        selectedCode={languageCode}
        onSelect={(code) => {
          changeLanguage(code);
          setLangModalOpen(false);
        }}
        onClose={() => setLangModalOpen(false)}
      />

      <AddFriendsScreen
        open={addFriendsOpen}
        onClose={() => setAddFriendsOpen(false)}
        onOpenChat={handleOpenDirectChat}
        onStartCall={handleStartCall}
        onNotify={showToast}
      />

      {notifModalOpen && (
        <div className="fixed inset-0 z-[65] flex items-center justify-center bg-black/60 p-3 backdrop-blur-sm sm:p-6">
          <div className="flex max-h-[88vh] w-full max-w-2xl flex-col overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <div className="flex items-center justify-between border-b border-neutral-200 px-5 py-3.5 dark:border-neutral-800">
              <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Notifications</h3>
              <button
                type="button"
                onClick={() => setNotifModalOpen(false)}
                aria-label="Close notifications"
                className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
              >
                <X size={18} />
              </button>
            </div>
            <div className="flex-1 overflow-y-auto bg-slate-950 p-3">
              <NotificationsView
                myUserId={user.id}
                onUnreadChange={setUnreadNotifications}
                onNavigateTab={(t) => {
                  setNotifModalOpen(false);
                  if (t === 'chats') setActiveTab('messages');
                  else if (t === 'calls') setActiveTab('calls');
                  else if (t === 'families') setActiveTab('family');
                  else if (t === 'friends') setActiveTab('search');
                  else if (t === 'official') setOfficialModalOpen(true);
                  else setActiveTab('profile');
                }}
              />
            </div>
          </div>
        </div>
      )}

      {officialModalOpen && (
        <div className="fixed inset-0 z-[65] flex items-center justify-center bg-black/60 p-3 backdrop-blur-sm sm:p-6">
          <div className="flex max-h-[90vh] w-full max-w-4xl flex-col overflow-hidden rounded-3xl border border-neutral-200 bg-white shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <div className="flex items-center justify-between border-b border-neutral-200 px-5 py-3.5 dark:border-neutral-800">
              <h3 className="text-sm font-bold text-neutral-900 dark:text-white">LiveConnect Official Broadcasts</h3>
              <button
                type="button"
                onClick={() => setOfficialModalOpen(false)}
                aria-label="Close official chat"
                className="rounded-xl p-1.5 text-neutral-500 hover:bg-neutral-100 dark:hover:bg-neutral-800"
              >
                <X size={18} />
              </button>
            </div>
            <div className="flex-1 overflow-y-auto bg-slate-950 p-4">
              <OfficialChatView />
            </div>
          </div>
        </div>
      )}

      {/* Global Overlays */}
      {incomingCall && (!activeCall || activeCall.id !== incomingCall.id) && (
        <IncomingCallModal call={incomingCall} onAccept={handleAcceptCall} onDecline={handleDeclineCall} />
      )}

      {activeCall && activeCall.call_type === 'audio' && (
        <AudioCallScreen call={activeCall} myUserId={user.id} onEnd={handleEndCall} />
      )}

      {activeCall && activeCall.call_type === 'video' && (
        <VideoCallScreen call={activeCall} myUserId={user.id} onEnd={handleEndCall} />
      )}

      {callEndedSummary && (
        <CallEndedPanel call={callEndedSummary} myUserId={user.id} onClose={() => setCallEndedSummary(null)} />
      )}

      {warnings.length > 0 && (
        <WarningsBannerModal
          warning={warnings[0]}
          remainingCount={warnings.length}
          onAcknowledge={async (id) => {
            await apiRequest(`/api/warnings/${id}/ack`, { method: 'POST' }).catch(() => {});
            setWarnings((prev) => prev.slice(1));
          }}
        />
      )}

      {restoredModalOpen && <AccountRestoredModal onClose={() => setRestoredModalOpen(false)} />}

      <PwaUpdateToast />
      <Toast toast={toast} onDismiss={() => setToast(null)} />
    </div>
  );
}
