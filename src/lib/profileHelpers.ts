import { apiRequest } from './api';
import { CLIENT_MEDIA_LIMITS, uploadMediaFile } from './mediaUpload';

export interface PhoneCountry {
  name: string;
  iso: string;
  flag: string;
  dial: string;
}

export const GENDER_OPTIONS: Array<{ value: string; label: string; emoji: string }> = [
  { value: 'Male', label: 'Male', emoji: '👨' },
  { value: 'Female', label: 'Female', emoji: '👩' },
  { value: 'Non-Binary', label: 'Non-Binary', emoji: '🧑' },
  { value: 'Other', label: 'Other', emoji: '✨' },
  { value: 'Prefer not to say', label: 'Prefer not to say', emoji: '🔒' }
];

export const PHONE_COUNTRIES: PhoneCountry[] = [
  { name: 'India', iso: 'IN', flag: '🇮🇳', dial: '+91' },
  { name: 'United States', iso: 'US', flag: '🇺🇸', dial: '+1' },
  { name: 'United Kingdom', iso: 'GB', flag: '🇬🇧', dial: '+44' },
  { name: 'Canada', iso: 'CA', flag: '🇨🇦', dial: '+1' },
  { name: 'Australia', iso: 'AU', flag: '🇦🇺', dial: '+61' },
  { name: 'United Arab Emirates', iso: 'AE', flag: '🇦🇪', dial: '+971' },
  { name: 'Saudi Arabia', iso: 'SA', flag: '🇸🇦', dial: '+966' },
  { name: 'Singapore', iso: 'SG', flag: '🇸🇬', dial: '+65' },
  { name: 'Malaysia', iso: 'MY', flag: '🇲🇾', dial: '+60' },
  { name: 'Indonesia', iso: 'ID', flag: '🇮🇩', dial: '+62' },
  { name: 'Philippines', iso: 'PH', flag: '🇵🇭', dial: '+63' },
  { name: 'Pakistan', iso: 'PK', flag: '🇵🇰', dial: '+92' },
  { name: 'Bangladesh', iso: 'BD', flag: '🇧🇩', dial: '+880' },
  { name: 'Nepal', iso: 'NP', flag: '🇳🇵', dial: '+977' },
  { name: 'Sri Lanka', iso: 'LK', flag: '🇱🇰', dial: '+94' },
  { name: 'Germany', iso: 'DE', flag: '🇩🇪', dial: '+49' },
  { name: 'France', iso: 'FR', flag: '🇫🇷', dial: '+33' },
  { name: 'Spain', iso: 'ES', flag: '🇪🇸', dial: '+34' },
  { name: 'Italy', iso: 'IT', flag: '🇮🇹', dial: '+39' },
  { name: 'Netherlands', iso: 'NL', flag: '🇳🇱', dial: '+31' },
  { name: 'Switzerland', iso: 'CH', flag: '🇨🇭', dial: '+41' },
  { name: 'Sweden', iso: 'SE', flag: '🇸🇪', dial: '+46' },
  { name: 'Norway', iso: 'NO', flag: '🇳🇴', dial: '+47' },
  { name: 'Denmark', iso: 'DK', flag: '🇩🇰', dial: '+45' },
  { name: 'Poland', iso: 'PL', flag: '🇵🇱', dial: '+48' },
  { name: 'Portugal', iso: 'PT', flag: '🇵🇹', dial: '+351' },
  { name: 'Ireland', iso: 'IE', flag: '🇮🇪', dial: '+353' },
  { name: 'Russia', iso: 'RU', flag: '🇷🇺', dial: '+7' },
  { name: 'Ukraine', iso: 'UA', flag: '🇺🇦', dial: '+380' },
  { name: 'Turkey', iso: 'TR', flag: '🇹🇷', dial: '+90' },
  { name: 'Egypt', iso: 'EG', flag: '🇪🇬', dial: '+20' },
  { name: 'Nigeria', iso: 'NG', flag: '🇳🇬', dial: '+234' },
  { name: 'South Africa', iso: 'ZA', flag: '🇿🇦', dial: '+27' },
  { name: 'Kenya', iso: 'KE', flag: '🇰🇪', dial: '+254' },
  { name: 'Brazil', iso: 'BR', flag: '🇧🇷', dial: '+55' },
  { name: 'Mexico', iso: 'MX', flag: '🇲🇽', dial: '+52' },
  { name: 'Argentina', iso: 'AR', flag: '🇦🇷', dial: '+54' },
  { name: 'Colombia', iso: 'CO', flag: '🇨🇴', dial: '+57' },
  { name: 'Chile', iso: 'CL', flag: '🇨🇱', dial: '+56' },
  { name: 'Japan', iso: 'JP', flag: '🇯🇵', dial: '+81' },
  { name: 'South Korea', iso: 'KR', flag: '🇰🇷', dial: '+82' },
  { name: 'China', iso: 'CN', flag: '🇨🇳', dial: '+86' },
  { name: 'Thailand', iso: 'TH', flag: '🇹🇭', dial: '+66' },
  { name: 'Vietnam', iso: 'VN', flag: '🇻🇳', dial: '+84' },
  { name: 'New Zealand', iso: 'NZ', flag: '🇳🇿', dial: '+64' },
  { name: 'Qatar', iso: 'QA', flag: '🇶🇦', dial: '+974' },
  { name: 'Kuwait', iso: 'KW', flag: '🇰🇼', dial: '+965' },
  { name: 'Oman', iso: 'OM', flag: '🇴🇲', dial: '+968' },
  { name: 'Israel', iso: 'IL', flag: '🇮🇱', dial: '+972' },
  { name: 'Morocco', iso: 'MA', flag: '🇲🇦', dial: '+212' }
];

