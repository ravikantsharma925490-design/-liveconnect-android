import { Capacitor } from '@capacitor/core';

export interface SafeLocationResult {
  latitude: number;
  longitude: number;
  accuracy?: number;
}

export interface SafeShareResult {
  shared: boolean;
  method: 'capacitor' | 'web_share' | 'clipboard' | 'none';
}

export function isNativeAndroid(): boolean {
  return Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android';
}

export function isNativePlatform(): boolean {
  return Capacitor.isNativePlatform();
}

export async function readDeviceContactsSafe(): Promise<string[]> {
  if (Capacitor.isNativePlatform()) {
    try {
      const { Contacts } = await import('@capacitor-community/contacts');
      const perm = await Contacts.requestPermissions();
      if (perm.contacts !== 'granted') {
        return [];
      }
      const result = await Contacts.getContacts({
        projection: {
          name: false,
          phones: true,
          emails: false
        }
      });
      const numbers = new Set<string>();
      for (const contact of result.contacts || []) {
        for (const p of contact.phones || []) {
          const val = String(p.number || '').trim();
          if (val) numbers.add(val);
        }
      }
      return Array.from(numbers);
    } catch {
      return [];
    }
  }

  // Web Contact Picker API fallback (supported on Chrome Android)
  if (typeof navigator !== 'undefined' && (navigator as any).contacts?.select) {
    try {
      const picked = await (navigator as any).contacts.select(['tel'], { multiple: true });
      const numbers = picked
        .flatMap((c: { tel?: string[] }) => c.tel || [])
        .map((n: string) => String(n || '').trim())
        .filter(Boolean);
      return Array.from(new Set(numbers));
    } catch {
      return [];
    }
  }

  return [];
}

export async function getCurrentLocationSafe(timeoutMs = 10000): Promise<SafeLocationResult | null> {
  if (Capacitor.isNativePlatform()) {
    try {
      const { Geolocation } = await import('@capacitor/geolocation');
      const perms = await Geolocation.requestPermissions();
      if (perms.location !== 'granted' && perms.coarseLocation !== 'granted') {
        return null;
      }
      const pos = await Geolocation.getCurrentPosition({
        enableHighAccuracy: false,
        timeout: timeoutMs,
        maximumAge: 60_000
      });
      return {
        latitude: pos.coords.latitude,
        longitude: pos.coords.longitude,
        accuracy: pos.coords.accuracy
      };
    } catch {
      return null;
    }
  }

  if (typeof navigator === 'undefined' || !navigator.geolocation) {
    return null;
  }

  return new Promise<SafeLocationResult | null>((resolve) => {
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        resolve({
          latitude: pos.coords.latitude,
          longitude: pos.coords.longitude,
          accuracy: pos.coords.accuracy
        });
      },
      () => resolve(null),
      { enableHighAccuracy: false, timeout: timeoutMs, maximumAge: 60_000 }
    );
  });
}

export async function shareContentSafe(params: {
  title?: string;
  text?: string;
  url?: string;
  dialogTitle?: string;
}): Promise<SafeShareResult> {
  if (Capacitor.isNativePlatform()) {
    try {
      const { Share } = await import('@capacitor/share');
      const can = await Share.canShare();
      if (can.value) {
        await Share.share({
          title: params.title,
          text: params.text,
          url: params.url,
          dialogTitle: params.dialogTitle || params.title || 'Share'
        });
        return { shared: true, method: 'capacitor' };
      }
    } catch {
      // User dismissed or plugin unavailable; fall through
    }
  }

  if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
    try {
      await navigator.share({
        title: params.title,
        text: params.text,
        url: params.url
      });
      return { shared: true, method: 'web_share' };
    } catch {
      // Fall through to clipboard
    }
  }

  const fallbackText = params.url || params.text || params.title || '';
  if (fallbackText && typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(fallbackText);
      return { shared: true, method: 'clipboard' };
    } catch {
      return { shared: false, method: 'none' };
    }
  }

  return { shared: false, method: 'none' };
}
