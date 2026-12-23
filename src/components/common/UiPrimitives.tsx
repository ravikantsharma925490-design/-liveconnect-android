import React from 'react';
import { BadgeCheck, CheckCircle2, AlertCircle, Info, X } from 'lucide-react';

const FLAG_BY_CODE: Record<string, string> = {
  en: '🇺🇸',
  'en-GB': '🇬🇧',
  hi: '🇮🇳',
  bn: '🇮🇳',
  te: '🇮🇳',
  mr: '🇮🇳',
  ta: '🇮🇳',
  ur: '🇵🇰',
  gu: '🇮🇳',
  kn: '🇮🇳',
  ml: '🇮🇳',
  pa: '🇮🇳',
  or: '🇮🇳',
  as: '🇮🇳',
  ne: '🇳🇵',
  si: '🇱🇰',
  sd: '🇵🇰',
  'zh-CN': '🇨🇳',
  'zh-TW': '🇹🇼',
  ja: '🇯🇵',
  ko: '🇰🇷',
  vi: '🇻🇳',
  th: '🇹🇭',
  id: '🇮🇩',
  ms: '🇲🇾',
  tl: '🇵🇭',
  my: '🇲🇲',
  km: '🇰🇭',
  lo: '🇱🇦',
  es: '🇪🇸',
  fr: '🇫🇷',
  de: '🇩🇪',
  it: '🇮🇹',
  pt: '🇵🇹',
  'pt-BR': '🇧🇷',
  nl: '🇳🇱',
  sv: '🇸🇪',
  da: '🇩🇰',
  no: '🇳🇴',
  fi: '🇫🇮',
  el: '🇬🇷',
  ru: '🇷🇺',
  uk: '🇺🇦',
  pl: '🇵🇱',
  cs: '🇨🇿',
  ro: '🇷🇴',
  hu: '🇭🇺',
  bg: '🇧🇬',
  hr: '🇭🇷',
  sr: '🇷🇸',
  ar: '🇸🇦',
  fa: '🇮🇷',
  tr: '🇹🇷',
  he: '🇮🇱',
  sw: '🇰🇪',
  am: '🇪🇹'
};

export function getLanguageFlag(code: string): string {
  return FLAG_BY_CODE[code] || FLAG_BY_CODE[code.split('-')[0]] || '🌐';
}

export function UserAvatar({
  src,
  name,
  size = 'md',
  online,
  className = ''
}: {
  src?: string | null;
  name?: string | null;
  size?: 'xs' | 'sm' | 'md' | 'lg' | 'xl';
  online?: boolean;
  className?: string;
}) {
  const dims =
    size === 'xs'
      ? 'h-7 w-7 text-[10px]'
      : size === 'sm'
        ? 'h-9 w-9 text-xs'
        : size === 'lg'
          ? 'h-14 w-14 text-base'
          : size === 'xl'
            ? 'h-20 w-20 text-2xl'
            : 'h-11 w-11 text-sm';
  const dotDims =
    size === 'xs' || size === 'sm'
      ? 'h-2.5 w-2.5 border'
      : size === 'xl'
        ? 'h-4 w-4 border-2'
        : 'h-3 w-3 border-2';
  const initials = (name || 'U').trim().slice(0, 2).toUpperCase();

  return (
    <div className={`relative shrink-0 ${className}`}>
      {src ? (
        <img
          src={src}
          alt={name || 'User avatar'}
          className={`${dims} rounded-full object-cover ring-1 ring-neutral-200 dark:ring-neutral-800`}
        />
      ) : (
        <div
          className={`${dims} flex items-center justify-center rounded-full bg-gradient-to-br from-blue-600 to-indigo-600 font-bold text-white shadow-sm shadow-blue-500/20`}
        >
          {initials}
        </div>
      )}
      {online && (
        <span
          className={`absolute bottom-0 right-0 rounded-full border-white bg-emerald-500 dark:border-neutral-900 ${dotDims}`}
        />
      )}
    </div>
  );
}

export function VerifiedBadge({ size = 15, className = '' }: { size?: number; className?: string }) {
  return (
    <span title="Verified account" className={`inline-flex shrink-0 items-center ${className}`}>
      <BadgeCheck size={size} className="fill-blue-600 text-white dark:fill-blue-500" />
    </span>
  );
}

export function ToggleSwitch({
  checked,
  onChange,
  label,
  disabled
}: {
  checked: boolean;
  onChange: (next: boolean) => void;
  label?: string;
  disabled?: boolean;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label || 'Toggle switch'}
      disabled={disabled}
      onClick={() => onChange(!checked)}
      className={`relative inline-flex h-6 w-11 shrink-0 cursor-pointer items-center rounded-full transition-colors focus:outline-none focus:ring-2 focus:ring-blue-500/40 disabled:cursor-not-allowed disabled:opacity-50 ${
        checked ? 'bg-blue-600' : 'bg-neutral-300 dark:bg-neutral-700'
      }`}
    >
      <span
        className={`inline-block h-4.5 w-4.5 transform rounded-full bg-white shadow transition-transform ${
          checked ? 'translate-x-[22px]' : 'translate-x-1'
        }`}
      />
    </button>
  );
}

export interface ToastMessage {
  id: number;
  message: string;
  type?: 'success' | 'error' | 'info';
}

export function Toast({ toast, onDismiss }: { toast: ToastMessage | null; onDismiss: () => void }) {
  if (!toast) return null;
  const Icon = toast.type === 'error' ? AlertCircle : toast.type === 'info' ? Info : CheckCircle2;
  const tone =
    toast.type === 'error'
      ? 'border-red-200 bg-red-50 text-red-700 dark:border-red-900/60 dark:bg-red-950/90 dark:text-red-200'
      : toast.type === 'info'
        ? 'border-blue-200 bg-blue-50 text-blue-700 dark:border-blue-900/60 dark:bg-blue-950/90 dark:text-blue-200'
        : 'border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-900/60 dark:bg-emerald-950/90 dark:text-emerald-200';

  return (
    <div className="pointer-events-none fixed bottom-20 left-1/2 z-[80] w-full max-w-sm -translate-x-1/2 px-4 md:bottom-6">
      <div
        className={`pointer-events-auto flex items-center gap-2.5 rounded-2xl border px-4 py-3 text-xs font-semibold shadow-xl backdrop-blur ${tone}`}
      >
        <Icon size={16} className="shrink-0" />
        <span className="flex-1">{toast.message}</span>
        <button type="button" onClick={onDismiss} aria-label="Dismiss toast" className="opacity-70 hover:opacity-100">
          <X size={14} />
        </button>
      </div>
    </div>
  );
}
