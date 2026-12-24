import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import type { Request } from 'express';
import { db, SUPER_ADMIN_EMAIL, type DbProfileRow, type DbUserRow } from './db';

interface FirebaseAppletConfig {
  projectId?: string;
  firestoreDatabaseId?: string;
  apiKey?: string;
}

interface ServiceAccount {
  client_email: string;
  private_key: string;
  token_uri?: string;
}

let cachedConfig: FirebaseAppletConfig | null = null;
let cachedOauthToken: { token: string; expiresAtMs: number } | null = null;

function loadConfig(): FirebaseAppletConfig {
  if (cachedConfig) return cachedConfig;
  const candidates = [
    path.join(process.cwd(), 'firebase-applet-config.json'),
    path.join(process.cwd(), 'app', 'google-services.json')
  ];
  for (const filePath of candidates) {
    try {
      if (fs.existsSync(filePath) && filePath.endsWith('.json')) {
        const parsed = JSON.parse(fs.readFileSync(filePath, 'utf8'));
        if (parsed.projectId) {
          cachedConfig = {
            projectId: String(parsed.projectId),
            firestoreDatabaseId: String(parsed.firestoreDatabaseId || '(default)'),
            apiKey: parsed.apiKey ? String(parsed.apiKey) : undefined
          };
          return cachedConfig;
        }
      }
    } catch {
      // Ignore unreadable config
    }
  }
  cachedConfig = {
    projectId: process.env.FIREBASE_PROJECT_ID || '',
    firestoreDatabaseId: process.env.FIREBASE_DATABASE_ID || '(default)'
  };
  return cachedConfig;
}

function getBaseUrl(): string | null {
  const cfg = loadConfig();
  if (!cfg.projectId) return null;
  const dbId = cfg.firestoreDatabaseId || '(default)';
  return `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(cfg.projectId)}/databases/${encodeURIComponent(dbId)}/documents`;
}

function parseServiceAccount(): ServiceAccount | null {
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw) as ServiceAccount;
    if (parsed.client_email && parsed.private_key) return parsed;
  } catch {
    console.warn('[firestoreBridge] Invalid FIREBASE_SERVICE_ACCOUNT_JSON');
  }
  return null;
}

async function getServiceAccountToken(): Promise<string | null> {
  if (cachedOauthToken && cachedOauthToken.expiresAtMs > Date.now() + 60_000) {
    return cachedOauthToken.token;
  }
  const sa = parseServiceAccount();
  if (!sa) return null;
  const tokenUri = sa.token_uri || 'https://oauth2.googleapis.com/token';
  const nowSec = Math.floor(Date.now() / 1000);
  const header = Buffer.from(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).toString('base64url');
  const claim = Buffer.from(
    JSON.stringify({
      iss: sa.client_email,
      scope: 'https://www.googleapis.com/auth/datastore',
      aud: tokenUri,
      iat: nowSec,
      exp: nowSec + 3600
    })
  ).toString('base64url');
  const signer = crypto.createSign('RSA-SHA256');
  signer.update(`${header}.${claim}`);
  const signature = signer.sign(sa.private_key.replace(/\\n/g, '\n'), 'base64url');
  const jwt = `${header}.${claim}.${signature}`;

  try {
    const res = await fetch(tokenUri, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
        assertion: jwt
      }),
      signal: AbortSignal.timeout(5000)
    });
    if (!res.ok) return null;
    const json = (await res.json()) as { access_token?: string; expires_in?: number };
    if (!json.access_token) return null;
    cachedOauthToken = {
      token: json.access_token,
      expiresAtMs: Date.now() + Number(json.expires_in || 3600) * 1000
    };
    return json.access_token;
  } catch {
    return null;
  }
}

export function extractCallerFirebaseToken(req: Request): string | null {
  const token = String(req.headers['x-firebase-id-token'] || req.headers['x-firebase-token'] || '').trim();
  return token || null;
}

export interface VerifiedFirebaseTokenClaims {
  uid: string;
  email: string;
  emailVerified: boolean;
  displayName: string | null;
  photoURL: string | null;
  provider: string;
  authTimeMs: number | undefined;
}

