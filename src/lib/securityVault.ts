import { doc, getDoc, setDoc, Timestamp } from 'firebase/firestore';
import { apiRequest } from './api';
import { firebaseAuth, firestoreDb } from './firebase';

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
  method: TwoStepMethod;
  totpSecretEnc: string | null;
  backupCodeHashes: string[];
  backupCodesEnc: string | null;
  updatedAt: string;
}

export interface CredentialsVaultDoc {
  userId: string;
  passwordHashEnc: string | null;
  passwordUpdatedAt: string | null;
  passkeysEnc: string | null;
  passkeysCount: number;
  updatedAt: string;
}

export interface AlertPreferences {
  newDeviceAlerts: boolean;
  securityEmails: boolean;
  suspiciousLoginAlerts: boolean;
}

export interface SecurityVaultSyncResponse {
  ok?: boolean;
  twoStepEnabled: boolean;
  twoStepMethod: TwoStepMethod | null;
  hasTotpSecret?: boolean;
  unusedBackupCodes: number;
  hasRevealableCodes?: boolean;
  unreadAlertsCount: number;
  passkeys: Array<{
    id: string;
    name: string;
    created_at: string;
    last_used_at?: string | null;
  }>;
  alerts: Array<{
    id: string;
    type?: string;
    title: string;
    detail: string;
    device_label?: string | null;
    city?: string | null;
    created_at: string;
    read_at?: string | null;
  }>;
  hasPassword: boolean;
  passwordUpdatedAt?: string | null;
  linkedProviders?: string[];
  createdAt?: string | null;
  saveLoginInfo?: boolean;
  alertPrefs?: AlertPreferences;
  twoStepVault?: TwoStepVaultDoc | null;
  credentialsVault?: CredentialsVaultDoc | null;
}

function toSafeIso(value: unknown): string {
  if (!value) return new Date(Date.now() - 1500).toISOString();
  if (typeof value === 'string') {
    const ms = Date.parse(value);
    return Number.isFinite(ms) ? new Date(ms).toISOString() : new Date(Date.now() - 1500).toISOString();
  }
  if (typeof (value as { toDate?: () => Date })?.toDate === 'function') {
    return (value as { toDate: () => Date }).toDate().toISOString();
  }
  return new Date(Date.now() - 1500).toISOString();
}

function toClampedTimestamp(iso: string | null | undefined): Timestamp {
  const maxAllowed = Date.now() - 1500;
  const parsed = iso ? Date.parse(iso) : maxAllowed;
  const safeMs = Number.isFinite(parsed) ? Math.min(parsed, maxAllowed) : maxAllowed;
  return Timestamp.fromMillis(Math.max(0, safeMs));
}

function isTwoStepDocPopulated(d: Partial<TwoStepVaultDoc> | null | undefined): boolean {
  if (!d) return false;
  return Boolean(
    d.enabled ||
      d.totpSecretEnc ||
      (Array.isArray(d.backupCodeHashes) && d.backupCodeHashes.length > 0) ||
      d.backupCodesEnc
  );
}

function isCredentialsDocPopulated(d: Partial<CredentialsVaultDoc> | null | undefined): boolean {
  if (!d) return false;
  return Boolean(d.passwordHashEnc || (Number(d.passkeysCount || 0) > 0) || d.passkeysEnc);
}

function getActiveFirebaseUid(): string | null {
  try {
    return firebaseAuth.currentUser?.uid || null;
  } catch {
    return null;
  }
}

