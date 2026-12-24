import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { db, generateId, getSessionSigningSecret } from './db';
import { getFirestoreDoc, mirrorFirestoreDoc } from './firestoreBridge';

export type TwoStepMethod = 'google' | 'email' | 'password' | 'totp';
export type StepUpAction =
  | 'two_step_off'
  | 'set_password'
  | 'passkey_add'
  | 'passkey_remove'
  | 'backup_codes_regen'
  | 'backup_codes_reveal';

export interface TwoStepVaultDoc {
  userId: string;
  enabled: boolean;
  method: TwoStepMethod | null;
  totpSecretEnc: string | null;
  backupCodeHashes: string[];
  backupCodesEnc: string | null;
  updatedAt: string;
}

export interface PasskeyVaultRecord {
  id: string;
  credentialId: string;
  publicKey: string;
  counter: number;
  transports: string[];
  name: string;
  createdAt: string;
  lastUsedAt: string | null;
}

export interface CredentialsVaultDoc {
  userId: string;
  passwordHashEnc: string | null;
  passwordUpdatedAt: string | null;
  passkeysEnc: string | null;
  passkeysCount: number;
  updatedAt: string;
}

// ---------- DETERMINISTIC AES-256-GCM KEY (NEVER RANDOM PER BOOT) ----------

let cachedProjectId: string | null = null;
function resolveProjectId(): string {
  if (cachedProjectId) return cachedProjectId;
  const candidates = [
    path.join(process.cwd(), 'firebase-applet-config.json'),
    path.join(process.cwd(), 'app', 'google-services.json')
  ];
  for (const p of candidates) {
    try {
      if (!fs.existsSync(p)) continue;
      const parsed = JSON.parse(fs.readFileSync(p, 'utf8'));
      const id = parsed?.projectId || parsed?.project_info?.project_id;
      if (id) {
        cachedProjectId = String(id).trim();
        return cachedProjectId;
      }
    } catch {}
  }
  cachedProjectId =
    String(
      process.env.FIREBASE_PROJECT_ID ||
        process.env.GOOGLE_CLOUD_PROJECT ||
        process.env.VITE_FIREBASE_PROJECT_ID ||
        'liveconnect-android'
    ).trim() || 'liveconnect-android';
  return cachedProjectId;
}

function getVaultEncryptionKeys(): Buffer[] {
  const keys: Buffer[] = [];
  const seen = new Set<string>();
  const addKey = (material: string, salt: string) => {
    const digest = crypto.createHmac('sha256', material).update(salt).digest();
    const hex = digest.toString('hex');
    if (!seen.has(hex)) {
      seen.add(hex);
      keys.push(digest);
    }
  };

  const envKey = String(process.env.TWO_STEP_ENC_KEY || '').trim();
  if (envKey.length >= 1) {
    addKey(envKey, 'liveconnect-security-vault-v1');
  }
  const sessKey = String(process.env.SESSION_SECRET || '').trim();
  if (sessKey.length >= 16) {
    addKey(sessKey, 'liveconnect-security-vault-v1');
  }

  // Deterministic fallback derived from Firebase Project ID + fixed namespace salt (NEVER randomBytes on boot!)
  addKey(resolveProjectId(), 'liveconnect-security-vault-v1');
  addKey('liveconnect-android', 'liveconnect-security-vault-v1');

  return keys;
}

export function encryptVaultBlob(plaintext: string): string {
  const [primaryKey] = getVaultEncryptionKeys();
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv('aes-256-gcm', primaryKey, iv);
  const encrypted = Buffer.concat([cipher.update(plaintext, 'utf8'), cipher.final()]);
  const tag = cipher.getAuthTag();
  return `v1:${iv.toString('base64url')}:${tag.toString('base64url')}:${encrypted.toString('base64url')}`;
}