export async function verifyFirebaseIdTokenClaims(
  idToken: string | null | undefined
): Promise<VerifiedFirebaseTokenClaims | null> {
  const tok = String(idToken || '').trim();
  if (!tok || tok.startsWith('lcs1.') || tok.startsWith('lc_')) return null;
  const cfg = loadConfig();
  const apiKey =
    cfg.apiKey ||
    String(process.env.FIREBASE_API_KEY || process.env.VITE_FIREBASE_API_KEY || '').trim();
  if (!apiKey) return null;
  try {
    const res = await fetch(
      `https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${encodeURIComponent(apiKey)}`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ idToken: tok }),
        signal: AbortSignal.timeout(5000)
      }
    );
    if (!res.ok) return null;
    const data = (await res.json()) as {
      users?: Array<{
        localId?: string;
        email?: string;
        emailVerified?: boolean;
        displayName?: string;
        photoUrl?: string;
        lastLoginAt?: string;
        providerUserInfo?: Array<{ providerId?: string }>;
      }>;
    };
    const user = data.users?.[0];
    if (!user?.localId || !user?.email) return null;
    const providerRaw = String(user.providerUserInfo?.[0]?.providerId || 'google');
    const provider = providerRaw === 'password' ? 'email' : providerRaw.includes('google') ? 'google' : providerRaw;
    const authTimeMs = user.lastLoginAt && Number.isFinite(Number(user.lastLoginAt)) ? Number(user.lastLoginAt) : undefined;
    return {
      uid: String(user.localId),
      email: String(user.email).trim().toLowerCase(),
      emailVerified: Boolean(user.emailVerified),
      displayName: user.displayName ? String(user.displayName).trim().slice(0, 80) : null,
      photoURL: user.photoUrl ? String(user.photoUrl).trim().slice(0, 1024) : null,
      provider,
      authTimeMs
    };
  } catch {
    return null;
  }
}

export async function verifyFirebaseIdTokenEmail(
  idToken: string | null | undefined
): Promise<{ uid: string; email: string; emailVerified: boolean } | null> {
  const claims = await verifyFirebaseIdTokenClaims(idToken);
  if (!claims) return null;
  return { uid: claims.uid, email: claims.email, emailVerified: claims.emailVerified };
}

async function resolveBearerToken(callerToken?: string | null): Promise<string | null> {
  const saToken = await getServiceAccountToken();
  if (saToken) return saToken;
  return callerToken || null;
}

function encodeValue(val: unknown): Record<string, unknown> {
  if (val === null || val === undefined) return { nullValue: null };
  if (typeof val === 'boolean') return { booleanValue: val };
  if (typeof val === 'number') {
    return Number.isInteger(val) ? { integerValue: String(val) } : { doubleValue: val };
  }
  if (val instanceof Date) return { timestampValue: val.toISOString() };
  if (typeof val === 'string') return { stringValue: val };
  if (Array.isArray(val)) return { arrayValue: { values: val.map(encodeValue) } };
  if (typeof val === 'object') {
    const fields: Record<string, Record<string, unknown>> = {};
    for (const [k, v] of Object.entries(val as Record<string, unknown>)) {
      fields[k] = encodeValue(v);
    }
    return { mapValue: { fields } };
  }
  return { stringValue: String(val) };
}

function decodeValue(v: Record<string, any> | undefined): unknown {
  if (!v) return null;
  if ('stringValue' in v) return v.stringValue;
  if ('booleanValue' in v) return Boolean(v.booleanValue);
  if ('integerValue' in v) return Number(v.integerValue);
  if ('doubleValue' in v) return Number(v.doubleValue);
  if ('timestampValue' in v) return v.timestampValue;
  if ('nullValue' in v) return null;
  if ('arrayValue' in v) return (v.arrayValue?.values || []).map(decodeValue);
  if ('mapValue' in v) {
    const out: Record<string, unknown> = {};
    for (const [k, fv] of Object.entries(v.mapValue?.fields || {})) {
      out[k] = decodeValue(fv as Record<string, any>);
    }
    return out;
  }
  return null;
}

export function decodeDocumentFields(doc: Record<string, any>): Record<string, any> {
  const out: Record<string, any> = {};
  const fields = doc?.fields || {};
  for (const [k, v] of Object.entries(fields)) {
    out[k] = decodeValue(v as Record<string, any>);
  }
  return out;
}

function encodeDocumentFields(data: Record<string, unknown>): Record<string, Record<string, unknown>> {
  const fields: Record<string, Record<string, unknown>> = {};
  for (const [k, v] of Object.entries(data)) {
    fields[k] = encodeValue(v);
  }
  return fields;
}

