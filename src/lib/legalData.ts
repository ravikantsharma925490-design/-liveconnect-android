export const LEGAL_META = {
  appName: 'LiveConnect',
  supportEmail: 'support@liveconnect.app',
  lastUpdated: 'December 2026',
  webBaseUrl: 'https://liveconnect-android.onrender.com'
};

export interface LegalSection {
  number: number;
  id: string;
  title: string;
  body: string;
  bullets?: string[];
  callout?: { tone: 'danger' | 'amber' | 'emerald' | 'blue'; title: string; text: string };
}

export const TERMS_SECTIONS: LegalSection[] = [
  { number: 1, id: 'intro', title: 'Introduction', body: 'These Terms of Use govern access to LiveConnect across Web and Android, including real-time direct messaging, P2P audio/video calls, and Family Groups.' },
  { number: 2, id: 'eligibility', title: 'Eligibility (18+ Only)', body: 'LiveConnect is strictly for adults aged 18 and older. Minors are prohibited from registering or using any communication feature.' },
  { number: 3, id: 'registration', title: 'Account Registration & Security', body: 'Registration requires an email verified via a 6-digit OTP (valid 10 minutes), a unique @username, private phone number, and 18+ confirmation. Supports Password, Google Sign-In, 2-Step TOTP, Backup Codes, and Passkeys.' },
  { number: 4, id: 'responsibilities', title: 'User Responsibilities', body: 'You are responsible for safeguarding your credentials, authenticator app, and active device sessions from Settings -> Account Security.' },
  { number: 5, id: 'acceptable-use', title: 'Acceptable Use', body: 'Automated scraping, bulk spam campaigns, reverse-engineering APIs, and rate-limit bypassing are strictly forbidden.' },
  { number: 6, id: 'messaging-rules', title: 'Messaging Rules', body: 'Mutual follow is required before sending 1-to-1 direct messages. Phishing, harassment, and banned abuse terms are actively filtered.' },
  { number: 7, id: 'audio-calls', title: 'Audio Calling Rules', body: '1-to-1 voice calls require mutual follows. Obtain participant consent before any external recording.' },
  { number: 8, id: 'video-calls', title: 'Video Calling Rules', body: 'Live video streams are encrypted via WebRTC DTLS/SRTP. Zero nudity, threats, or non-consensual screen capture.' },
  {
    number: 9,
    id: 'prohibited',
    title: 'Prohibited Content & Behavior',
    body: 'Zero tolerance applies to harassment, impersonation, scams/phishing, child safety violations, and system attacks.',
    callout: { tone: 'danger', title: 'Zero Tolerance Policy', text: 'Critical violations (scams, violence, child safety) trigger immediate account disabling and banned-identifier locks.' }
  },
  { number: 10, id: 'user-content', title: 'User Content & Profile Data', body: 'You retain ownership of messages and media you send, granting LiveConnect a limited license solely to deliver and moderate reported content.' },
  { number: 11, id: 'enforcement', title: 'Account Suspension & Appeals', body: 'Moderation escalates from warnings and temporary restrictions to suspension or permanent disablement. Eligible users can appeal decisions.' },
  { number: 12, id: 'ip', title: 'Intellectual Property', body: 'All LiveConnect trademarks, themes, custom sticker bubbles, and code belong exclusively to LiveConnect.' },
  { number: 13, id: 'third-party', title: 'Third-Party Infrastructure', body: 'Powered by Firebase Auth/Firestore, Render/Express/SQLite, Cloudinary media delivery, WebRTC P2P, and Google AdMob.' },
  { number: 14, id: 'advertising', title: 'Advertising', body: 'To keep core calling free, non-intrusive ads may appear only after a call ends—never inside chats, calls, login, or security views.' },
  { number: 15, id: 'availability', title: 'Service Availability', body: 'We may activate Maintenance Mode or update features at any time to protect platform integrity.' },
  {
    number: 16,
    id: 'disclaimers',
    title: 'Disclaimers & Emergency Notice',
    body: 'Provided "AS IS" without uninterrupted uptime warranties.',
    callout: { tone: 'amber', title: 'No Emergency Calling', text: 'LiveConnect does NOT support 911, 112, 999, or any emergency service calls.' }
  },
  { number: 17, id: 'liability', title: 'Limitation of Liability', body: 'LiveConnect is not liable for indirect or consequential damages to the fullest extent allowed by law.' },
  { number: 18, id: 'deletion', title: 'Account Deletion', body: 'Delete your account anytime via Settings -> Delete Account (type DELETE), the /delete-account portal, or Support Tickets.' },
  { number: 19, id: 'changes', title: 'Policy Updates', body: 'Material updates revise the Last Updated date and are announced in Official Chat.' },
  { number: 20, id: 'family-rules', title: 'Family Group Rules', body: 'Supports up to 5,000 members with Owner/Admin moderation, daily invite limits (10/batch, 50/day), automatic ownership transfer, and rejoin blocks for removed users.' },
  { number: 21, id: 'contact', title: 'Contact Us', body: 'Reach legal or safety teams at support@liveconnect.app.' }
];