export function decryptVaultBlob(blob: string | null | undefined): string | null {
  if (!blob || typeof blob !== 'string') return null;
  const trimmed = blob.trim();
  if (!trimmed) return null;
  if (!trimmed.startsWith('v1:')) {
    // Transparently read legacy unencrypted strings (e.g. older totp_secret_enc)
    return trimmed;
  }
  const parts = trimmed.split(':');
  if (parts.length !== 4) return null;
  const [, ivB64, tagB64, dataB64] = parts;
  try {
    const iv = Buffer.from(ivB64, 'base64url');
    const tag = Buffer.from(tagB64, 'base64url');
    const data = Buffer.from(dataB64, 'base64url');
    for (const key of getVaultEncryptionKeys()) {
      try {
        const decipher = crypto.createDecipheriv('aes-256-gcm', key, iv);
        decipher.setAuthTag(tag);
        const dec = Buffer.concat([decipher.update(data), decipher.final()]);
        return dec.toString('utf8');
      } catch {}
    }
  } catch {}
  return null;
}

export function getPlainTotpSecret(rawSecretOrEnc: string | null | undefined): string | null {
  if (!rawSecretOrEnc) return null;
  return decryptVaultBlob(rawSecretOrEnc);
}

// ---------- PER-SESSION FIREBASE ID TOKEN CACHE ----------

const sessionFirebaseTokenCache = new Map<string, { token: string; cachedAtMs: number }>();

export function cacheSessionFirebaseToken(userId: string, idToken: string | null | undefined): void {
  if (!userId || !idToken || idToken.length < 40) return;
  sessionFirebaseTokenCache.set(userId, { token: idToken, cachedAtMs: Date.now() });
}

export function getCachedSessionFirebaseToken(userId: string): string | null {
  const entry = sessionFirebaseTokenCache.get(userId);
  if (!entry) return null;
  if (Date.now() - entry.cachedAtMs > 55 * 60 * 1000) {
    sessionFirebaseTokenCache.delete(userId);
    return null;
  }
  return entry.token;
}

// ---------- STEP-UP VERIFICATION TOKEN (SHORT-LIVED, USER + ACTION BOUND) ----------

export function issueStepUpToken(userId: string, action: StepUpAction, ttlSeconds = 600): string {
  const nowSec = Math.floor(Date.now() / 1000);
  const payload = {
    v: 1,
    uid: userId,
    act: action,
    jti: crypto.randomBytes(8).toString('hex'),
    iat: nowSec,
    exp: nowSec + ttlSeconds
  };
  const b64 = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
  const sig = crypto
    .createHmac('sha256', getSessionSigningSecret())
    .update(`lc_stepup_v1:${b64}`)
    .digest('base64url');
  return `lcsu1.${b64}.${sig}`;
}