export async function mirrorFirestoreDoc(
  collectionPath: string,
  docId: string,
  data: Record<string, unknown>,
  callerToken?: string | null
): Promise<boolean> {
  const baseUrl = getBaseUrl();
  const bearer = await resolveBearerToken(callerToken);
  if (!baseUrl || !bearer) return false;
  const maskParams = Object.keys(data)
    .map((k) => `updateMask.fieldPaths=${encodeURIComponent(k)}`)
    .join('&');
  const url = `${baseUrl}/${collectionPath}/${encodeURIComponent(docId)}${maskParams ? `?${maskParams}` : ''}`;
  try {
    const res = await fetch(url, {
      method: 'PATCH',
      headers: {
        Authorization: `Bearer ${bearer}`,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({ fields: encodeDocumentFields(data) }),
      signal: AbortSignal.timeout(4500)
    });
    return res.ok;
  } catch {
    return false;
  }
}

export async function deleteFirestoreDoc(
  collectionPath: string,
  docId: string,
  callerToken?: string | null
): Promise<boolean> {
  const baseUrl = getBaseUrl();
  const bearer = await resolveBearerToken(callerToken);
  if (!baseUrl || !bearer) return false;
  try {
    const res = await fetch(`${baseUrl}/${collectionPath}/${encodeURIComponent(docId)}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${bearer}` },
      signal: AbortSignal.timeout(4500)
    });
    return res.ok || res.status === 404;
  } catch {
    return false;
  }
}

async function listFirestoreCollection(collectionPath: string): Promise<Array<{ id: string; data: Record<string, any> }>> {
  const baseUrl = getBaseUrl();
  const bearer = await getServiceAccountToken();
  if (!baseUrl || !bearer) return [];
  try {
    const res = await fetch(`${baseUrl}/${collectionPath}?pageSize=300`, {
      headers: { Authorization: `Bearer ${bearer}` },
      signal: AbortSignal.timeout(6000)
    });
    if (!res.ok) return [];
    const json = (await res.json()) as { documents?: Array<{ name: string; fields?: Record<string, any> }> };
    return (json.documents || []).map((doc) => ({
      id: doc.name.split('/').pop() || '',
      data: decodeDocumentFields(doc)
    }));
  } catch {
    return [];
  }
}

export async function getFirestoreDoc(
  collectionPath: string,
  docId: string,
  callerToken?: string | null
): Promise<Record<string, any> | null> {
  const baseUrl = getBaseUrl();
  const bearer = await resolveBearerToken(callerToken);
  if (!baseUrl || !bearer) return null;
  try {
    const res = await fetch(`${baseUrl}/${collectionPath}/${encodeURIComponent(docId)}`, {
      headers: { Authorization: `Bearer ${bearer}` },
      signal: AbortSignal.timeout(5000)
    });
    if (!res.ok) return null;
    const json = (await res.json()) as Record<string, any>;
    return decodeDocumentFields(json);
  } catch {
    return null;
  }
}

// High-level domain mirror helpers (fire-and-forget safe)
export function mirrorAppConfigSettings(settings: Record<string, unknown>, callerToken?: string | null): void {
  void mirrorFirestoreDoc('app_config', 'settings', { ...settings, updatedAt: new Date() }, callerToken);
}

export function mirrorBannedWord(
  word: { id: string; word: string; match_mode: string; action: string; updated_at: string },
  callerToken?: string | null
): void {
  void mirrorFirestoreDoc(
    'banned_words',
    word.id,
    {
      word: word.word,
      wordLower: word.word.toLowerCase(),
      matchMode: word.match_mode,
      action: word.action,
      updatedAt: new Date(word.updated_at || Date.now())
    },
    callerToken
  );
}

export function deleteBannedWordMirror(id: string, callerToken?: string | null): void {
  void deleteFirestoreDoc('banned_words', id, callerToken);
}

export function mirrorAnnouncement(
  ann: { id: string; title: string; message: string; created_by: string; created_by_email?: string | null; created_at: string },
  callerToken?: string | null
): void {
  void mirrorFirestoreDoc(
    'announcements',
    ann.id,
    {
      title: ann.title,
      message: ann.message,
      createdBy: ann.created_by,
      createdByEmail: ann.created_by_email || null,
      createdAt: new Date(ann.created_at || Date.now())
    },
    callerToken
  );
}

