const SOUND_PREF_KEY = 'lc_sound_alerts_enabled';
const MSG_PREF_KEY = 'lc_notif_pref_messages';

let audioCtx: AudioContext | null = null;

function getAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') return null;
  if (!audioCtx) {
    const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!Ctx) return null;
    try {
      audioCtx = new Ctx();
    } catch {
      return null;
    }
  }
  if (audioCtx.state === 'suspended') {
    audioCtx.resume().catch(() => {});
  }
  return audioCtx;
}

export function isSoundAlertsEnabled(): boolean {
  if (typeof window === 'undefined') return true;
  const val = localStorage.getItem(SOUND_PREF_KEY);
  return val === null ? true : val === 'true';
}

export function setSoundAlertsEnabledCache(enabled: boolean): void {
  if (typeof window === 'undefined') return;
  localStorage.setItem(SOUND_PREF_KEY, enabled ? 'true' : 'false');
}

export function setMessageAlertsEnabledCache(enabled: boolean): void {
  if (typeof window === 'undefined') return;
  localStorage.setItem(MSG_PREF_KEY, enabled ? 'true' : 'false');
}

export function isMessageAlertsEnabled(): boolean {
  if (typeof window === 'undefined') return true;
  const val = localStorage.getItem(MSG_PREF_KEY);
  return val === null ? true : val === 'true';
}

function playToneSequence(notes: Array<{ freq: number; delay: number; duration: number; gain: number }>) {
  if (!isSoundAlertsEnabled()) return;
  const ctx = getAudioContext();
  if (!ctx || ctx.state !== 'running') return;
  const startAt = ctx.currentTime;
  for (const n of notes) {
    try {
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(n.freq, startAt + n.delay);
      g.gain.setValueAtTime(0.0001, startAt + n.delay);
      g.gain.exponentialRampToValueAtTime(n.gain, startAt + n.delay + 0.015);
      g.gain.exponentialRampToValueAtTime(0.0001, startAt + n.delay + n.duration);
      osc.connect(g);
      g.connect(ctx.destination);
      osc.start(startAt + n.delay);
      osc.stop(startAt + n.delay + n.duration + 0.02);
    } catch {
      // Ignore oscillator errors on locked audio devices
    }
  }
}

export function playMessageSound(): void {
  if (!isMessageAlertsEnabled()) return;
  playToneSequence([
    { freq: 587.33, delay: 0, duration: 0.14, gain: 0.07 },
    { freq: 880, delay: 0.09, duration: 0.2, gain: 0.06 }
  ]);
}

export function playNotificationSound(): void {
  playToneSequence([
    { freq: 659.25, delay: 0, duration: 0.12, gain: 0.06 },
    { freq: 783.99, delay: 0.08, duration: 0.14, gain: 0.06 },
    { freq: 1046.5, delay: 0.17, duration: 0.24, gain: 0.05 }
  ]);
}

export function showBrowserNotification(title: string, body: string, tag?: string): void {
  if (typeof window === 'undefined' || typeof Notification === 'undefined') return;
  if (Notification.permission !== 'granted') return;
  if (document.visibilityState === 'visible' && !tag?.startsWith('test-')) return;
  try {
    new Notification(title, {
      body: body.slice(0, 140),
      icon: '/icons/icon-192.png',
      badge: '/icons/icon-96.png',
      tag: tag || 'liveconnect-alert'
    });
  } catch {
    // Some WebViews disallow new Notification() without SW registration
  }
}

// Unlock WebAudio on the first user gesture
if (typeof window !== 'undefined') {
  const unlock = () => {
    getAudioContext();
    window.removeEventListener('pointerdown', unlock);
    window.removeEventListener('keydown', unlock);
  };
  window.addEventListener('pointerdown', unlock, { passive: true, once: true });
  window.addEventListener('keydown', unlock, { passive: true, once: true });
}
