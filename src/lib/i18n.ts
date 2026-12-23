export interface LanguageEntry {
  code: string;
  name: string;
  nativeName: string;
  region: string;
  isRtl?: boolean;
}

export const RTL_CODES = new Set(['ar', 'ur', 'he', 'fa', 'ps', 'sd', 'ug', 'yi']);

export const LANGUAGE_REGIONS = [
  'South Asia',
  'East Asia',
  'West Europe',
  'East Europe',
  'Central Asia & MENA',
  'Africa'
] as const;

export const ALL_LANGUAGES: LanguageEntry[] = [
  // South Asia
  { code: 'hi', name: 'Hindi', nativeName: 'हिन्दी', region: 'South Asia' },
  { code: 'en', name: 'English', nativeName: 'English', region: 'South Asia' },
  { code: 'bn', name: 'Bengali', nativeName: 'বাংলা', region: 'South Asia' },
  { code: 'te', name: 'Telugu', nativeName: 'తెలుగు', region: 'South Asia' },
  { code: 'mr', name: 'Marathi', nativeName: 'मराठी', region: 'South Asia' },
  { code: 'ta', name: 'Tamil', nativeName: 'தமிழ்', region: 'South Asia' },
  { code: 'ur', name: 'Urdu', nativeName: 'اردو', region: 'South Asia', isRtl: true },
  { code: 'gu', name: 'Gujarati', nativeName: 'ગુજરાતી', region: 'South Asia' },
  { code: 'kn', name: 'Kannada', nativeName: 'ಕನ್ನಡ', region: 'South Asia' },
  { code: 'ml', name: 'Malayalam', nativeName: 'മലയാളം', region: 'South Asia' },
  { code: 'pa', name: 'Punjabi', nativeName: 'ਪੰਜਾਬੀ', region: 'South Asia' },
  { code: 'or', name: 'Odia', nativeName: 'ଓଡ଼ିଆ', region: 'South Asia' },
  { code: 'as', name: 'Assamese', nativeName: 'অসমীয়া', region: 'South Asia' },
  { code: 'ne', name: 'Nepali', nativeName: 'नेपाली', region: 'South Asia' },
  { code: 'si', name: 'Sinhala', nativeName: 'සිංහල', region: 'South Asia' },
  { code: 'sd', name: 'Sindhi', nativeName: 'سنڌي', region: 'South Asia', isRtl: true },

  // East Asia & SE Asia
  { code: 'zh-CN', name: 'Chinese (Simplified)', nativeName: '简体中文', region: 'East Asia' },
  { code: 'zh-TW', name: 'Chinese (Traditional)', nativeName: '繁體中文', region: 'East Asia' },
  { code: 'ja', name: 'Japanese', nativeName: '日本語', region: 'East Asia' },
  { code: 'ko', name: 'Korean', nativeName: '한국어', region: 'East Asia' },
  { code: 'vi', name: 'Vietnamese', nativeName: 'Tiếng Việt', region: 'East Asia' },
  { code: 'th', name: 'Thai', nativeName: 'ไทย', region: 'East Asia' },
  { code: 'id', name: 'Indonesian', nativeName: 'Bahasa Indonesia', region: 'East Asia' },
  { code: 'ms', name: 'Malay', nativeName: 'Bahasa Melayu', region: 'East Asia' },
  { code: 'tl', name: 'Filipino (Tagalog)', nativeName: 'Filipino', region: 'East Asia' },
  { code: 'my', name: 'Burmese', nativeName: 'မြန်မာ', region: 'East Asia' },
  { code: 'km', name: 'Khmer', nativeName: 'ខ្មែរ', region: 'East Asia' },
  { code: 'lo', name: 'Lao', nativeName: 'ລາວ', region: 'East Asia' },

  // West Europe
  { code: 'es', name: 'Spanish', nativeName: 'Español', region: 'West Europe' },
  { code: 'fr', name: 'French', nativeName: 'Français', region: 'West Europe' },
  { code: 'de', name: 'German', nativeName: 'Deutsch', region: 'West Europe' },
  { code: 'it', name: 'Italian', nativeName: 'Italiano', region: 'West Europe' },
  { code: 'pt', name: 'Portuguese', nativeName: 'Português', region: 'West Europe' },
  { code: 'pt-BR', name: 'Portuguese (Brazil)', nativeName: 'Português (Brasil)', region: 'West Europe' },
  { code: 'nl', name: 'Dutch', nativeName: 'Nederlands', region: 'West Europe' },
  { code: 'sv', name: 'Swedish', nativeName: 'Svenska', region: 'West Europe' },
  { code: 'da', name: 'Danish', nativeName: 'Dansk', region: 'West Europe' },
  { code: 'no', name: 'Norwegian', nativeName: 'Norsk', region: 'West Europe' },
  { code: 'fi', name: 'Finnish', nativeName: 'Suomi', region: 'West Europe' },
  { code: 'el', name: 'Greek', nativeName: 'Ελληνικά', region: 'West Europe' },
  { code: 'en-GB', name: 'English (UK)', nativeName: 'English (UK)', region: 'West Europe' },

  // East Europe
  { code: 'ru', name: 'Russian', nativeName: 'Русский', region: 'East Europe' },
  { code: 'uk', name: 'Ukrainian', nativeName: 'Українська', region: 'East Europe' },
  { code: 'pl', name: 'Polish', nativeName: 'Polski', region: 'East Europe' },
  { code: 'cs', name: 'Czech', nativeName: 'Čeština', region: 'East Europe' },
  { code: 'ro', name: 'Romanian', nativeName: 'Română', region: 'East Europe' },
  { code: 'hu', name: 'Hungarian', nativeName: 'Magyar', region: 'East Europe' },
  { code: 'bg', name: 'Bulgarian', nativeName: 'Български', region: 'East Europe' },
  { code: 'hr', name: 'Croatian', nativeName: 'Hrvatski', region: 'East Europe' },
  { code: 'sr', name: 'Serbian', nativeName: 'Српски', region: 'East Europe' },

  // Central Asia & MENA
  { code: 'ar', name: 'Arabic', nativeName: 'العربية', region: 'Central Asia & MENA', isRtl: true },
  { code: 'he', name: 'Hebrew', nativeName: 'עברית', region: 'Central Asia & MENA', isRtl: true },
  { code: 'fa', name: 'Persian (Farsi)', nativeName: 'فارسی', region: 'Central Asia & MENA', isRtl: true },
  { code: 'tr', name: 'Turkish', nativeName: 'Türkçe', region: 'Central Asia & MENA' },
  { code: 'ps', name: 'Pashto', nativeName: 'پښتو', region: 'Central Asia & MENA', isRtl: true },
  { code: 'az', name: 'Azerbaijani', nativeName: 'Azərbaycanca', region: 'Central Asia & MENA' },
  { code: 'kk', name: 'Kazakh', nativeName: 'Қазақ тілі', region: 'Central Asia & MENA' },
  { code: 'uz', name: 'Uzbek', nativeName: 'Oʻzbek', region: 'Central Asia & MENA' },

  // Africa
  { code: 'sw', name: 'Swahili', nativeName: 'Kiswahili', region: 'Africa' },
  { code: 'ha', name: 'Hausa', nativeName: 'Hausa', region: 'Africa' },
  { code: 'yo', name: 'Yoruba', nativeName: 'Yorùbá', region: 'Africa' },
  { code: 'ig', name: 'Igbo', nativeName: 'Igbo', region: 'Africa' },
  { code: 'am', name: 'Amharic', nativeName: 'አማርኛ', region: 'Africa' },
  { code: 'zu', name: 'Zulu', nativeName: 'isiZulu', region: 'Africa' },
  { code: 'af', name: 'Afrikaans', nativeName: 'Afrikaans', region: 'Africa' }
];