export function deleteAnnouncementMirror(id: string, callerToken?: string | null): void {
  void deleteFirestoreDoc('announcements', id, callerToken);
}

export function mirrorFollow(followerId: string, followingId: string, createdAt: string, callerToken?: string | null): void {
  void mirrorFirestoreDoc(
    'follows',
    `${followerId}_${followingId}`,
    {
      followerId,
      followingId,
      createdAt: new Date(createdAt || Date.now())
    },
    callerToken
  );
}

export function deleteFollowMirror(followerId: string, followingId: string, callerToken?: string | null): void {
  void deleteFirestoreDoc('follows', `${followerId}_${followingId}`, callerToken);
}

export function mirrorFollowRequest(requesterId: string, targetId: string, createdAt: string, callerToken?: string | null): void {
  void mirrorFirestoreDoc(
    'follow_requests',
    `${requesterId}_${targetId}`,
    {
      requesterId,
      targetId,
      status: 'pending',
      createdAt: new Date(createdAt || Date.now())
    },
    callerToken
  );
}

export function deleteFollowRequestMirror(requesterId: string, targetId: string, callerToken?: string | null): void {
  void deleteFirestoreDoc('follow_requests', `${requesterId}_${targetId}`, callerToken);
}

export function mirrorBlock(blockerId: string, blockedId: string, createdAt: string, callerToken?: string | null): void {
  void mirrorFirestoreDoc(
    'blocks',
    `${blockerId}_${blockedId}`,
    {
      blockerId,
      blockedId,
      createdAt: new Date(createdAt || Date.now())
    },
    callerToken
  );
}

export function deleteBlockMirror(blockerId: string, blockedId: string, callerToken?: string | null): void {
  void deleteFirestoreDoc('blocks', `${blockerId}_${blockedId}`, callerToken);
}

export function mirrorForceLogout(userId: string, isoTimestamp: string, callerToken?: string | null): void {
  void mirrorFirestoreDoc(
    `users/${encodeURIComponent(userId)}/private`,
    'info',
    { forceLogoutAfter: isoTimestamp },
    callerToken
  );
}

function clampPastDate(iso: string | null | undefined): Date {
  const maxAllowed = Date.now() - 1500;
  const parsed = iso ? Date.parse(iso) : maxAllowed;
  const safe = Number.isFinite(parsed) ? Math.min(parsed, maxAllowed) : maxAllowed;
  return new Date(Math.max(0, safe));
}

function cleanHandleForFirestore(raw: string | null | undefined, uid: string): string {
  const cleaned = String(raw || '')
    .toLowerCase()
    .replace(/[^a-z0-9_]/g, '')
    .slice(0, 30);
  if (cleaned.length >= 3) return cleaned;
  return `user_${uid.replace(/[^a-z0-9]/gi, '').toLowerCase().slice(0, 8)}`.padEnd(6, '0').slice(0, 30);
}

/**
 * Mirrors the user's account & profile to Firestore following firestore.rules 1:1
 * (`public_profiles/{uid}` and `users/{uid}/private/info`) so Render container
 * wipes can always rehydrate accounts and profiles cleanly.
 */