export async function readTwoStepVaultDoc(uid?: string | null): Promise<TwoStepVaultDoc | null> {
  const targetUid = uid || getActiveFirebaseUid();
  if (!targetUid) return null;
  try {
    const snap = await getDoc(doc(firestoreDb, 'users', targetUid, 'security', 'two_step'));
    if (!snap.exists()) return null;
    const raw = snap.data() as Record<string, unknown>;
    const methodRaw = String(raw.method || 'email');
    const method: TwoStepMethod =
      methodRaw === 'google' || methodRaw === 'email' || methodRaw === 'password' || methodRaw === 'totp'
        ? methodRaw
        : 'email';
    return {
      userId: String(raw.userId || targetUid),
      enabled: Boolean(raw.enabled),
      method,
      totpSecretEnc: raw.totpSecretEnc ? String(raw.totpSecretEnc) : null,
      backupCodeHashes: Array.isArray(raw.backupCodeHashes)
        ? raw.backupCodeHashes.map((h) => String(h))
        : [],
      backupCodesEnc: raw.backupCodesEnc ? String(raw.backupCodesEnc) : null,
      updatedAt: toSafeIso(raw.updatedAt)
    };
  } catch {
    return null;
  }
}

export async function readCredentialsVaultDoc(uid?: string | null): Promise<CredentialsVaultDoc | null> {
  const targetUid = uid || getActiveFirebaseUid();
  if (!targetUid) return null;
  try {
    const snap = await getDoc(doc(firestoreDb, 'users', targetUid, 'security', 'credentials'));
    if (!snap.exists()) return null;
    const raw = snap.data() as Record<string, unknown>;
    return {
      userId: String(raw.userId || targetUid),
      passwordHashEnc: raw.passwordHashEnc ? String(raw.passwordHashEnc) : null,
      passwordUpdatedAt: raw.passwordUpdatedAt ? toSafeIso(raw.passwordUpdatedAt) : null,
      passkeysEnc: raw.passkeysEnc ? String(raw.passkeysEnc) : null,
      passkeysCount: Number(raw.passkeysCount || 0),
      updatedAt: toSafeIso(raw.updatedAt)
    };
  } catch {
    return null;
  }
}

/**
 * Writes the encrypted Two-Step vault document to Firestore with strict
 * Anti-Wipe protection: never overwrites a populated cloud document with an
 * empty/default payload unless explicitly requested by a verified action.
 */
export async function writeTwoStepVaultDoc(
  vault: TwoStepVaultDoc | null | undefined,
  opts?: { allowDisable?: boolean }
): Promise<boolean> {
  const uid = getActiveFirebaseUid();
  if (!uid || !vault) return false;
  try {
    const ref = doc(firestoreDb, 'users', uid, 'security', 'two_step');
    const existing = await readTwoStepVaultDoc(uid);
    if (existing && isTwoStepDocPopulated(existing) && !isTwoStepDocPopulated(vault) && !opts?.allowDisable) {
      return false;
    }
    const existingMs = existing ? Date.parse(existing.updatedAt) : 0;
    const incomingMs = Date.parse(vault.updatedAt);
    if (existing && !opts?.allowDisable && existingMs > incomingMs && existing.enabled && !vault.enabled) {
      return false;
    }

    const payload: Record<string, unknown> = {
      userId: uid,
      enabled: Boolean(vault.enabled),
      method: vault.method,
      totpSecretEnc: vault.totpSecretEnc ?? null,
      backupCodeHashes: Array.isArray(vault.backupCodeHashes) ? vault.backupCodeHashes : [],
      backupCodesEnc: vault.backupCodesEnc ?? null,
      updatedAt: toClampedTimestamp(vault.updatedAt)
    };
    await setDoc(ref, payload, { merge: false });
    return true;
  } catch {
    return false;
  }
}

/**
 * Writes the encrypted Credentials vault document (password hash + passkeys)
 * to Firestore with strict Anti-Wipe protection.
 */