export function verifyStepUpToken(
  token: string | null | undefined,
  expectedUserId: string,
  expectedAction: StepUpAction
): boolean {
  try {
    if (!token || typeof token !== 'string' || !token.startsWith('lcsu1.')) return false;
    const parts = token.split('.');
    if (parts.length !== 3) return false;
    const [, b64, sig] = parts;
    if (!b64 || !sig) return false;
    const expectedSig = crypto
      .createHmac('sha256', getSessionSigningSecret())
      .update(`lc_stepup_v1:${b64}`)
      .digest('base64url');
    const a = Buffer.from(sig, 'utf8');
    const b = Buffer.from(expectedSig, 'utf8');
    if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) return false;
    const parsed = JSON.parse(Buffer.from(b64, 'base64url').toString('utf8')) as {
      v?: number;
      uid?: string;
      act?: string;
      exp?: number;
    };
    if (
      parsed.v !== 1 ||
      parsed.uid !== expectedUserId ||
      parsed.act !== expectedAction ||
      !parsed.exp ||
      parsed.exp * 1000 <= Date.now()
    ) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

// ---------- SAFE PARTIAL UPSERT (NEVER WIPES UNRELATED COLUMNS) ----------

export function upsertUserSecurityPartial(
  userId: string,
  patch: {
    two_step_enabled?: number;
    two_step_method?: string | null;
    totp_secret_enc?: string | null;
    password_updated_at?: string | null;
    passkeys_updated_at?: string | null;
    cloud_synced_at?: string | null;
    credentials_cloud_synced_at?: string | null;
    updated_at?: string;
  }
): void {
  const now = patch.updated_at || new Date().toISOString();
  const existing = db
    .prepare('SELECT user_id FROM user_security WHERE user_id = ? LIMIT 1')
    .get(userId) as { user_id?: string } | undefined;

  if (!existing) {
    db.prepare(
      `INSERT INTO user_security (
        user_id, two_step_enabled, two_step_method, totp_secret_enc,
        password_updated_at, passkeys_updated_at, cloud_synced_at, credentials_cloud_synced_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
    ).run(
      userId,
      patch.two_step_enabled ?? 0,
      patch.two_step_method ?? null,
      patch.totp_secret_enc ?? null,
      patch.password_updated_at ?? null,
      patch.passkeys_updated_at ?? null,
      patch.cloud_synced_at ?? null,
      patch.credentials_cloud_synced_at ?? null,
      now
    );
    return;
  }

  const sets: string[] = [];
  const params: Array<string | number | null> = [];
  if (patch.two_step_enabled !== undefined) {
    sets.push('two_step_enabled = ?');
    params.push(patch.two_step_enabled);
  }
  if (patch.two_step_method !== undefined) {
    sets.push('two_step_method = ?');
    params.push(patch.two_step_method);
  }
  if (patch.totp_secret_enc !== undefined) {
    sets.push('totp_secret_enc = ?');
    params.push(patch.totp_secret_enc);
  }
  if (patch.password_updated_at !== undefined) {
    sets.push('password_updated_at = ?');
    params.push(patch.password_updated_at);
  }
  if (patch.passkeys_updated_at !== undefined) {
    sets.push('passkeys_updated_at = ?');
    params.push(patch.passkeys_updated_at);
  }
  if (patch.cloud_synced_at !== undefined) {
    sets.push('cloud_synced_at = ?');
    params.push(patch.cloud_synced_at);
  }
  if (patch.credentials_cloud_synced_at !== undefined) {
    sets.push('credentials_cloud_synced_at = ?');
    params.push(patch.credentials_cloud_synced_at);
  }
  sets.push('updated_at = ?');
  params.push(now);
  params.push(userId);
  db.prepare(`UPDATE user_security SET ${sets.join(', ')} WHERE user_id = ?`).run(...params);
}

// ---------- BUILDERS FOR FIRESTORE VAULT DOCUMENTS ----------

export function buildTwoStepVaultDoc(userId: string): TwoStepVaultDoc | null {
  const secRow = db
    .prepare(
      'SELECT two_step_enabled, two_step_method, totp_secret_enc, updated_at FROM user_security WHERE user_id = ? LIMIT 1'
    )
    .get(userId) as
    | {
        two_step_enabled?: number;
        two_step_method?: string | null;
        totp_secret_enc?: string | null;
        updated_at?: string | null;
      }
    | undefined;

  const backupRows = db
    .prepare(
      'SELECT code_hash, code_enc FROM backup_codes WHERE user_id = ? AND used_at IS NULL ORDER BY created_at ASC, rowid ASC LIMIT 10'
    )
    .all(userId) as Array<{ code_hash: string; code_enc?: string | null }>;

  if (!secRow && backupRows.length === 0) return null;

  const enabled = Boolean(secRow?.two_step_enabled);
  const rawMethod = secRow?.two_step_method;
  const method: TwoStepMethod | null =
    rawMethod === 'google' || rawMethod === 'email' || rawMethod === 'password' || rawMethod === 'totp'
      ? rawMethod
      : enabled
        ? 'email'
        : null;

  // Ensure totpSecretEnc is AES-256-GCM encrypted
  let totpSecretEnc: string | null = null;
  if (secRow?.totp_secret_enc) {
    totpSecretEnc = secRow.totp_secret_enc.startsWith('v1:')
      ? secRow.totp_secret_enc
      : encryptVaultBlob(secRow.totp_secret_enc);
  }

  const backupCodeHashes = backupRows.map((r) => String(r.code_hash)).filter((h) => h.length >= 16);
  const plainList: string[] = [];
  for (const r of backupRows) {
    const dec = decryptVaultBlob(r.code_enc);
    if (dec) plainList.push(dec);
  }
  const backupCodesEnc = plainList.length > 0 ? encryptVaultBlob(JSON.stringify(plainList)) : null;

  // Clamp updatedAt slightly behind now so firestore.rules `updatedAt <= request.time` always succeeds
  const rawTs = secRow?.updated_at ? Date.parse(secRow.updated_at) : Date.now() - 1000;
  const safeMs = Number.isFinite(rawTs) ? Math.min(rawTs, Date.now() - 1000) : Date.now() - 1000;

  return {
    userId,
    enabled,
    method,
    totpSecretEnc,
    backupCodeHashes,
    backupCodesEnc,
    updatedAt: new Date(safeMs).toISOString()
  };
}

export function buildCredentialsVaultDoc(userId: string): CredentialsVaultDoc | null {
  const userRow = db
    .prepare('SELECT password_hash, updated_at FROM users WHERE id = ? LIMIT 1')
    .get(userId) as { password_hash?: string | null; updated_at?: string | null } | undefined;

  const secRow = db
    .prepare('SELECT password_updated_at, passkeys_updated_at, updated_at FROM user_security WHERE user_id = ? LIMIT 1')
    .get(userId) as
    | {
        password_updated_at?: string | null;
        passkeys_updated_at?: string | null;
        updated_at?: string | null;
      }
    | undefined;

  const pkRows = db
    .prepare(
      'SELECT id, credential_id, public_key, counter, transports, name, created_at, last_used_at FROM passkeys WHERE user_id = ? ORDER BY created_at DESC LIMIT 20'
    )
    .all(userId) as Array<{
    id: string;
    credential_id: string;
    public_key: string;
    counter: number;
    transports?: string | null;
    name: string;
    created_at: string;
    last_used_at?: string | null;
  }>;

  const passwordHash = userRow?.password_hash?.trim() || null;
  if (!passwordHash && pkRows.length === 0 && !secRow?.passkeys_updated_at && !secRow?.password_updated_at) {
    return null;
  }

  const passwordHashEnc = passwordHash ? encryptVaultBlob(passwordHash) : null;
  const passwordUpdatedAt = secRow?.password_updated_at || (passwordHash ? userRow?.updated_at || new Date().toISOString() : null);

  const passkeysList: PasskeyVaultRecord[] = pkRows.map((r) => {
    let transports: string[] = [];
    try {
      if (r.transports) {
        const parsed = JSON.parse(r.transports);
        if (Array.isArray(parsed)) transports = parsed.map(String);
      }
    } catch {}
    return {
      id: r.id,
      credentialId: r.credential_id,
      publicKey: r.public_key,
      counter: Number(r.counter || 0),
      transports,
      name: String(r.name || 'Passkey').slice(0, 64),
      createdAt: r.created_at,
      lastUsedAt: r.last_used_at || null
    };
  });

  const passkeysEnc = passkeysList.length > 0 ? encryptVaultBlob(JSON.stringify(passkeysList)) : null;
  const rawTs = Math.max(
    secRow?.password_updated_at ? Date.parse(secRow.password_updated_at) : 0,
    secRow?.passkeys_updated_at ? Date.parse(secRow.passkeys_updated_at) : 0,
    Date.now() - 1000
  );
  const safeMs = Number.isFinite(rawTs) ? Math.min(rawTs, Date.now() - 1000) : Date.now() - 1000;

  return {
    userId,
    passwordHashEnc,
    passwordUpdatedAt,
    passkeysEnc,
    passkeysCount: passkeysList.length,
    updatedAt: new Date(safeMs).toISOString()
  };
}

// ---------- STRICT ANTI-WIPE HYDRATE HELPERS ----------

export function applyTwoStepVaultIfNewerOrMissing(
  userId: string,
  cloudDoc: Record<string, any> | null | undefined,
  options?: { allowDisable?: boolean }
): boolean {
  if (!cloudDoc || (cloudDoc.userId && cloudDoc.userId !== userId)) return false;

  const existing = db
    .prepare('SELECT user_id, two_step_enabled, two_step_method, totp_secret_enc, updated_at FROM user_security WHERE user_id = ? LIMIT 1')
    .get(userId) as
    | {
        user_id?: string;
        two_step_enabled?: number;
        two_step_method?: string | null;
        totp_secret_enc?: string | null;
        updated_at?: string | null;
      }
    | undefined;

  const unusedLocal = Number(
    (
      db.prepare('SELECT COUNT(*) AS cnt FROM backup_codes WHERE user_id = ? AND used_at IS NULL').get(userId) as {
        cnt: number;
      }
    )?.cnt || 0
  );

  const cloudEnabled = Boolean(cloudDoc.enabled);
  const localEnabled = Boolean(existing?.two_step_enabled);
  const cloudHashes = Array.isArray(cloudDoc.backupCodeHashes) ? cloudDoc.backupCodeHashes.map(String) : [];
  const cloudMethod =
    cloudDoc.method === 'google' || cloudDoc.method === 'email' || cloudDoc.method === 'password' || cloudDoc.method === 'totp'
      ? cloudDoc.method
      : null;

  // ANTI-WIPE GUARD: never let a disabled/empty cloud doc turn OFF an enabled local 2-Step config
  if (localEnabled && !cloudEnabled && !options?.allowDisable) {
    return false;
  }

  const cloudUpdatedMs = cloudDoc.updatedAt ? Date.parse(String(cloudDoc.updatedAt)) : 0;
  const localUpdatedMs = existing?.updated_at ? Date.parse(String(existing.updated_at)) : 0;
  const isMissingLocal = !existing || (!localEnabled && cloudEnabled) || (unusedLocal === 0 && cloudHashes.length > 0);
  const isCloudNewer = Number.isFinite(cloudUpdatedMs) && cloudUpdatedMs > 0 && (!Number.isFinite(localUpdatedMs) || cloudUpdatedMs > localUpdatedMs + 500);

  if (!isMissingLocal && !isCloudNewer) {
    return false;
  }

  const now = cloudDoc.updatedAt ? String(cloudDoc.updatedAt) : new Date().toISOString();
  const nextTotpEnc =
    typeof cloudDoc.totpSecretEnc === 'string' && cloudDoc.totpSecretEnc.trim()
      ? cloudDoc.totpSecretEnc.trim()
      : existing?.totp_secret_enc || null;

  upsertUserSecurityPartial(userId, {
    two_step_enabled: cloudEnabled ? 1 : existing?.two_step_enabled && !options?.allowDisable ? 1 : 0,
    two_step_method: cloudMethod || existing?.two_step_method || (cloudEnabled ? 'email' : null),
    totp_secret_enc: nextTotpEnc,
    cloud_synced_at: new Date().toISOString(),
    updated_at: now
  });

  // Restore unused backup codes if cloud has hashes and local is missing or cloud is newer
  if (cloudHashes.length > 0 && (unusedLocal === 0 || isCloudNewer)) {
    let plainCodes: string[] = [];
    const decryptedList = decryptVaultBlob(typeof cloudDoc.backupCodesEnc === 'string' ? cloudDoc.backupCodesEnc : null);
    if (decryptedList) {
      try {
        const parsed = JSON.parse(decryptedList);
        if (Array.isArray(parsed)) plainCodes = parsed.map(String);
      } catch {}
    }

    db.prepare('DELETE FROM backup_codes WHERE user_id = ? AND used_at IS NULL').run(userId);
    const stmt = db.prepare(
      'INSERT INTO backup_codes (id, user_id, code_hash, code_enc, used_at, created_at) VALUES (?, ?, ?, ?, NULL, ?)'
    );
    for (let i = 0; i < cloudHashes.length && i < 10; i++) {
      const h = cloudHashes[i].trim();
      if (h.length < 16) continue;
      const plain = plainCodes[i] || '';
      const enc = plain ? encryptVaultBlob(plain) : null;
      stmt.run(generateId(), userId, h, enc, now);
    }
  }

  return true;
}

export function applyCredentialsVaultIfNewerOrMissing(
  userId: string,
  cloudDoc: Record<string, any> | null | undefined,
  options?: { allowPasskeyShrink?: boolean }
): boolean {
  if (!cloudDoc || (cloudDoc.userId && cloudDoc.userId !== userId)) return false;

  let changed = false;
  const userRow = db
    .prepare('SELECT password_hash FROM users WHERE id = ? LIMIT 1')
    .get(userId) as { password_hash?: string | null } | undefined;
  const secRow = db
    .prepare('SELECT password_updated_at, passkeys_updated_at FROM user_security WHERE user_id = ? LIMIT 1')
    .get(userId) as { password_updated_at?: string | null; passkeys_updated_at?: string | null } | undefined;

  // 1) Password hash recovery (ANTI-WIPE: never clear a local password hash!)
  const cloudPwHash = decryptVaultBlob(typeof cloudDoc.passwordHashEnc === 'string' ? cloudDoc.passwordHashEnc : null);
  const cloudPwAt = typeof cloudDoc.passwordUpdatedAt === 'string' ? cloudDoc.passwordUpdatedAt : null;
  const cloudPwMs = cloudPwAt ? Date.parse(cloudPwAt) : 0;
  const localPwMs = secRow?.password_updated_at ? Date.parse(secRow.password_updated_at) : 0;

  if (cloudPwHash && (!userRow?.password_hash || (Number.isFinite(cloudPwMs) && cloudPwMs > localPwMs + 500))) {
    db.prepare('UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?').run(
      cloudPwHash,
      cloudPwAt || new Date().toISOString(),
      userId
    );
    upsertUserSecurityPartial(userId, {
      password_updated_at: cloudPwAt || new Date().toISOString(),
      credentials_cloud_synced_at: new Date().toISOString()
    });
    changed = true;
  }

  // 2) Passkeys recovery (ANTI-WIPE: never shrink non-empty local passkeys unless explicitly allowed!)
  const decPasskeysStr = decryptVaultBlob(typeof cloudDoc.passkeysEnc === 'string' ? cloudDoc.passkeysEnc : null);
  if (decPasskeysStr) {
    try {
      const parsed = JSON.parse(decPasskeysStr) as PasskeyVaultRecord[];
      if (Array.isArray(parsed)) {
        const localPkRows = db
          .prepare('SELECT id, credential_id, counter, last_used_at FROM passkeys WHERE user_id = ?')
          .all(userId) as Array<{ id: string; credential_id: string; counter: number; last_used_at?: string | null }>;

        const shouldRestore =
          (parsed.length > 0 && localPkRows.length === 0) ||
          (parsed.length > localPkRows.length) ||
          (options?.allowPasskeyShrink && parsed.length < localPkRows.length);

        if (shouldRestore) {
          const existingByCred = new Map(localPkRows.map((r) => [r.credential_id, r]));
          const insertStmt = db.prepare(
            `INSERT OR REPLACE INTO passkeys (id, user_id, credential_id, public_key, counter, transports, name, created_at, last_used_at)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
          );
          if (options?.allowPasskeyShrink) {
            db.prepare('DELETE FROM passkeys WHERE user_id = ?').run(userId);
          }
          for (const pk of parsed.slice(0, 20)) {
            if (!pk?.credentialId || !pk?.publicKey) continue;
            const prev = existingByCred.get(pk.credentialId);
            insertStmt.run(
              pk.id || `pk_${generateId().replace(/-/g, '').slice(0, 12)}`,
              userId,
              pk.credentialId,
              pk.publicKey,
              Math.max(Number(pk.counter || 0), Number(prev?.counter || 0)),
              JSON.stringify(Array.isArray(pk.transports) ? pk.transports : []),
              String(pk.name || 'Passkey').slice(0, 64),
              pk.createdAt || new Date().toISOString(),
              pk.lastUsedAt || prev?.last_used_at || null
            );
          }
          upsertUserSecurityPartial(userId, {
            passkeys_updated_at: cloudDoc.updatedAt ? String(cloudDoc.updatedAt) : new Date().toISOString(),
            credentials_cloud_synced_at: new Date().toISOString()
          });
          changed = true;
        }
      }
    } catch {}
  }

  return changed;
}