export async function mirrorUserAccountAndProfile(
  userId: string,
  callerToken?: string | null
): Promise<boolean> {
  if (!userId) return false;
  const userRow = db.prepare('SELECT * FROM users WHERE id = ? LIMIT 1').get(userId) as unknown as
    | DbUserRow
    | undefined;
  const profileRow = db.prepare('SELECT * FROM profiles WHERE id = ? LIMIT 1').get(userId) as unknown as
    | DbProfileRow
    | undefined;
  if (!userRow && !profileRow) return false;

  const saToken = await getServiceAccountToken();
  const isSa = Boolean(saToken);
  const effectiveTok = saToken || callerToken || null;
  if (!effectiveTok) return false;

  const nowClamped = clampPastDate(new Date().toISOString());
  let anyOk = false;

  if (userRow) {
    const privPath = `users/${encodeURIComponent(userId)}/private`;
    const existingPriv = await getFirestoreDoc(privPath, 'info', effectiveTok);
    const validAge =
      profileRow?.age && Number(profileRow.age) >= 18 && Number(profileRow.age) <= 120
        ? Math.floor(Number(profileRow.age))
        : null;
    const roleVal =
      userRow.role === 'admin' || userRow.role === 'moderator' ? userRow.role : 'user';
    const adminRoleVal =
      userRow.admin_role === 'super_admin' || userRow.admin_role === 'moderator' || userRow.admin_role === 'support'
        ? userRow.admin_role
        : 'none';
    const statusVal =
      userRow.status === 'restricted' ||
      userRow.status === 'suspended' ||
      userRow.status === 'disabled' ||
      userRow.status === 'deactivated'
        ? userRow.status
        : 'active';

    const privPayload: Record<string, unknown> =
      existingPriv && !isSa
        ? {
            email: userRow.email || null,
            phoneNumber: profileRow?.phone_number || userRow.phone || null,
            phoneHash: profileRow?.phone_hash || null,
            age: validAge,
            lastActiveAt: userRow.last_active_at || nowClamped.toISOString(),
            updatedAt: nowClamped
          }
        : {
            id: userId,
            email: userRow.email || null,
            phoneNumber: profileRow?.phone_number || userRow.phone || null,
            phoneHash: profileRow?.phone_hash || null,
            age: validAge,
            role: isSa ? roleVal : 'user',
            adminRole: isSa ? adminRoleVal : 'none',
            isVerified: isSa ? Boolean(userRow.is_verified || profileRow?.is_verified) : false,
            status: statusVal,
            lastActiveAt: userRow.last_active_at || nowClamped.toISOString(),
            createdAt: existingPriv?.createdAt ? clampPastDate(String(existingPriv.createdAt)) : clampPastDate(userRow.created_at),
            updatedAt: nowClamped
          };

    const okPriv = await mirrorFirestoreDoc(privPath, 'info', privPayload, effectiveTok);
    if (okPriv) anyOk = true;
  }

  if (profileRow) {
    const existingPub = await getFirestoreDoc('public_profiles', userId, effectiveTok);
    const safeUsername = cleanHandleForFirestore(profileRow.username, userId);
    const safeDisplay = String(profileRow.display_name || safeUsername).trim().slice(0, 80) || safeUsername;
    const pubPayload: Record<string, unknown> =
      existingPub && !isSa
        ? {
            username: safeUsername,
            displayName: safeDisplay,
            avatarUrl: profileRow.avatar_url ? String(profileRow.avatar_url).slice(0, 1024) : null,
            bio: profileRow.bio ? String(profileRow.bio).slice(0, 300) : null,
            gender: profileRow.gender ? String(profileRow.gender).slice(0, 32) : null,
            country: profileRow.country ? String(profileRow.country).slice(0, 64) : null,
            isOnline: Boolean(profileRow.is_online),
            isPrivate: Boolean(profileRow.is_private),
            bubbleStyle: profileRow.bubble_style ? String(profileRow.bubble_style).slice(0, 32) : null,
            lastSeen: nowClamped,
            updatedAt: nowClamped
          }
        : {
            id: userId,
            username: safeUsername,
            displayName: safeDisplay,
            avatarUrl: profileRow.avatar_url ? String(profileRow.avatar_url).slice(0, 1024) : null,
            bio: profileRow.bio ? String(profileRow.bio).slice(0, 300) : null,
            gender: profileRow.gender ? String(profileRow.gender).slice(0, 32) : null,
            country: profileRow.country ? String(profileRow.country).slice(0, 64) : null,
            isOnline: Boolean(profileRow.is_online),
            isPublic: true,
            isVerified: isSa ? Boolean(profileRow.is_verified) : false,
            isPrivate: Boolean(profileRow.is_private),
            bubbleStyle: profileRow.bubble_style ? String(profileRow.bubble_style).slice(0, 32) : null,
            lastSeen: nowClamped,
            createdAt: existingPub?.createdAt ? clampPastDate(String(existingPub.createdAt)) : clampPastDate(profileRow.created_at),
            updatedAt: nowClamped
          };

    const okPub = await mirrorFirestoreDoc('public_profiles', userId, pubPayload, effectiveTok);
    if (okPub) anyOk = true;
  }

  return anyOk;
}

/**
 * Rehydrates missing SQLite `users` and `profiles` rows from Firestore
 * (`users/{uid}/private/info` + `public_profiles/{uid}`, with fallback to
 * legacy `users/{uid}` and `profiles/{uid}` docs if present).
 * Never overwrites an already-populated local profile or disables security state.
 */