export const COUNTRIES_WITH_DIAL: Array<{ name: string; dial: string }> = [
  { name: 'India', dial: '+91' },
  { name: 'United States', dial: '+1' },
  { name: 'United Kingdom', dial: '+44' },
  { name: 'Canada', dial: '+1' },
  { name: 'Australia', dial: '+61' },
  { name: 'Germany', dial: '+49' },
  { name: 'France', dial: '+33' },
  { name: 'Spain', dial: '+34' },
  { name: 'Brazil', dial: '+55' },
  { name: 'Japan', dial: '+81' },
  { name: 'South Korea', dial: '+82' },
  { name: 'Singapore', dial: '+65' },
  { name: 'United Arab Emirates', dial: '+971' },
  { name: 'Saudi Arabia', dial: '+966' },
  { name: 'Nigeria', dial: '+234' },
  { name: 'South Africa', dial: '+27' },
  { name: 'Indonesia', dial: '+62' },
  { name: 'Philippines', dial: '+63' },
  { name: 'Pakistan', dial: '+92' },
  { name: 'Bangladesh', dial: '+880' }
];

const TRANSLATIONS: Record<string, Record<string, string>> = {
  en: {
    'nav.chats': 'Chats',
    'nav.calls': 'Calls',
    'nav.families': 'Families',
    'nav.friends': 'Find Friends',
    'nav.notifications': 'Alerts',
    'nav.official': 'Official',
    'nav.help': 'Help Center',
    'nav.profile': 'Profile',
    'nav.settings': 'Settings',
    'nav.admin': 'Admin Panel',
    'chats.title': 'Messages',
    'chats.newGroup': 'Group',
    'settings.language': 'Language',
    'settings.theme': 'Theme Mode'
  },
  hi: {
    'nav.chats': 'चैट',
    'nav.calls': 'कॉल',
    'nav.families': 'फ़ैमिली',
    'nav.friends': 'दोस्त खोजें',
    'nav.notifications': 'अलर्ट',
    'nav.official': 'आधिकारिक',
    'nav.help': 'सहायता केंद्र',
    'nav.profile': 'प्रोफ़ाइल',
    'nav.settings': 'सेटिंग्स',
    'nav.admin': 'एडमिन पैनल',
    'chats.title': 'संदेश',
    'chats.newGroup': 'ग्रुप',
    'settings.language': 'भाषा',
    'settings.theme': 'थीम मोड'
  },
  es: {
    'nav.chats': 'Chats',
    'nav.calls': 'Llamadas',
    'nav.families': 'Familias',
    'nav.friends': 'Buscar Amigos',
    'nav.notifications': 'Alertas',
    'nav.official': 'Oficial',
    'nav.help': 'Centro de Ayuda',
    'nav.profile': 'Perfil',
    'nav.settings': 'Ajustes',
    'nav.admin': 'Panel Admin',
    'chats.title': 'Mensajes',
    'chats.newGroup': 'Grupo',
    'settings.language': 'Idioma',
    'settings.theme': 'Tema'
  },
  ar: {
    'nav.chats': 'المحادثات',
    'nav.calls': 'المكالمات',
    'nav.families': 'العائلات',
    'nav.friends': 'البحث عن أصدقاء',
    'nav.notifications': 'التنبيهات',
    'nav.official': 'الرسمي',
    'nav.help': 'مركز المساعدة',
    'nav.profile': 'الملف الشخصي',
    'nav.settings': 'الإعدادات',
    'nav.admin': 'لوحة الإدارة',
    'chats.title': 'الرسائل',
    'chats.newGroup': 'مجموعة',
    'settings.language': 'اللغة',
    'settings.theme': 'المظهر'
  },
  fr: {
    'nav.chats': 'Messages',
    'nav.calls': 'Appels',
    'nav.families': 'Familles',
    'nav.friends': 'Amis',
    'nav.notifications': 'Alertes',
    'nav.official': 'Officiel',
    'nav.help': 'Aide',
    'nav.profile': 'Profil',
    'nav.settings': 'Paramètres',
    'nav.admin': 'Administration',
    'chats.title': 'Messages',
    'chats.newGroup': 'Groupe',
    'settings.language': 'Langue',
    'settings.theme': 'Thème'
  }
};