// ---------- RESTORE-BEFORE-READ & PERSIST HELPERS ----------

export async function restoreTwoStepFromFirestoreIfMissing(
  userId: string,
  callerIdToken?: string | null
): Promise<boolean> {
  const tok = callerIdToken || getCachedSessionFirebaseToken(userId);
  const doc = await getFirestoreDoc(`users/${encodeURIComponent(userId)}/security`, 'two_step', tok);
  if (!doc) return false;
  return applyTwoStepVaultIfNewerOrMissing(userId, doc);
}

export async function restoreCredentialsFromFirestoreIfMissing(
  userId: string,
  callerIdToken?: string | null
): Promise<boolean> {
  const tok = callerIdToken || getCachedSessionFirebaseToken(userId);
  const doc = await getFirestoreDoc(`users/${encodeURIComponent(userId)}/security`, 'credentials', tok);
  if (!doc) return false;
  return applyCredentialsVaultIfNewerOrMissing(userId, doc);
}

export async function persistTwoStepToFirestore(
  userId: string,
  callerIdToken?: string | null,
  options?: { explicitDisable?: boolean }
): Promise<TwoStepVaultDoc | null> {
  const doc = buildTwoStepVaultDoc(userId);
  if (!doc) return null;
  const tok = callerIdToken || getCachedSessionFirebaseToken(userId);

  // ANTI-WIPE: check remote state before writing empty/disabled doc
  if (!doc.enabled && !options?.explicitDisable && doc.backupCodeHashes.length === 0) {
    const remote = await getFirestoreDoc(`users/${encodeURIComponent(userId)}/security`, 'two_step', tok);
    if (remote?.enabled || (Array.isArray(remote?.backupCodeHashes) && remote.backupCodeHashes.length > 0)) {
      applyTwoStepVaultIfNewerOrMissing(userId, remote);
      return buildTwoStepVaultDoc(userId);
    }
  }

  const ok = await mirrorFirestoreDoc(
    `users/${encodeURIComponent(userId)}/security`,
    'two_step',
    {
      ...doc,
      updatedAt: new Date(Date.parse(doc.updatedAt))
    },
    tok
  );
  if (ok) {
    upsertUserSecurityPartial(userId, { cloud_synced_at: new Date().toISOString() });
  }
  return doc;
}

