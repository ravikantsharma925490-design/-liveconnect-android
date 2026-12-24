import { apiUrl } from './apiConfig';
import { firebaseAuth } from './firebase';
import type { AdminRole, AuthUser, Profile } from './types';

const TOKEN_STORAGE_KEY = 'liveconnect_session_token';
const ADMIN_PIN_STORAGE_KEY = 'liveconnect_admin_pin_token';
const AUTH_SNAPSHOT_STORAGE_KEY = 'liveconnect_auth_snapshot_v1';

export interface CachedAuthSnapshot {
  user: AuthUser;
  profile: Profile | null;
  adminRole: AdminRole;
  needsOnboarding: boolean;
  savedAt: string;
}

export class ApiError extends Error {
  status: number;
  code?: string;
  forceLogout: boolean;
  isNetworkError: boolean;

  constructor(
    message: string,
    opts: { status?: number; code?: string; forceLogout?: boolean; isNetworkError?: boolean } = {}
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = opts.status ?? 0;
    this.code = opts.code;
    this.forceLogout = Boolean(opts.forceLogout);
    this.isNetworkError = Boolean(opts.isNetworkError);
  }
}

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

export function getCachedAuthSnapshot(): CachedAuthSnapshot | null {
  try {
    const raw = localStorage.getItem(AUTH_SNAPSHOT_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as CachedAuthSnapshot;
    if (!parsed?.user?.id) return null;
    return parsed;
  } catch {
    return null;
  }
}

export function setCachedAuthSnapshot(snapshot: Omit<CachedAuthSnapshot, 'savedAt'> | null) {
  try {
    if (!snapshot) {
      localStorage.removeItem(AUTH_SNAPSHOT_STORAGE_KEY);
      return;
    }
    const payload: CachedAuthSnapshot = {
      ...snapshot,
      savedAt: new Date().toISOString()
    };
    localStorage.setItem(AUTH_SNAPSHOT_STORAGE_KEY, JSON.stringify(payload));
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

  let res: Response;
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), 25_000);
  try {
    res = await fetch(apiUrl(path), {
      method: options.method || 'GET',
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controller.signal
    });
  } catch (err) {
    const isAbort = err instanceof DOMException && err.name === 'AbortError';
    throw new ApiError(
      isAbort
        ? 'Server is waking up. Please wait a moment while LiveConnect reconnects.'
        : err instanceof Error
          ? err.message
          : 'Network error. Please wait while server reconnects.',
      { status: 0, isNetworkError: true }
    );
  } finally {
    clearTimeout(timeoutId);
  }

  // Silently persist refreshed/renewed lcs1. session tokens issued across Render deploys/rotations
  const renewedToken =
    res.headers.get('X-Refreshed-Session-Token') || res.headers.get('X-Session-Renewed');
  if (renewedToken && renewedToken.startsWith('lcs1.')) {
    setStoredToken(renewedToken);
  }

  const data = (await res.json().catch(() => ({}))) as T & {
    error?: string;
    code?: string;
    forceLogout?: boolean;
  };
  if (!res.ok && res.status !== 202) {
    if (data?.code === 'liveconnect_admin_pin_expired' && typeof window !== 'undefined') {
      setAdminPinToken(null);
      window.dispatchEvent(new CustomEvent('liveconnect_admin_pin_expired'));
    }
    const isForced = data?.code === 'FORCE_LOGOUT' || Boolean(data?.forceLogout);
    if (isForced && typeof window !== 'undefined') {
      setStoredToken(null);
      setCachedAuthSnapshot(null);
      setAdminPinToken(null);
      window.dispatchEvent(new CustomEvent('liveconnect_force_logout'));
    }
    throw new ApiError(data?.error || `Request failed (${res.status})`, {
      status: res.status,
      code: data?.code,
      forceLogout: isForced,
      isNetworkError:
        res.status === 0 ||
        res.status === 408 ||
        res.status === 429 ||
        res.status === 502 ||
        res.status === 503 ||
        res.status === 504 ||
        res.status >= 500
    });
  }
  return data;
}
