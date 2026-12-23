import React, { useEffect, useState } from 'react';
import { Bell, CheckCheck, Trash2, MessageCircle, Phone, Users, ShieldAlert, Megaphone, UserPlus } from 'lucide-react';
import { collection, limit, onSnapshot, orderBy, query } from 'firebase/firestore';
import { apiRequest } from '../../lib/api';
import { firebaseAuth, firestoreDb } from '../../lib/firebase';
import type { NotificationItem } from '../../lib/types';

export function NotificationsView({
  myUserId,
  onUnreadChange,
  onNavigateTab
}: {
  myUserId: string;
  onUnreadChange: (count: number) => void;
  onNavigateTab: (tab: string) => void;
}) {
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [filter, setFilter] = useState<'all' | 'unread'>('all');

  const loadRestNotifications = async () => {
    try {
      const res = await apiRequest<{ notifications: NotificationItem[]; unreadCount: number }>('/api/notifications');
      setItems(res.notifications || []);
      onUnreadChange(res.unreadCount || 0);
    } catch {}
  };

  useEffect(() => {
    loadRestNotifications();
    const timer = setInterval(loadRestNotifications, 10000);

    let unsub: (() => void) | undefined;
    const fbUid = firebaseAuth.currentUser?.uid;
    if (fbUid && fbUid === myUserId) {
      try {
        const q = query(
          collection(firestoreDb, 'users', fbUid, 'notifications'),
          orderBy('createdAt', 'desc'),
          limit(60)
        );
        unsub = onSnapshot(
          q,
          (snap) => {
            if (!snap.empty) {
              const fbList: NotificationItem[] = snap.docs.map((d) => {
                const data = d.data() as Record<string, any>;
                const created =
                  typeof data.createdAt?.toDate === 'function'
                    ? data.createdAt.toDate().toISOString()
                    : String(data.createdAt || new Date().toISOString());
                return {
                  id: d.id,
                  userId: String(data.userId || fbUid),
                  actorId: String(data.actorId || 'system'),
                  actorDisplayName: data.actorDisplayName || null,
                  actorUsername: data.actorUsername || null,
                  actorAvatarUrl: data.actorAvatarUrl || null,
                  type: String(data.type || 'announcement'),
                  title: String(data.title || 'Notification'),
                  message: String(data.message || ''),
                  referenceId: data.referenceId || null,
                  isRead: Boolean(data.isRead),
                  createdAt: created
                };
              });
              setItems((prev) => {
                const merged = new Map<string, NotificationItem>();
                for (const item of fbList) merged.set(item.id, item);
                for (const item of prev) if (!merged.has(item.id)) merged.set(item.id, item);
                const list = Array.from(merged.values()).sort(
                  (a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime()
                );
                onUnreadChange(list.filter((n) => !n.isRead).length);
                return list;
              });
            }
          },
          () => {
            // Firestore rules/session fallback relies on REST polling cleanly
          }
        );
      } catch {}
    }

    return () => {
      clearInterval(timer);
      if (unsub) unsub();
    };
  }, [myUserId]);

  const markRead = async (n: NotificationItem) => {
    await apiRequest(`/api/notifications/${n.id}/read`, { method: 'POST' }).catch(() => {});
    setItems((prev) => {
      const next = prev.map((x) => (x.id === n.id ? { ...x, isRead: true } : x));
      onUnreadChange(next.filter((x) => !x.isRead).length);
      return next;
    });
    if (n.type.startsWith('call_')) onNavigateTab('calls');
    else if (n.type === 'message') onNavigateTab('chats');
    else if (n.type.startsWith('family_')) onNavigateTab('families');
    else if (n.type.startsWith('follow')) onNavigateTab('friends');
    else if (n.type === 'official_chat' || n.type === 'announcement') onNavigateTab('official');
    else if (n.type === 'support_reply') onNavigateTab('help');
  };

  const markAllRead = async () => {
    await apiRequest('/api/notifications/read-all', { method: 'POST' });
    setItems((prev) => prev.map((x) => ({ ...x, isRead: true })));
    onUnreadChange(0);
  };

  const removeOne = async (id: string) => {
    await apiRequest(`/api/notifications/${id}`, { method: 'DELETE' });
    setItems((prev) => {
      const next = prev.filter((x) => x.id !== id);
      onUnreadChange(next.filter((x) => !x.isRead).length);
      return next;
    });
  };

  const shown = filter === 'unread' ? items.filter((n) => !n.isRead) : items;

  const iconForType = (type: string) => {
    if (type.startsWith('call')) return <Phone size={16} className="text-emerald-400" />;
    if (type === 'message') return <MessageCircle size={16} className="text-blue-400" />;
    if (type.startsWith('family')) return <Users size={16} className="text-indigo-400" />;
    if (type.startsWith('follow')) return <UserPlus size={16} className="text-sky-400" />;
    if (type.startsWith('account') || type === 'appeal_update') return <ShieldAlert size={16} className="text-amber-400" />;
    if (type === 'announcement' || type === 'official_chat') return <Megaphone size={16} className="text-purple-400" />;
    return <Bell size={16} className="text-slate-300" />;
  };

  return (
    <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 pb-4">
        <div>
          <h2 className="text-lg font-bold text-white">Notifications</h2>
          <p className="text-xs text-slate-400">Real-time updates for messages, calls, Family groups, follows, and safety notices.</p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setFilter('all')}
            className={`rounded-lg px-3 py-1.5 text-xs font-semibold ${filter === 'all' ? 'bg-blue-600 text-white' : 'bg-slate-900 text-slate-400'}`}
          >
            All ({items.length})
          </button>
          <button
            type="button"
            onClick={() => setFilter('unread')}
            className={`rounded-lg px-3 py-1.5 text-xs font-semibold ${filter === 'unread' ? 'bg-blue-600 text-white' : 'bg-slate-900 text-slate-400'}`}
          >
            Unread ({items.filter((i) => !i.isRead).length})
          </button>
          <button
            type="button"
            onClick={markAllRead}
            className="flex items-center gap-1 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-800"
          >
            <CheckCheck size={14} /> Mark All Read
          </button>
        </div>
      </div>

      <div className="mt-3 divide-y divide-slate-800/80">
        {shown.length === 0 ? (
          <div className="py-12 text-center text-xs text-slate-500">No notifications to display.</div>
        ) : (
          shown.map((n) => (
            <div
              key={n.id}
              className={`flex items-start justify-between gap-3 rounded-xl px-3 py-3 transition ${
                n.isRead ? 'opacity-75' : 'bg-blue-950/20'
              }`}
            >
              <button type="button" onClick={() => markRead(n)} className="flex flex-1 items-start gap-3 text-left">
                <div className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-slate-900">
                  {iconForType(n.type)}
                </div>
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-semibold text-white">{n.title}</span>
                    {!n.isRead && <span className="h-2 w-2 rounded-full bg-blue-500" />}
                  </div>
                  <p className="mt-0.5 text-xs text-slate-300">{n.message}</p>
                  <div className="mt-1 text-[11px] text-slate-500">
                    {new Date(n.createdAt).toLocaleString()}
                  </div>
                </div>
              </button>
              <button
                type="button"
                onClick={() => removeOne(n.id)}
                aria-label="Delete notification"
                className="rounded-lg p-2 text-slate-500 hover:bg-slate-900 hover:text-red-400"
              >
                <Trash2 size={14} />
              </button>
            </div>
          ))
        )}
      </div>
    </div>
  );
}