export async function writeCredentialsVaultDoc(
  vault: CredentialsVaultDoc | null | undefined,
  opts?: { explicitPasskeyDelete?: boolean }
): Promise<boolean> {
  const uid = getActiveFirebaseUid();
  if (!uid || !vault) return false;
  try {
    const ref = doc(firestoreDb, 'users', uid, 'security', 'credentials');
    const existing = await readCredentialsVaultDoc(uid);
    if (
      existing &&
      isCredentialsDocPopulated(existing) &&
      !isCredentialsDocPopulated(vault) &&
      !opts?.explicitPasskeyDelete
    ) {
      return false;
    }
    if (existing?.passwordHashEnc && !vault.passwordHashEnc) {
      return false;
    }
    if (existing && existing.passkeysCount > vault.passkeysCount && !opts?.explicitPasskeyDelete) {
      return false;
    }

    const payload: Record<string, unknown> = {
      userId: uid,
      passwordHashEnc: vault.passwordHashEnc ?? null,
      passwordUpdatedAt: vault.passwordUpdatedAt ? toClampedTimestamp(vault.passwordUpdatedAt) : null,
      passkeysEnc: vault.passkeysEnc ?? null,
      passkeysCount: Math.max(0, Math.floor(Number(vault.passkeysCount || 0))),
      updatedAt: toClampedTimestamp(vault.updatedAt)
    };
    await setDoc(ref, payload, { merge: false });
    return true;
  } catch {
    return false;
  }
}

export async function persistVaultDocsFromResponse(
  res: { twoStepVault?: TwoStepVaultDoc | null; credentialsVault?: CredentialsVaultDoc | null } | null | undefined,
  opts?: { allowDisable?: boolean; explicitPasskeyDelete?: boolean }
): Promise<void> {
  if (!res) return;
  const tasks: Array<Promise<boolean>> = [];
  if (res.twoStepVault) {
    tasks.push(writeTwoStepVaultDoc(res.twoStepVault, { allowDisable: opts?.allowDisable }));
  }
  if (res.credentialsVault) {
    tasks.push(writeCredentialsVaultDoc(res.credentialsVault, { explicitPasskeyDelete: opts?.explicitPasskeyDelete }));
  }
  if (tasks.length > 0) {
    await Promise.allSettled(tasks);
  }
}

/**
 * Bidirectional anti-wipe sync between Firestore Cloud Vault and Render SQLite.
 * Ensures 2-Step Verification, Password, Passkeys, and Backup Codes survive
 * redeploys, server restarts, refreshes, and logouts without resetting.
 */
export async function syncSecurityVaultWithServer(): Promise<SecurityVaultSyncResponse> {
  const uid = getActiveFirebaseUid();
  const [twoStepPayload, credentialsPayload] = uid
    ? await Promise.all([readTwoStepVaultDoc(uid), readCredentialsVaultDoc(uid)])
    : [null, null];

  const hasLocalVaults = Boolean(twoStepPayload || credentialsPayload);

  let serverRes: SecurityVaultSyncResponse;
  if (hasLocalVaults) {
    serverRes = await apiRequest<SecurityVaultSyncResponse>('/api/security/vault/sync', {
      method: 'POST',
      body: {
        twoStepPayload,
        credentialsPayload
      }
    });
  } else {
    serverRes = await apiRequest<SecurityVaultSyncResponse>('/api/security/state');
  }

  // Push back to Firestore if server holds newer or missing populated vault data.
  if (uid) {
    const serverTs = serverRes.twoStepVault;
    if (serverTs) {
      const needPushTs =
        (!twoStepPayload && isTwoStepDocPopulated(serverTs)) ||
        (twoStepPayload &&
          isTwoStepDocPopulated(serverTs) &&
          Date.parse(serverTs.updatedAt) > Date.parse(twoStepPayload.updatedAt));
      if (needPushTs) {
        await writeTwoStepVaultDoc(serverTs);
      }
    }

    const serverCr = serverRes.credentialsVault;
    if (serverCr) {
      const needPushCr =
        (!credentialsPayload && isCredentialsDocPopulated(serverCr)) ||
        (credentialsPayload &&
          isCredentialsDocPopulated(serverCr) &&
          Date.parse(serverCr.updatedAt) > Date.parse(credentialsPayload.updatedAt));
      if (needPushCr) {
        await writeCredentialsVaultDoc(serverCr);
      }
    }
  }

  return serverRes;
}

export async function getActiveFirebaseIdTokenHeader(): Promise<Record<string, string>> {
  try {
    const token = await firebaseAuth.currentUser?.getIdToken();
    return token ? { 'x-firebase-id-token': token } : {};
  } catch {
    return {};
  }
}