const LANG_KEY = 'liveconnect_language';

export function getSavedLanguageCode(): string {
  try {
    return localStorage.getItem(LANG_KEY) || 'en';
  } catch {
    return 'en';
  }
}

export function getLanguageEntry(code: string): LanguageEntry {
  return ALL_LANGUAGES.find((l) => l.code.toLowerCase() === code.toLowerCase()) || ALL_LANGUAGES.find((l) => l.code === 'en')!;
}

export function isRtlLanguage(code: string): boolean {
  const entry = getLanguageEntry(code);
  return Boolean(entry.isRtl || RTL_CODES.has(code.toLowerCase().split('-')[0]));
}

export function applyDocumentLanguage(code: string) {
  try {
    localStorage.setItem(LANG_KEY, code);
  } catch {}
  if (typeof document !== 'undefined') {
    document.documentElement.lang = code;
    document.documentElement.dir = isRtlLanguage(code) ? 'rtl' : 'ltr';
  }
}

export function translateUi(code: string, key: string, fallback: string): string {
  const base = code.split('-')[0];
  return TRANSLATIONS[code]?.[key] || TRANSLATIONS[base]?.[key] || TRANSLATIONS.en?.[key] || fallback;
}

export function useLanguage(overrideCode?: string) {
  const code = overrideCode || getSavedLanguageCode();
  const entry = getLanguageEntry(code);
  return {
    languageCode: entry.code,
    language: entry,
    t: (key: string, fallback: string) => translateUi(entry.code, key, fallback),
    setLanguage: (nextCode: string) => applyDocumentLanguage(nextCode)
  };
}