export const WORLD_COUNTRIES: string[] = Array.from(
  new Set([
    'India',
    ...PHONE_COUNTRIES.map((c) => c.name),
    'Austria',
    'Belgium',
    'Bulgaria',
    'Croatia',
    'Czech Republic',
    'Finland',
    'Ghana',
    'Greece',
    'Hungary',
    'Jordan',
    'Kazakhstan',
    'Lebanon',
    'Myanmar',
    'Peru',
    'Romania',
    'Serbia',
    'Slovakia',
    'Taiwan',
    'Tanzania',
    'Uganda',
    'Uzbekistan',
    'Other'
  ])
);

export function splitE164PhoneNumber(rawPhone?: string | null): { dialCode: string; localNumber: string } {
  const cleaned = String(rawPhone || '').replace(/\s+/g, '').trim();
  if (!cleaned) return { dialCode: '+91', localNumber: '' };
  if (!cleaned.startsWith('+')) {
    return { dialCode: '+91', localNumber: cleaned.replace(/\D/g, '') };
  }
  const sorted = [...PHONE_COUNTRIES].sort((a, b) => b.dial.length - a.dial.length);
  for (const c of sorted) {
    if (cleaned.startsWith(c.dial)) {
      return {
        dialCode: c.dial,
        localNumber: cleaned.slice(c.dial.length).replace(/\D/g, '')
      };
    }
  }
  return { dialCode: '+91', localNumber: cleaned.replace(/^\+\d{1,3}/, '').replace(/\D/g, '') };
}

export function deriveInitialUsername(email?: string | null, name?: string | null): string {
  const source = (email ? email.split('@')[0] : '') || name || 'user';
  const clean = source
    .toLowerCase()
    .replace(/[^a-z0-9_]/g, '')
    .slice(0, 24);
  return clean.length >= 3 ? clean : `${clean || 'user'}_lc`;
}

export async function compressProfileImageIfNeeded(file: File): Promise<File> {
  const maxBytes = CLIENT_MEDIA_LIMITS.profile.maxBytes; // 1 MB
  if (!file.type.startsWith('image/')) {
    throw new Error('Please choose a valid image file (JPG, PNG, or WebP).');
  }
  if (file.size <= maxBytes && file.size > 0) {
    return file;
  }
  const bitmap = await createImageBitmap(file);
  const maxDim = 960;
  let targetW = bitmap.width;
  let targetH = bitmap.height;
  if (Math.max(targetW, targetH) > maxDim) {
    const scale = maxDim / Math.max(targetW, targetH);
    targetW = Math.max(1, Math.round(targetW * scale));
    targetH = Math.max(1, Math.round(targetH * scale));
  }

  const canvas = document.createElement('canvas');
  canvas.width = targetW;
  canvas.height = targetH;
  const ctx = canvas.getContext('2d');
  if (!ctx) {
    bitmap.close();
    throw new Error('Unable to compress image on this device.');
  }
  ctx.drawImage(bitmap, 0, 0, targetW, targetH);
  bitmap.close();

  const qualities = [0.85, 0.72, 0.6, 0.48, 0.36];
  for (const q of qualities) {
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', q));
    if (blob && blob.size <= maxBytes) {
      return new File([blob], file.name.replace(/\.[^.]+$/, '') + '.jpg', { type: 'image/jpeg' });
    }
  }
  throw new Error('Profile photo is too large even after compression. Please pick an image under 1 MB.');
}

