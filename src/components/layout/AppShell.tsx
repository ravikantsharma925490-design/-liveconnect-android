import React from 'react';
import {
  Radio,
  Bell,
  MessageSquare,
  Search,
  Phone,
  Users,
  User,
  LogOut,
  Shield
} from 'lucide-react';
import { getLanguageFlag, UserAvatar } from '../common/UiPrimitives';
import type { Profile } from '../../lib/types';

export type MainTab = 'messages' | 'search' | 'calls' | 'family' | 'profile';

interface NavBadgeMap {
  messages: number;
  calls: number;
  family: number;
}

const NAV_ITEMS: Array<{ id: MainTab; label: string; icon: React.ComponentType<{ size?: number; className?: string }> }> = [
  { id: 'messages', label: 'Messages', icon: MessageSquare },
  { id: 'search', label: 'Search ID', icon: Search },
  { id: 'calls', label: 'Calls', icon: Phone },
  { id: 'family', label: 'Family', icon: Users },
  { id: 'profile', label: 'Profile', icon: User }
];

function getBadgeCount(id: MainTab, badges: NavBadgeMap): number {
  if (id === 'messages') return badges.messages;
  if (id === 'calls') return badges.calls;
  if (id === 'family') return badges.family;
  return 0;
}

export function SidebarNav({
  activeTab,
  onSelectTab,
  profile,
  email,
  languageCode,
  unreadNotifications,
  badges,
  isStaff,
  onOpenLanguage,
  onOpenNotifications,
  onOpenAdmin,
  onLogout
}: {
  activeTab: MainTab;
  onSelectTab: (tab: MainTab) => void;
  profile: Profile | null;
  email: string;
  languageCode: string;
  unreadNotifications: number;
  badges: NavBadgeMap;
  isStaff: boolean;
  onOpenLanguage: () => void;
  onOpenNotifications: () => void;
  onOpenAdmin: () => void;
  onLogout: () => void;
}) {
  const shortLang = languageCode.split('-')[0].toUpperCase();

  return (
    <aside className="hidden w-64 shrink-0 flex-col border-r border-neutral-200 bg-white dark:border-neutral-800 dark:bg-neutral-900 md:flex lg:w-72">
      {/* Top Brand Header */}
      <div className="flex items-center justify-between border-b border-neutral-200 px-4 py-4 dark:border-neutral-800">
        <div className="flex min-w-0 items-center gap-2.5">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-lg shadow-blue-500/20">
            <Radio size={20} />
          </div>
          <div className="min-w-0">
            <div className="truncate text-sm font-bold text-neutral-900 dark:text-white">LiveConnect</div>
            <div className="flex items-center gap-1.5 text-[11px] font-medium text-emerald-600 dark:text-emerald-400">
              <span className="relative flex h-2 w-2">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-emerald-400 opacity-75" />
                <span className="relative inline-flex h-2 w-2 rounded-full bg-emerald-500" />
              </span>
              Connected &amp; Live
            </div>
          </div>
        </div>
        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={onOpenLanguage}
            title="Change Language"
            className="flex h-9 w-9 items-center justify-center rounded-xl text-base hover:bg-neutral-100 dark:hover:bg-neutral-800"
          >
            {getLanguageFlag(languageCode)}
          </button>
          <button
            type="button"
            onClick={onOpenNotifications}
            title="Notifications"
            className="relative flex h-9 w-9 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 hover:text-neutral-900 dark:text-neutral-300 dark:hover:bg-neutral-800 dark:hover:text-white"
          >
            <Bell size={18} />
            {unreadNotifications > 0 && (
              <span className="absolute -right-0.5 -top-0.5 flex h-4.5 min-w-4.5 items-center justify-center rounded-full bg-red-500 px-1 text-[10px] font-bold text-white ring-2 ring-white dark:ring-neutral-900">
                {unreadNotifications > 99 ? '99+' : unreadNotifications}
              </span>
            )}
          </button>
        </div>
      </div>

      {/* Menu Section */}
      <div className="flex-1 overflow-y-auto px-3 py-4">
        <div className="mb-2 flex items-center justify-between px-3">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-neutral-400 dark:text-neutral-500">
            Menu
          </span>
          <button
            type="button"
            onClick={onOpenLanguage}
            className="rounded-lg border border-neutral-200 bg-neutral-50 px-2 py-0.5 text-[10px] font-bold text-neutral-600 hover:border-blue-300 hover:text-blue-600 dark:border-neutral-700 dark:bg-neutral-800 dark:text-neutral-300 dark:hover:text-blue-400"
          >
            {shortLang}
          </button>
        </div>

        <nav className="space-y-1">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            const count = getBadgeCount(item.id, badges);
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectTab(item.id)}
                className={`flex w-full items-center justify-between rounded-2xl px-3.5 py-2.5 text-sm font-semibold transition ${
                  active
                    ? 'bg-blue-600 text-white shadow-md shadow-blue-500/20'
                    : 'text-neutral-600 hover:bg-neutral-100 hover:text-neutral-900 dark:text-neutral-300 dark:hover:bg-neutral-800/80 dark:hover:text-white'
                }`}
              >
                <span className="flex items-center gap-3">
                  <Icon size={18} />
                  <span>{item.label}</span>
                </span>
                {count > 0 && (
                  <span
                    className={`flex h-5 min-w-5 items-center justify-center rounded-full px-1.5 text-[10px] font-bold ${
                      active ? 'bg-white text-blue-600' : 'bg-red-500 text-white'
                    }`}
                  >
                    {count > 99 ? '99+' : count}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        {isStaff && (
          <button
            type="button"
            onClick={onOpenAdmin}
            className="mt-4 flex w-full items-center gap-2.5 rounded-2xl border border-blue-200 bg-blue-50 px-3.5 py-2.5 text-xs font-semibold text-blue-700 transition hover:bg-blue-100 dark:border-blue-900/60 dark:bg-blue-950/40 dark:text-blue-300 dark:hover:bg-blue-950/70"
          >
            <Shield size={16} /> Admin Console
          </button>
        )}
      </div>

      {/* Bottom User Footer */}
      <div className="border-t border-neutral-200 p-3 dark:border-neutral-800">
        <div className="flex items-center justify-between gap-2 rounded-2xl bg-neutral-50 p-2.5 dark:bg-neutral-950/70">
          <button
            type="button"
            onClick={() => onSelectTab('profile')}
            className="flex min-w-0 flex-1 items-center gap-2.5 text-left"
          >
            <UserAvatar src={profile?.avatar_url} name={profile?.display_name || email} size="sm" online />
            <div className="min-w-0">
              <div className="truncate text-xs font-bold text-neutral-900 dark:text-white">
                {profile?.display_name || 'LiveConnect User'}
              </div>
              <div className="truncate text-[11px] text-neutral-500 dark:text-neutral-400">
                @{profile?.username || email.split('@')[0]}
              </div>
            </div>
          </button>
          <button
            type="button"
            onClick={onLogout}
            title="Log Out"
            aria-label="Log Out"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-neutral-500 hover:bg-red-50 hover:text-red-600 dark:text-neutral-400 dark:hover:bg-red-950/40 dark:hover:text-red-400"
          >
            <LogOut size={16} />
          </button>
        </div>
      </div>
    </aside>
  );
}

export function MobileHeader({
  hidden,
  languageCode,
  unreadNotifications,
  onOpenLanguage,
  onOpenNotifications
}: {
  hidden?: boolean;
  languageCode: string;
  unreadNotifications: number;
  onOpenLanguage: () => void;
  onOpenNotifications: () => void;
}) {
  if (hidden) return null;
  return (
    <header className="sticky top-0 z-20 flex items-center justify-between border-b border-neutral-200 bg-white/95 px-4 py-3 backdrop-blur dark:border-neutral-800 dark:bg-neutral-900/95 md:hidden">
      <div className="flex items-center gap-2.5">
        <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-blue-600 text-white shadow-md shadow-blue-500/20">
          <Radio size={18} />
        </div>
        <div>
          <div className="text-sm font-bold leading-tight text-neutral-900 dark:text-white">LiveConnect</div>
          <div className="flex items-center gap-1 text-[10px] font-medium text-emerald-600 dark:text-emerald-400">
            <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-emerald-500" />
            Connected &amp; Live
          </div>
        </div>
      </div>
      <div className="flex items-center gap-1">
        <button
          type="button"
          onClick={onOpenLanguage}
          aria-label="Select Language"
          className="flex h-9 w-9 items-center justify-center rounded-xl text-lg hover:bg-neutral-100 dark:hover:bg-neutral-800"
        >
          {getLanguageFlag(languageCode)}
        </button>
        <button
          type="button"
          onClick={onOpenNotifications}
          aria-label="Notifications"
          className="relative flex h-9 w-9 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
        >
          <Bell size={19} />
          {unreadNotifications > 0 && (
            <span className="absolute -right-0.5 -top-0.5 flex h-4.5 min-w-4.5 items-center justify-center rounded-full bg-red-500 px-1 text-[9px] font-bold text-white ring-2 ring-white dark:ring-neutral-900">
              {unreadNotifications > 99 ? '99+' : unreadNotifications}
            </span>
          )}
        </button>
      </div>
    </header>
  );
}

export function BottomNav({
  hidden,
  activeTab,
  onSelectTab,
  badges
}: {
  hidden?: boolean;
  activeTab: MainTab;
  onSelectTab: (tab: MainTab) => void;
  badges: NavBadgeMap;
}) {
  if (hidden) return null;
  return (
    <nav className="fixed bottom-0 left-0 right-0 z-30 grid grid-cols-5 border-t border-neutral-200 bg-white/95 px-1 py-1.5 backdrop-blur dark:border-neutral-800 dark:bg-neutral-900/95 md:hidden">
      {NAV_ITEMS.map((item) => {
        const Icon = item.icon;
        const active = activeTab === item.id;
        const count = getBadgeCount(item.id, badges);
        return (
          <button
            key={item.id}
            type="button"
            onClick={() => onSelectTab(item.id)}
            className={`relative flex flex-col items-center justify-center gap-0.5 rounded-xl py-1 text-[10px] font-semibold transition ${
              active ? 'text-blue-600 dark:text-blue-400' : 'text-neutral-500 dark:text-neutral-400'
            }`}
          >
            <div
              className={`relative flex h-7 w-11 items-center justify-center rounded-full transition ${
                active ? 'bg-blue-100 text-blue-600 dark:bg-blue-900/50 dark:text-blue-400' : ''
              }`}
            >
              <Icon size={18} />
              {count > 0 && (
                <span className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-red-500 px-1 text-[9px] font-bold text-white ring-2 ring-white dark:ring-neutral-900">
                  {count > 99 ? '99+' : count}
                </span>
              )}
            </div>
            <span className="truncate">{item.label}</span>
          </button>
        );
      })}
    </nav>
  );
}
