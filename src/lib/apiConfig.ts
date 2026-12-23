import { Capacitor } from '@capacitor/core';

const DEFAULT_API_BASE_URL = 'https://live-connect-qh01.onrender.com';

export function isNativeAndroid(): boolean {
  try {
    return Capacitor.isNativePlatform();
  } catch {
    return false;
  }
}

export function getApiBaseUrl(): string {
  const configured = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/+$/, '');
  if (isNativeAndroid()) {
    return configured || DEFAULT_API_BASE_URL;
  }
  if (typeof window !== 'undefined' && window.location?.origin) {
    return configured || window.location.origin;
  }
  return configured || DEFAULT_API_BASE_URL;
}

export function apiUrl(path: string): string {
  const cleanPath = path.startsWith('/') ? path : `/${path}`;
  return `${getApiBaseUrl()}${cleanPath}`;
}

export function externalWebUrl(path: string): string {
  const cleanPath = path.startsWith('/') ? path : `/${path}`;
  const base = (import.meta.env.VITE_API_BASE_URL || DEFAULT_API_BASE_URL).trim().replace(/\/+$/, '');
  return `${base}${cleanPath}`;
}
