import { apiUrl } from './apiConfig';
import { firebaseAuth } from './firebase';

const TOKEN_STORAGE_KEY = 'liveconnect_session_token';
const ADMIN_PIN_STORAGE_KEY = 'liveconnect_admin_pin_token';

export function getStoredToken(): string {
  try {
    return localStorage.getItem(TOKEN_STORAGE_KEY) || '';
  } catch {
    return '';
  }
}

export function setStoredToken(token: string | null) {
  try {
    if (token) {
      localStorage.setItem(TOKEN_STORAGE_KEY, token);
    } else {
      localStorage.removeItem(TOKEN_STORAGE_KEY);
    }
  } catch {}
}

export function getAdminPinToken(): string {
  try {
    return sessionStorage.getItem(ADMIN_PIN_STORAGE_KEY) || '';
  } catch {
    return '';
  }
}

export function setAdminPinToken(token: string | null) {
  try {
    if (token) {
      sessionStorage.setItem(ADMIN_PIN_STORAGE_KEY, token);
    } else {
      sessionStorage.removeItem(ADMIN_PIN_STORAGE_KEY);
    }
  } catch {}
}

export async function apiRequest<T = Record<string, any>>(
  path: string,
  options: {
    method?: string;
    body?: unknown;
    includeAdminPin?: boolean;
  } = {}
): Promise<T> {
  const token = getStoredToken();
  const headers: Record<string, string> = {
    'Content-Type': 'application/json'
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (options.includeAdminPin) {
    const pinTok = getAdminPinToken();
    if (pinTok) headers['X-Admin-Pin-Token'] = pinTok;
  }
  try {
    const fbUser = firebaseAuth.currentUser;
    if (fbUser) {
      const idTok = await fbUser.getIdToken(false);
      if (idTok) headers['X-Firebase-Id-Token'] = idTok;
    }
  } catch {
    // Non-fatal if Firebase Auth token is unavailable
  }

  const res = await fetch(apiUrl(path), {
    method: options.method || 'GET',
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined
  });

  const data = (await res.json().catch(() => ({}))) as T & { error?: string; code?: string; forceLogout?: boolean };
  if (!res.ok && res.status !== 202) {
    if (data?.code === 'liveconnect_admin_pin_expired' && typeof window !== 'undefined') {
      setAdminPinToken(null);
      window.dispatchEvent(new CustomEvent('liveconnect_admin_pin_expired'));
    }
    if ((data?.code === 'FORCE_LOGOUT' || data?.forceLogout) && typeof window !== 'undefined') {
      setStoredToken(null);
      setAdminPinToken(null);
      window.dispatchEvent(new CustomEvent('liveconnect_force_logout'));
    }
    throw new Error(data?.error || `Request failed (${res.status})`);
  }
  return data;
}