export const PRIVACY_SECTIONS: LegalSection[] = [
  { number: 1, id: 'priv-intro', title: 'Introduction', body: 'LiveConnect builds privacy-by-default into profiles, messaging, calls, and Family Groups.' },
  { number: 2, id: 'priv-collect', title: 'Information We Collect', body: 'Account info (@username, display name, verified email, private HMAC-hashed phone, private 18+ age), messages, call metadata, and notifications.' },
  { number: 3, id: 'priv-use', title: 'How We Use Information', body: 'Account verification (6-digit OTPs & 2-Step TOTP), real-time delivery, mutual-follow checks, presence status, and safety moderation.' },
  {
    number: 4,
    id: 'priv-calls',
    title: 'Messages & Calls Security',
    body: 'All network connections use HTTPS/TLS.',
    callout: { tone: 'amber', title: 'P2P Call Privacy', text: 'Live WebRTC audio/video calls use DTLS/SRTP encryption and are NEVER recorded or stored on our servers.' }
  },
  { number: 5, id: 'priv-sensors', title: 'Camera & Microphone Permissions', body: 'Hardware sensors activate strictly during calls or voice notes with explicit browser/OS consent.' },
  { number: 6, id: 'priv-storage', title: 'Data Storage & Retention', body: 'Hosted on Google Cloud Firestore and encrypted SQLite stores. OTP hashes expire after 10 minutes.' },
  { number: 7, id: 'priv-sharing', title: 'Zero Data Selling', body: 'We NEVER sell personal data, chat history, ages, or phone numbers.' },
  { number: 8, id: 'priv-security', title: 'Technical Safeguards', body: 'Scrypt password hashing, HMAC-signed session tokens, Firestore RBAC rules, and 15-minute Admin PIN lockouts.' },
  { number: 9, id: 'priv-retention', title: 'Retention Timeline', body: 'Data persists while active and is wiped upon confirmed deletion except where required by safety/legal bans.' },
  { number: 10, id: 'priv-deletion', title: 'How to Delete Your Account', body: 'Use Settings -> Delete Account, visit /delete-account, or submit a Support Ticket (24–48h manual fulfillment).' },
  { number: 11, id: 'priv-rights', title: 'Your Privacy Rights', body: 'Access, edit, export, or erase your profile and privacy toggles (isPrivate, findFriendsEnabled, useMyLocation) anytime.' },
  { number: 12, id: 'priv-18plus', title: 'Children’s Privacy (18+ Only)', body: 'We strictly block underage signups and purge discovered minor accounts.' },
  { number: 13, id: 'priv-cookies', title: 'Local Storage & Tokens', body: 'Used solely for session persistence, theme preference, bubble style, and language selection.' },
  { number: 14, id: 'priv-3p', title: 'Service Providers', body: 'Firebase Auth/Firestore, Render Hosting, Cloudinary, SMTP mailers, and Google AdMob (post-call only).' },
  { number: 15, id: 'priv-ads', title: 'Advertising Boundaries', body: 'Ad providers never receive private messages, phone numbers, ages, or call audio.' },
  { number: 16, id: 'priv-changes', title: 'Updates to Privacy Policy', body: 'Check the Last Updated header or Official Chat notices for revisions.' },
  { number: 17, id: 'priv-family', title: 'Large Family (>50 Members) Safeguard', body: 'Online dots, live typing, and individual read receipts are suppressed in Families over 50 members to protect privacy.' },
  { number: 18, id: 'priv-contact', title: 'Privacy Inquiries', body: 'Contact support@liveconnect.app for privacy or erasure assistance.' }
];