export async function persistCredentialsToFirestore(
  userId: string,
  callerIdToken?: string | null,
  options?: { explicitPasskeyDelete?: boolean }
): Promise<CredentialsVaultDoc | null> {
  const doc = buildCredentialsVaultDoc(userId);
  if (!doc) return null;
  const tok = callerIdToken || getCachedSessionFirebaseToken(userId);

  // ANTI-WIPE: never overwrite existing remote password/passkeys with empty local state
  if (!doc.passwordHashEnc && doc.passkeysCount === 0 && !options?.explicitPasskeyDelete) {
    const remote = await getFirestoreDoc(`users/${encodeURIComponent(userId)}/security`, 'credentials', tok);
    if (remote?.passwordHashEnc || (typeof remote?.passkeysCount === 'number' && remote.passkeysCount > 0)) {
      applyCredentialsVaultIfNewerOrMissing(userId, remote);
      return buildCredentialsVaultDoc(userId);
    }
  }

  const ok = await mirrorFirestoreDoc(
    `users/${encodeURIComponent(userId)}/security`,
    'credentials',
    {
      ...doc,
      updatedAt: new Date(Date.parse(doc.updatedAt))
    },
    tok
  );
  if (ok) {
    upsertUserSecurityPartial(userId, { credentials_cloud_synced_at: new Date().toISOString() });
  }
  return doc;
}