export async function restoreUserAndProfileFromFirestore(
  userId: string,
  callerToken?: string | null
): Promise<boolean> {
  if (!userId) return false;
  const localUser = db.prepare('SELECT id, email, force_logout_after FROM users WHERE id = ? LIMIT 1').get(userId) as
    | { id?: string; email?: string; force_logout_after?: string | null }
    | undefined;
  const localProfile = db.prepare('SELECT id, phone_number, age FROM profiles WHERE id = ? LIMIT 1').get(userId) as
    | { id?: string; phone_number?: string | null; age?: number | null }
    | undefined;

  if (localUser?.id && localProfile?.id && localProfile.phone_number && Number(localProfile.age || 0) >= 18) {
    return false;
  }

  const [privDoc, pubDoc] = await Promise.all([
    getFirestoreDoc(`users/${encodeURIComponent(userId)}/private`, 'info', callerToken),
    getFirestoreDoc('public_profiles', userId, callerToken)
  ]);

  const legacyUserDoc = !privDoc ? await getFirestoreDoc('users', userId, callerToken) : null;
  const legacyProfileDoc = !pubDoc ? await getFirestoreDoc('profiles', userId, callerToken) : null;

  const pInfo = privDoc || legacyUserDoc;
  const pPub = pubDoc || legacyProfileDoc;
  if (!pInfo && !pPub) return false;

  const now = new Date().toISOString();
  let changed = false;

  if (!localUser?.id) {
    const email = String(pInfo?.email || `${userId}@restored.liveconnect.local`).trim().toLowerCase();
    const isSuper = email === SUPER_ADMIN_EMAIL.toLowerCase();
    const role = isSuper ? 'admin' : pInfo?.role === 'admin' || pInfo?.role === 'moderator' ? pInfo.role : 'user';
    const adminRole = isSuper
      ? 'super_admin'
      : pInfo?.adminRole === 'super_admin' || pInfo?.adminRole === 'moderator' || pInfo?.adminRole === 'support'
        ? pInfo.adminRole
        : 'none';
    const createdAt = pInfo?.createdAt ? String(pInfo.createdAt) : pPub?.createdAt ? String(pPub.createdAt) : now;
    const phone = pInfo?.phoneNumber ? String(pInfo.phoneNumber) : null;
    const forceLogoutAfter = pInfo?.forceLogoutAfter ? String(pInfo.forceLogoutAfter) : null;
    const displayName = String(pPub?.displayName || pPub?.username || email.split('@')[0]);
    try {
      db.prepare(
        `INSERT OR IGNORE INTO users (
          id, email, password_hash, email_confirmed, phone, user_metadata, role, admin_role, status, is_verified, force_logout_after, last_active_at, created_at, updated_at
        ) VALUES (?, ?, NULL, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
      ).run(
        userId,
        email,
        phone,
        JSON.stringify({ full_name: displayName, display_name: displayName, provider: 'firebase_restore' }),
        role,
        adminRole,
        typeof pInfo?.status === 'string' ? pInfo.status : 'active',
        pInfo?.isVerified || pPub?.isVerified || isSuper ? 1 : 0,
        forceLogoutAfter,
        pInfo?.lastActiveAt ? String(pInfo.lastActiveAt) : now,
        createdAt,
        now
      );
      changed = true;
    } catch {}
  } else if (pInfo?.forceLogoutAfter && !localUser.force_logout_after) {
    try {
      db.prepare('UPDATE users SET force_logout_after = ? WHERE id = ?').run(String(pInfo.forceLogoutAfter), userId);
    } catch {}
  }

  if (!localProfile?.id && (pPub?.username || pInfo?.email)) {
    const email = String(pInfo?.email || localUser?.email || '').trim().toLowerCase() || null;
    let safeUsername = cleanHandleForFirestore(pPub?.username || email?.split('@')[0], userId);
    const taken = db.prepare('SELECT id FROM profiles WHERE LOWER(username) = LOWER(?) LIMIT 1').get(safeUsername) as
      | { id?: string }
      | undefined;
    if (taken && taken.id !== userId) {
      safeUsername = `${safeUsername.slice(0, 22)}_${userId.slice(0, 5)}`.toLowerCase();
    }
    const createdAt = pPub?.createdAt ? String(pPub.createdAt) : pInfo?.createdAt ? String(pInfo.createdAt) : now;
    const ageVal = pInfo?.age && Number(pInfo.age) >= 18 ? Math.floor(Number(pInfo.age)) : null;
    try {
      db.prepare(
        `INSERT OR IGNORE INTO profiles (
          id, username, display_name, avatar_url, bio, gender, country, email, phone_number, phone_hash, age,
          is_private, bubble_style, is_verified, is_online, last_seen, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)`
      ).run(
        userId,
        safeUsername,
        String(pPub?.displayName || safeUsername).slice(0, 80),
        pPub?.avatarUrl ? String(pPub.avatarUrl) : null,
        pPub?.bio ? String(pPub.bio) : 'Hey there! I am using LiveConnect.',
        pPub?.gender ? String(pPub.gender) : null,
        pPub?.country ? String(pPub.country) : null,
        email,
        pInfo?.phoneNumber ? String(pInfo.phoneNumber) : null,
        pInfo?.phoneHash ? String(pInfo.phoneHash) : null,
        ageVal,
        pPub?.isPrivate ? 1 : 0,
        pPub?.bubbleStyle ? String(pPub.bubbleStyle) : 'classic_blue',
        pPub?.isVerified || pInfo?.isVerified ? 1 : 0,
        now,
        createdAt,
        now
      );
      changed = true;
    } catch {}
  } else if (localProfile?.id && (!localProfile.phone_number || !localProfile.age) && pInfo) {
    try {
      db.prepare(
        `UPDATE profiles
         SET phone_number = COALESCE(phone_number, ?),
             phone_hash = COALESCE(phone_hash, ?),
             age = COALESCE(age, ?),
             updated_at = ?
         WHERE id = ?`
      ).run(
        pInfo.phoneNumber ? String(pInfo.phoneNumber) : null,
        pInfo.phoneHash ? String(pInfo.phoneHash) : null,
        pInfo.age && Number(pInfo.age) >= 18 ? Math.floor(Number(pInfo.age)) : null,
        now,
        userId
      );
      changed = true;
    } catch {}
  }

  return changed;
}

/**
 * Deploy-safe hydration: restores critical relational/config state from Firestore
 * when SQLite tables are empty after a fresh container deploy (e.g. Render).
 */
export async function hydrateFromFirestoreIfEmpty(): Promise<void> {
  const token = await getServiceAccountToken();
  if (!token) {
    console.log('[firestoreBridge] No FIREBASE_SERVICE_ACCOUNT_JSON configured; skipping startup hydration.');
    return;
  }

  let restored = 0;

  try {
    const settingsDoc = await getFirestoreDoc('app_config', 'settings');
    if (settingsDoc) {
      const now = new Date().toISOString();
      const upsertSetting = db.prepare(
        'INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)'
      );
      if (typeof settingsDoc.maintenanceMode === 'boolean') {
        const val = settingsDoc.maintenanceMode ? 'true' : 'false';
        upsertSetting.run('maintenance_mode', val, 'firestore_hydrate', now);
        upsertSetting.run('maintenanceMode', val, 'firestore_hydrate', now);
        restored++;
      }
      if (typeof settingsDoc.officialChatModeratorsEnabled === 'boolean') {
        const val = settingsDoc.officialChatModeratorsEnabled ? 'true' : 'false';
        upsertSetting.run('official_chat_moderators_enabled', val, 'firestore_hydrate', now);
        upsertSetting.run('officialChatModeratorsEnabled', val, 'firestore_hydrate', now);
        restored++;
      }
      if (settingsDoc.warningThreshold !== undefined) {
        upsertSetting.run('warning_threshold', String(settingsDoc.warningThreshold), 'firestore_hydrate', now);
        restored++;
      }
      if (settingsDoc.warningAutoAction) {
        upsertSetting.run('warning_auto_action', String(settingsDoc.warningAutoAction), 'firestore_hydrate', now);
        restored++;
      }
      if (settingsDoc.warningSuspendDays !== undefined) {
        upsertSetting.run('warning_suspend_days', String(settingsDoc.warningSuspendDays), 'firestore_hydrate', now);
        restored++;
      }
      if (Array.isArray(settingsDoc.socialHandles)) {
        upsertSetting.run('social_media_handles', JSON.stringify(settingsDoc.socialHandles), 'firestore_hydrate', now);
        restored++;
      }
    }

    const bwCount = Number((db.prepare('SELECT COUNT(*) as cnt FROM banned_words').get() as { cnt: number })?.cnt || 0);
    if (bwCount === 0) {
      const docs = await listFirestoreCollection('banned_words');
      const stmt = db.prepare(
        `INSERT OR IGNORE INTO banned_words (id, word, word_lower, match_mode, action, created_by, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, 'firestore_hydrate', ?, ?)`
      );
      for (const d of docs) {
        const word = String(d.data.word || '').trim();
        if (!word) continue;
        const ts = String(d.data.updatedAt || new Date().toISOString());
        stmt.run(d.id, word, word.toLowerCase(), d.data.matchMode === 'exact' ? 'exact' : 'substring', d.data.action === 'flag' ? 'flag' : 'block', ts, ts);
        restored++;
      }
    }

    const annCount = Number((db.prepare('SELECT COUNT(*) as cnt FROM announcements').get() as { cnt: number })?.cnt || 0);
    if (annCount === 0) {
      const docs = await listFirestoreCollection('announcements');
      const stmt = db.prepare(
        `INSERT OR IGNORE INTO announcements (id, title, message, created_by, created_by_email, created_at)
         VALUES (?, ?, ?, ?, ?, ?)`
      );
      for (const d of docs) {
        if (!d.data.title || !d.data.message) continue;
        stmt.run(
          d.id,
          String(d.data.title),
          String(d.data.message),
          String(d.data.createdBy || 'system'),
          d.data.createdByEmail ? String(d.data.createdByEmail) : null,
          String(d.data.createdAt || new Date().toISOString())
        );
        restored++;
      }
    }

    const followsCount = Number((db.prepare('SELECT COUNT(*) as cnt FROM follows').get() as { cnt: number })?.cnt || 0);
    if (followsCount === 0) {
      const docs = await listFirestoreCollection('follows');
      const stmt = db.prepare('INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)');
      for (const d of docs) {
        if (d.data.followerId && d.data.followingId) {
          stmt.run(String(d.data.followerId), String(d.data.followingId), String(d.data.createdAt || new Date().toISOString()));
          restored++;
        }
      }
    }

    const reqCount = Number((db.prepare('SELECT COUNT(*) as cnt FROM follow_requests').get() as { cnt: number })?.cnt || 0);
    if (reqCount === 0) {
      const docs = await listFirestoreCollection('follow_requests');
      const stmt = db.prepare(
        `INSERT OR IGNORE INTO follow_requests (requester_id, target_id, status, created_at) VALUES (?, ?, ?, ?)`
      );
      for (const d of docs) {
        if (d.data.requesterId && d.data.targetId) {
          stmt.run(
            String(d.data.requesterId),
            String(d.data.targetId),
            String(d.data.status || 'pending'),
            String(d.data.createdAt || new Date().toISOString())
          );
          restored++;
        }
      }
    }

    const blkCount = Number((db.prepare('SELECT COUNT(*) as cnt FROM blocked_users').get() as { cnt: number })?.cnt || 0);
    if (blkCount === 0) {
      const docs = await listFirestoreCollection('blocks');
      const stmt = db.prepare('INSERT OR IGNORE INTO blocked_users (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)');
      for (const d of docs) {
        if (d.data.blockerId && d.data.blockedId) {
          stmt.run(String(d.data.blockerId), String(d.data.blockedId), String(d.data.createdAt || new Date().toISOString()));
          restored++;
        }
      }
    }

    const usersCount = Number((db.prepare('SELECT COUNT(*) as cnt FROM users').get() as { cnt: number })?.cnt || 0);
    if (usersCount === 0) {
      const pubDocs = await listFirestoreCollection('public_profiles');
      for (const d of pubDocs) {
        const uid = d.id;
        if (!uid) continue;
        const ok = await restoreUserAndProfileFromFirestore(uid, token);
        if (ok) restored++;
      }
    }

    if (restored > 0) {
      console.log(`[firestoreBridge] Hydrated ${restored} record(s) from Firestore into SQLite.`);
    }
  } catch (err) {
    console.warn('[firestoreBridge] Hydration skipped due to error:', err instanceof Error ? err.message : err);
  }
}
