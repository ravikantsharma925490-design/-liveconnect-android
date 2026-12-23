import React, { useEffect, useState } from 'react';
import { Bell, X } from 'lucide-react';
import { playNotificationSound, showBrowserNotification } from '../../lib/soundAlerts';

const DISMISS_KEY = 'lc_push_banner_dismissed';

export function PushBanner() {
  const [visible, setVisible] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof Notification === 'undefined') return;
    if (Notification.permission !== 'default') return;
    if (localStorage.getItem(DISMISS_KEY) === '1') return;
    setVisible(true);
  }, []);

  if (!visible) return null;

  const enableNotifications = async () => {
    if (typeof Notification === 'undefined') return;
    setBusy(true);
    try {
      const result = await Notification.requestPermission();
      if (result === 'granted') {
        playNotificationSound();
        showBrowserNotification('LiveConnect Alerts Enabled', 'You will now get alerts for messages, calls, and updates.', 'test-enabled');
      }
      setVisible(false);
    } catch {
      setVisible(false);
    } finally {
      setBusy(false);
    }
  };

  const dismiss = () => {
    localStorage.setItem(DISMISS_KEY, '1');
    setVisible(false);
  };

  return (
    <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-blue-500/30 bg-blue-950/30 px-4 py-3 text-xs text-slate-200">
      <div className="flex items-center gap-2.5">
        <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-blue-600/20 text-blue-400">
          <Bell size={16} />
        </div>
        <div>
          <div className="font-semibold text-white">Enable real-time notifications</div>
          <div className="text-[11px] text-slate-400">
            Get instant browser alerts and subtle sound chimes for messages, calls, and Family updates.
          </div>
        </div>
      </div>
      <div className="flex items-center gap-2">
        <button
          type="button"
          disabled={busy}
          onClick={enableNotifications}
          className="rounded-xl bg-blue-600 px-3 py-1.5 font-semibold text-white hover:bg-blue-500 disabled:opacity-60"
        >
          {busy ? 'Enabling...' : 'Enable Alerts'}
        </button>
        <button
          type="button"
          onClick={dismiss}
          aria-label="Dismiss notification prompt"
          className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-800 hover:text-white"
        >
          <X size={15} />
        </button>
      </div>
    </div>
  );
}