export function preloadImage(url: string): Promise<void> {
  return new Promise((resolve) => {
    if (!url) {
      resolve();
      return;
    }
    const img = new Image();
    img.onload = () => resolve();
    img.onerror = () => resolve();
    img.src = url;
  });
}

let cachedBannedWords: Array<{ word_lower: string; match_mode: string }> | null = null;
let cachedBannedAt = 0;

export async function validateTextAgainstBannedWords(
  text: string,
  fieldLabel = 'Text'
): Promise<{ valid: boolean; error?: string }> {
  const input = String(text || '').toLowerCase();
  if (!input.trim()) return { valid: true };
  try {
    if (!cachedBannedWords || Date.now() - cachedBannedAt > 5 * 60 * 1000) {
      const res = await apiRequest<{ words: Array<{ word_lower: string; match_mode: string }> }>(
        '/api/moderation/banned-words'
      );
      cachedBannedWords = res.words || [];
      cachedBannedAt = Date.now();
    }
  } catch {
    return { valid: true };
  }

  for (const row of cachedBannedWords || []) {
    const w = String(row.word_lower || '').trim();
    if (!w) continue;
    if (row.match_mode === 'exact') {
      const tokens = input.split(/[^a-z0-9_]+/).filter(Boolean);
      if (tokens.includes(w)) {
        return { valid: false, error: `${fieldLabel} contains restricted language. Please revise it.` };
      }
    } else if (input.includes(w)) {
      return { valid: false, error: `${fieldLabel} contains restricted language. Please revise it.` };
    }
  }
  return { valid: true };
}

export async function checkUsernameAvailability(
  username: string,
  ignoreUserId?: string
): Promise<{ available: boolean; username?: string; reason?: string; suggestion?: string }> {
  const clean = username.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30);
  if (clean.length < 3) {
    return { available: false, reason: 'Username must be at least 3 characters (a-z, 0-9, _)' };
  }
  return apiRequest('/api/auth/check-username', {
    method: 'POST',
    body: { username: clean, ...(ignoreUserId ? { ignoreUserId } : {}) }
  });
}

export async function replaceProfilePictureInCloudinary(
  file: File,
  oldPublicId?: string | null
): Promise<{ url: string; cloudinaryPublicId?: string }> {
  const compressed = await compressProfileImageIfNeeded(file);
  const uploaded = await uploadMediaFile({
    file: compressed,
    fileName: compressed.name,
    category: 'profile'
  });
  if (oldPublicId && oldPublicId !== uploaded.cloudinaryPublicId) {
    void removeProfilePictureFromCloudinary(oldPublicId).catch(() => {});
  }
  return {
    url: uploaded.url,
    cloudinaryPublicId: uploaded.cloudinaryPublicId
  };
}

export async function removeProfilePictureFromCloudinary(publicId?: string | null): Promise<void> {
  if (!publicId) return;
  await apiRequest('/api/media/delete', {
    method: 'POST',
    body: { cloudinaryPublicId: publicId, resourceType: 'image' }
  }).catch(() => {});
}

export function getGenderEmoji(gender?: string | null): string {
  const g = String(gender || '').toLowerCase();
  const found = GENDER_OPTIONS.find((opt) => opt.value.toLowerCase() === g);
  return found?.emoji || '🔒';
}

export function getGenderDisplay(gender?: string | null): string {
  const g = String(gender || '').trim();
  if (!g) return 'Prefer not to say';
  const found = GENDER_OPTIONS.find((opt) => opt.value.toLowerCase() === g.toLowerCase());
  return found ? `${found.emoji} ${found.label}` : g;
}
