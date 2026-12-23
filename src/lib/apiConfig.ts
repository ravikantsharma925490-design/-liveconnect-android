import { Capacitor } from '@capacitor/core';

const DEFAULT_API_BASE_URL = 'https://liveconnect-android.onrender.com';

function isUsableRemoteUrl(url: string): boolean {
  const lower = url.toLowerCase();
  return (
    (lower.startsWith('https://') || lower.startsWith('http://')) &&
    !lower.includes('localhost') &&
    !lower.includes('127.0.0.1') &&
    !lower.includes('10.0.2.2')
  );
}

export function isNativeAndroid(): boolean {
  try {
    return Capacitor.isNativePlatform();
  } catch {
    return false;
  }
}

export function getNativeApiBaseUrl(): string {
  const configured = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/+$/, '');
  if (configured && isUsableRemoteUrl(configured)) {
    return configured;
  }
  return DEFAULT_API_BASE_URL;
}

export function getApiBaseUrl(): string {
  const configured = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/+$/, '');
  if (isNativeAndroid()) {
    return getNativeApiBaseUrl();
  }
  if (typeof window !== 'undefined' && window.location?.origin) {
    return configured || window.location.origin;
  }
  return getNativeApiBaseUrl();
}

export function apiUrl(path: string): string {
  const cleanPath = path.startsWith('/') ? path : `/${path}`;
  return `${getApiBaseUrl()}${cleanPath}`;
}

export function externalWebUrl(path: string): string {
  const cleanPath = path.startsWith('/') ? path : `/${path}`;
  return `${getNativeApiBaseUrl()}${cleanPath}`;
}
