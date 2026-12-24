import { Router } from 'express';
import crypto from 'node:crypto';
import {
  generateRegistrationOptions,
  verifyRegistrationResponse,
  type AuthenticatorTransportFuture
} from '@simplewebauthn/server';
import { db, findUserById, generateId, getProfileById, hashPassword, verifyPassword } from '../db';
import {
  buildStepUpOtpEmailHtml,
  buildVerificationLinkEmailHtml,
  checkOtpRateLimit,
  getVerificationStatus,
  hashOtpCode,
  isDailyOtpQuotaExceeded,
  issueLinkModeToken,
  OTP_CONSTANTS,
  recordOtpSendEvent,
  resolvePublicBaseUrl,
  sendTransactionalEmail,
  verifyOtpHash
} from '../email';
import { extractCallerFirebaseToken } from '../firestoreBridge';
import { nowIso, requireAuth, type AuthedRequest } from '../middleware';
import {
  applyCredentialsVaultIfNewerOrMissing,
  applyTwoStepVaultIfNewerOrMissing,
  buildCredentialsVaultDoc,
  buildTwoStepVaultDoc,
  cacheSessionFirebaseToken,
  decryptVaultBlob,
  encryptVaultBlob,
  getPlainTotpSecret,
  issueStepUpToken,
  persistCredentialsToFirestore,
  persistTwoStepToFirestore,
  restoreCredentialsFromFirestoreIfMissing,
  restoreTwoStepFromFirestoreIfMissing,
  upsertUserSecurityPartial,
  verifyStepUpToken,
  type StepUpAction,
  type TwoStepMethod
} from '../securityVault';
import { resolveWebAuthnContext } from '../webauthn';
import { verifyTotp } from './authRoutes';

export const securityVaultRouter = Router();

const VALID_STEP_UP_ACTIONS = new Set<StepUpAction>([
  'two_step_off',
  'set_password',
  'passkey_add',
  'passkey_remove',
  'backup_codes_regen',
  'backup_codes_reveal'
]);

function generateBase32Secret(byteLen = 20): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const buf = crypto.randomBytes(byteLen);
  let bits = '';
  for (const b of buf) bits += b.toString(2).padStart(8, '0');
  let out = '';
  for (let i = 0; i + 5 <= bits.length; i += 5) {
    out += alphabet[parseInt(bits.slice(i, i + 5), 2)];
  }
  return out;
}

function getCallerToken(req: AuthedRequest): string | null {
  const tok = extractCallerFirebaseToken(req);
  if (tok && req.authUser?.id) {
    cacheSessionFirebaseToken(req.authUser.id, tok);
  }
  return tok;
}

function readUserSecurityPrefs(userId: string): {
  saveLoginInfo: boolean;
  alertPrefs: {
    newDeviceAlerts: boolean;
    securityEmails: boolean;
    suspiciousLoginAlerts: boolean;
  };
} {
  const row = db
    .prepare('SELECT value FROM app_settings WHERE key = ? LIMIT 1')
    .get(`user_sec_prefs_${userId}`) as { value?: string } | undefined;
  if (row?.value) {
    try {
      const p = JSON.parse(row.value);
      return {
        saveLoginInfo: p.saveLoginInfo !== false,
        alertPrefs: {
          newDeviceAlerts: p.alertPrefs?.newDeviceAlerts !== false,
          securityEmails: p.alertPrefs?.securityEmails !== false,
          suspiciousLoginAlerts: p.alertPrefs?.suspiciousLoginAlerts !== false
        }
      };
    } catch {}
  }
  return {
    saveLoginInfo: true,
    alertPrefs: {
      newDeviceAlerts: true,
      securityEmails: true,
      suspiciousLoginAlerts: true
    }
  };
}

function buildSecurityStatePayload(userId: string) {
  const userRow = findUserById(userId);
  const sec = db.prepare('SELECT * FROM user_security WHERE user_id = ?').get(userId) as
    | {
        two_step_enabled: number;
        two_step_method: string | null;
        totp_secret_enc?: string | null;
        password_updated_at?: string | null;
        passkeys_updated_at?: string | null;
        cloud_synced_at?: string | null;
        credentials_cloud_synced_at?: string | null;
      }
    | undefined;
  const passkeys = db
    .prepare('SELECT id, name, created_at, last_used_at FROM passkeys WHERE user_id = ? ORDER BY created_at DESC')
    .all(userId);
  const alerts = db
    .prepare('SELECT * FROM security_alerts WHERE user_id = ? ORDER BY created_at DESC LIMIT 30')
    .all(userId) as Array<{ id: string; read_at?: string | null }>;
  const unreadAlertsCount = Number(
    (
      db
        .prepare('SELECT COUNT(*) as cnt FROM security_alerts WHERE user_id = ? AND read_at IS NULL')
        .get(userId) as { cnt: number }
    )?.cnt || 0
  );
  const unusedBackupCodes = Number(
    (
      db
        .prepare('SELECT COUNT(*) as cnt FROM backup_codes WHERE user_id = ? AND used_at IS NULL')
        .get(userId) as { cnt: number }
    )?.cnt || 0
  );
  const hasRevealableCodes = Number(
    (
      db
        .prepare('SELECT COUNT(*) as cnt FROM backup_codes WHERE user_id = ? AND used_at IS NULL AND code_enc IS NOT NULL AND code_enc != ""')
        .get(userId) as { cnt: number }
    )?.cnt || 0
  ) > 0;

  let meta: Record<string, any> = {};
  try {
    meta = userRow?.user_metadata ? JSON.parse(userRow.user_metadata) : {};
  } catch {}
  const linkedProviders: string[] = [];
  if (meta.provider === 'google' || meta.providers?.includes?.('google')) linkedProviders.push('google');
  if (userRow?.password_hash || meta.provider === 'email' || meta.providers?.includes?.('password')) {
    if (!linkedProviders.includes('password')) linkedProviders.push('password');
  }
  if (linkedProviders.length === 0 && userRow?.email) linkedProviders.push(meta.provider || 'email');

  const prefs = readUserSecurityPrefs(userId);
  const twoStepVault = buildTwoStepVaultDoc(userId);
  const credentialsVault = buildCredentialsVaultDoc(userId);

  return {
    ok: true,
    twoStepEnabled: Boolean(sec?.two_step_enabled),
    twoStepMethod: sec?.two_step_method || null,
    hasTotpSecret: Boolean(sec?.totp_secret_enc),
    unusedBackupCodes,
    backupCodesCount: unusedBackupCodes,
    hasRevealableCodes,
    unreadAlertsCount,
    passkeys,
    alerts,
    hasPassword: Boolean(userRow?.password_hash),
    passwordUpdatedAt: sec?.password_updated_at || null,
    linkedProviders,
    createdAt: userRow?.created_at || null,
    saveLoginInfo: prefs.saveLoginInfo,
    alertPrefs: prefs.alertPrefs,
    cloudSyncedAt: sec?.cloud_synced_at || null,
    credentialsCloudSyncedAt: sec?.credentials_cloud_synced_at || null,
    twoStepVault,
    credentialsVault
  };
}

function recordSecurityAlert(userId: string, type: string, title: string, detail: string) {
  db.prepare(
    `INSERT INTO security_alerts (id, user_id, type, title, detail, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), userId, type, title, detail, nowIso());
}

// ---------- RESTORE-BEFORE-READ ENDPOINTS ----------

securityVaultRouter.get('/security/state', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await Promise.all([
    restoreTwoStepFromFirestoreIfMissing(me, tok),
    restoreCredentialsFromFirestoreIfMissing(me, tok)
  ]);
  res.json(buildSecurityStatePayload(me));
});

securityVaultRouter.get('/security/two-step', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await restoreTwoStepFromFirestoreIfMissing(me, tok);
  const s = buildSecurityStatePayload(me);
  res.json({
    ok: true,
    enabled: s.twoStepEnabled,
    twoStepEnabled: s.twoStepEnabled,
    method: s.twoStepMethod,
    twoStepMethod: s.twoStepMethod,
    hasTotpSecret: s.hasTotpSecret,
    unusedBackupCodes: s.unusedBackupCodes,
    twoStepVault: s.twoStepVault
  });
});

securityVaultRouter.get('/security/passkeys', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await restoreCredentialsFromFirestoreIfMissing(me, tok);
  const s = buildSecurityStatePayload(me);
  res.json({
    ok: true,
    passkeys: s.passkeys,
    credentialsVault: s.credentialsVault
  });
});

securityVaultRouter.get('/security/backup-codes', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await restoreTwoStepFromFirestoreIfMissing(me, tok);
  const s = buildSecurityStatePayload(me);
  res.json({
    ok: true,
    unusedBackupCodes: s.unusedBackupCodes,
    backupCodesCount: s.unusedBackupCodes,
    hasRevealableCodes: s.hasRevealableCodes,
    twoStepVault: s.twoStepVault
  });
});

// ---------- BIDIRECTIONAL ANTI-WIPE CLOUD VAULT SYNC ----------

securityVaultRouter.post('/security/vault/sync', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  const twoStepPayload = req.body?.twoStepPayload;
  const credentialsPayload = req.body?.credentialsPayload;

  if (twoStepPayload && typeof twoStepPayload === 'object') {
    applyTwoStepVaultIfNewerOrMissing(me, twoStepPayload);
  }
  if (credentialsPayload && typeof credentialsPayload === 'object') {
    applyCredentialsVaultIfNewerOrMissing(me, credentialsPayload);
  }

  await Promise.all([
    restoreTwoStepFromFirestoreIfMissing(me, tok),
    restoreCredentialsFromFirestoreIfMissing(me, tok)
  ]);

  res.json(buildSecurityStatePayload(me));
});

// ---------- PREFERENCES & ALERTS ----------

securityVaultRouter.patch('/security/preferences', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const current = readUserSecurityPrefs(me);
  const next = {
    saveLoginInfo:
      req.body?.saveLoginInfo !== undefined ? Boolean(req.body.saveLoginInfo) : current.saveLoginInfo,
    alertPrefs: {
      newDeviceAlerts:
        req.body?.alertPrefs?.newDeviceAlerts !== undefined
          ? Boolean(req.body.alertPrefs.newDeviceAlerts)
          : current.alertPrefs.newDeviceAlerts,
      securityEmails:
        req.body?.alertPrefs?.securityEmails !== undefined
          ? Boolean(req.body.alertPrefs.securityEmails)
          : current.alertPrefs.securityEmails,
      suspiciousLoginAlerts:
        req.body?.alertPrefs?.suspiciousLoginAlerts !== undefined
          ? Boolean(req.body.alertPrefs.suspiciousLoginAlerts)
          : current.alertPrefs.suspiciousLoginAlerts
    }
  };
  db.prepare(
    `INSERT INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_by = excluded.updated_by, updated_at = excluded.updated_at`
  ).run(`user_sec_prefs_${me}`, JSON.stringify(next), me, nowIso());
  res.json({ ok: true, ...next });
});

securityVaultRouter.post('/security/alerts/:id/read', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('UPDATE security_alerts SET read_at = ? WHERE id = ? AND user_id = ? AND read_at IS NULL').run(
    nowIso(),
    String(req.params.id),
    req.authUser!.id
  );
  res.json({ ok: true });
});

securityVaultRouter.post('/security/alerts/read-all', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('UPDATE security_alerts SET read_at = ? WHERE user_id = ? AND read_at IS NULL').run(
    nowIso(),
    req.authUser!.id
  );
  res.json({ ok: true });
});

// ---------- STEP-UP VERIFICATION FLOW (PASSWORD / GOOGLE / EMAIL OTP / LINK) ----------

function resolveStepUpAction(raw: unknown): StepUpAction {
  const s = String(raw || 'two_step_off').trim() as StepUpAction;
  return VALID_STEP_UP_ACTIONS.has(s) ? s : 'two_step_off';
}

securityVaultRouter.post('/security/step-up', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await restoreCredentialsFromFirestoreIfMissing(me, tok);
  const user = findUserById(me)!;
  const action = resolveStepUpAction(req.body?.action);
  const password = String(req.body?.password || '');

  if (!user.password_hash) {
    // Allow session confirmation only when explicitly opting in for non-password accounts without popup
    const stepUpToken = issueStepUpToken(me, action);
    res.json({ ok: true, method: 'oauth_session', action, stepUpToken });
    return;
  }
  if (!password || !verifyPassword(password, user.password_hash)) {
    res.status(401).json({ error: 'Incorrect current password' });
    return;
  }
  const stepUpToken = issueStepUpToken(me, action);
  res.json({ ok: true, method: 'password', action, stepUpToken });
});

securityVaultRouter.post('/security/step-up/google', requireAuth, async (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const action = resolveStepUpAction(req.body?.action);
  const reauthEmail = String(req.body?.email || '').trim().toLowerCase();
  const reauthUid = String(req.body?.uid || '').trim();
  const idToken = String(req.body?.idToken || '').trim();

  if (!reauthEmail || reauthEmail !== user.email.toLowerCase()) {
    res.status(403).json({
      error: `Please confirm with the same Google account (${user.email}).`
    });
    return;
  }
  if (idToken) {
    // Cache fresh Firebase ID token for Firestore Vault sync
    cacheSessionFirebaseToken(user.id, idToken);
  }
  if (!reauthUid && !idToken) {
    res.status(400).json({ error: 'Google re-authentication proof is required.' });
    return;
  }

  const stepUpToken = issueStepUpToken(user.id, action);
  res.json({ ok: true, method: 'google', action, stepUpToken });
});

async function handleStepUpSendOtp(req: AuthedRequest, res: any) {
  const user = req.authUser!;
  const action = resolveStepUpAction(req.body?.action);
  const email = user.email.toLowerCase();
  const purpose = `stepup_${action}`;

  const createLinkChallenge = async (sendEmailIfPossible: boolean) => {
    const challengeId = `sul_${generateId().replace(/-/g, '').slice(0, 18)}`;
    const secret = crypto.randomBytes(24).toString('hex');
    const secretHash = crypto.createHash('sha256').update(secret).digest('hex');
    const now = nowIso();
    const expiresAt = new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString();

    db.prepare(
      `INSERT INTO step_up_link_challenges (id, user_id, purpose, email, secret_hash, verified, expires_at, created_at)
       VALUES (?, ?, ?, ?, ?, 0, ?, ?)`
    ).run(challengeId, user.id, action, email, secretHash, expiresAt, now);

    const baseUrl = resolvePublicBaseUrl(req);
    const confirmUrl = `${baseUrl}/api/security/step-up/email-link/confirm?id=${encodeURIComponent(challengeId)}&s=${encodeURIComponent(secret)}`;
    let mailSent = false;
    if (sendEmailIfPossible) {
      const mailRes = await sendTransactionalEmail({
        to: email,
        subject: 'Confirm Sensitive Action — LiveConnect',
        text: `Confirm your LiveConnect security action by opening this link (valid ${OTP_CONSTANTS.ttlMinutes} min): ${confirmUrl}`,
        html: buildVerificationLinkEmailHtml(
          'Identity Confirmation',
          'Tap the button below to confirm your requested security change on LiveConnect.',
          'Confirm Security Action',
          confirmUrl,
          OTP_CONSTANTS.ttlMinutes
        )
      });
      mailSent = mailRes.ok;
    }

    return { challengeId, mailSent };
  };

  // Automatic switch when daily OTP quota reached or SMTP is not configured
  const status = getVerificationStatus(email, 'stepup');
  if (status.mode === 'verification_link' || isDailyOtpQuotaExceeded()) {
    const { challengeId } = await createLinkChallenge(false);
    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      delivery: 'verification_link',
      reason: status.limitReached ? 'daily_limit_reached' : 'smtp_unavailable',
      challengeId,
      linkChallengeId: challengeId,
      linkModeToken: issueLinkModeToken(email, 'stepup'),
      message: 'Daily OTP email limit reached. Use Email Verification Link or Google re-authentication to continue.'
    });
    return;
  }

  const rateLimit = checkOtpRateLimit(email, purpose);
  if (!rateLimit.allowed) {
    res.status(429).json({
      ok: false,
      error: rateLimit.error,
      retryAfterSeconds: rateLimit.retryAfterSeconds,
      reason: rateLimit.reason
    });
    return;
  }

  const otpCode = String(crypto.randomInt(100000, 999999));
  const otpHash = hashOtpCode(otpCode, email, purpose);
  const now = nowIso();
  const expiresAt = new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString();

  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, purpose);
  db.prepare(
    `INSERT INTO user_otps (id, email, otp_code, type, verified, attempts, expires_at, created_at)
     VALUES (?, ?, ?, ?, 0, 0, ?, ?)`
  ).run(generateId(), email, otpHash, purpose, expiresAt, now);

  const mailRes = await sendTransactionalEmail({
    to: email,
    subject: 'LiveConnect Security Verification Code',
    text: `Your LiveConnect security confirmation code is ${otpCode} (expires in ${OTP_CONSTANTS.ttlMinutes} minutes).`,
    html: buildStepUpOtpEmailHtml(otpCode, OTP_CONSTANTS.ttlMinutes, action.replace(/_/g, ' ')),
    countsTowardOtpQuota: true
  });

  if (mailRes.ok) {
    recordOtpSendEvent(email, purpose);
    const updatedStatus = getVerificationStatus(email, 'stepup');
    res.json({
      ok: true,
      success: true,
      mode: 'otp',
      email,
      delivery: 'smtp',
      provider: mailRes.provider,
      expiresInMinutes: OTP_CONSTANTS.ttlMinutes,
      remaining: updatedStatus.remaining
    });
    return;
  }

  // Fallback seamlessly to verification_link on quota exhaustion or unconfigured SMTP
  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, purpose);
  const { challengeId } = await createLinkChallenge(false);
  res.json({
    ok: true,
    success: true,
    mode: 'verification_link',
    email,
    delivery: 'verification_link',
    reason: mailRes.reason === 'quota_exceeded' ? 'daily_limit_reached' : 'smtp_unavailable',
    challengeId,
    linkChallengeId: challengeId,
    linkModeToken: issueLinkModeToken(email, 'stepup'),
    message:
      mailRes.reason === 'quota_exceeded'
        ? 'Daily SMTP OTP limit reached. Switched automatically to Email Verification Link.'
        : 'Email OTP temporarily unavailable. Switched automatically to Email Verification Link or Google re-auth.'
  });
}

securityVaultRouter.post('/security/step-up/email-otp', requireAuth, handleStepUpSendOtp);
securityVaultRouter.post('/auth/step-up/send-otp', requireAuth, handleStepUpSendOtp);

securityVaultRouter.post('/security/step-up/email-otp/verify', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const action = resolveStepUpAction(req.body?.action);
  const code = String(req.body?.code || '').replace(/\D/g, '').trim();
  const email = user.email.toLowerCase();
  const purpose = `stepup_${action}`;

  if (code.length !== 6) {
    res.status(400).json({ error: 'Enter the 6-digit verification code.' });
    return;
  }

  const row = db
    .prepare(
      `SELECT id, otp_code, attempts, expires_at FROM user_otps
       WHERE LOWER(email) = LOWER(?) AND type = ? AND verified = 0
       ORDER BY created_at DESC LIMIT 1`
    )
    .get(email, purpose) as { id: string; otp_code: string; attempts: number; expires_at: string } | undefined;

  if (!row || new Date(row.expires_at).getTime() < Date.now()) {
    res.status(400).json({ error: 'Verification code expired or not found. Request a new code.' });
    return;
  }
  if (Number(row.attempts || 0) >= OTP_CONSTANTS.maxAttempts) {
    db.prepare('DELETE FROM user_otps WHERE id = ?').run(row.id);
    res.status(429).json({ error: 'Maximum verification attempts reached (5). Please request a new code.' });
    return;
  }
  if (!verifyOtpHash(code, row.otp_code, email, purpose)) {
    const nextAttempts = Number(row.attempts || 0) + 1;
    if (nextAttempts >= OTP_CONSTANTS.maxAttempts) {
      db.prepare('DELETE FROM user_otps WHERE id = ?').run(row.id);
      res.status(429).json({ error: 'Too many invalid attempts. Please request a new code.' });
      return;
    }
    db.prepare('UPDATE user_otps SET attempts = ? WHERE id = ?').run(nextAttempts, row.id);
    res.status(400).json({
      error: `Invalid verification code. ${OTP_CONSTANTS.maxAttempts - nextAttempts} attempt(s) remaining.`
    });
    return;
  }

  db.prepare('DELETE FROM user_otps WHERE id = ?').run(row.id);
  const stepUpToken = issueStepUpToken(user.id, action);
  res.json({ ok: true, method: 'email_otp', action, stepUpToken });
});

securityVaultRouter.post('/security/step-up/email-link', requireAuth, async (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const action = resolveStepUpAction(req.body?.action);
  const challengeId = `sul_${generateId().replace(/-/g, '').slice(0, 18)}`;
  const secret = crypto.randomBytes(24).toString('hex');
  const secretHash = crypto.createHash('sha256').update(secret).digest('hex');
  const now = nowIso();
  const expiresAt = new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString();

  db.prepare(
    `INSERT INTO step_up_link_challenges (id, user_id, purpose, email, secret_hash, verified, expires_at, created_at)
     VALUES (?, ?, ?, ?, ?, 0, ?, ?)`
  ).run(challengeId, user.id, action, user.email.toLowerCase(), secretHash, expiresAt, now);

  const baseUrl = resolvePublicBaseUrl(req);
  const confirmUrl = `${baseUrl}/api/security/step-up/email-link/confirm?id=${encodeURIComponent(challengeId)}&s=${encodeURIComponent(secret)}`;

  const mailRes = await sendTransactionalEmail({
    to: user.email,
    subject: 'Confirm Sensitive Action — LiveConnect',
    text: `Confirm your LiveConnect security action by opening this link (valid ${OTP_CONSTANTS.ttlMinutes} min): ${confirmUrl}`,
    html: buildVerificationLinkEmailHtml(
      'Identity Confirmation',
      'Click the button below to approve your requested security change on LiveConnect.',
      'Confirm Security Action',
      confirmUrl,
      OTP_CONSTANTS.ttlMinutes
    )
  });

  res.json({
    ok: true,
    challengeId,
    linkChallengeId: challengeId,
    mode: 'verification_link',
    delivery: mailRes.ok ? 'smtp' : 'firebase_link_fallback',
    linkModeToken: issueLinkModeToken(user.email, 'stepup'),
    message: mailRes.ok
      ? `Verification link sent to ${user.email}. Click it and this window will continue automatically.`
      : 'Use the Google re-authentication or Firebase email verification option to confirm your identity.'
  });
});

securityVaultRouter.get('/security/step-up/email-link/confirm', (req, res) => {
  const id = String(req.query.id || '').trim();
  const secret = String(req.query.s || '').trim();
  const secretHash = crypto.createHash('sha256').update(secret).digest('hex');

  const row = db
    .prepare('SELECT id, expires_at, secret_hash FROM step_up_link_challenges WHERE id = ? LIMIT 1')
    .get(id) as { id: string; expires_at: string; secret_hash: string } | undefined;

  if (!row || row.secret_hash !== secretHash || new Date(row.expires_at).getTime() < Date.now()) {
    res.status(400).send('<html><body style="font-family:sans-serif;padding:40px;text-align:center"><h2>Link expired or invalid</h2><p>Return to LiveConnect and request a new verification link.</p></body></html>');
    return;
  }

  db.prepare('UPDATE step_up_link_challenges SET verified = 1 WHERE id = ?').run(id);
  res.send('<html><body style="font-family:sans-serif;padding:40px;text-align:center"><h2 style="color:#16a34a">Identity Confirmed</h2><p>You can close this tab and return to LiveConnect — it will continue automatically.</p></body></html>');
});

securityVaultRouter.get('/security/step-up/email-link/status', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const challengeId = String(req.query.challengeId || '').trim();
  const row = db
    .prepare('SELECT id, user_id, purpose, verified, expires_at FROM step_up_link_challenges WHERE id = ? AND user_id = ? LIMIT 1')
    .get(challengeId, user.id) as
    | { id: string; user_id: string; purpose: string; verified: number; expires_at: string }
    | undefined;

  if (!row) {
    res.status(404).json({ ok: false, error: 'Verification challenge not found.' });
    return;
  }
  if (new Date(row.expires_at).getTime() < Date.now()) {
    res.json({ ok: true, status: 'expired' });
    return;
  }
  if (!row.verified) {
    res.json({ ok: true, status: 'pending' });
    return;
  }

  const action = resolveStepUpAction(row.purpose);
  db.prepare('DELETE FROM step_up_link_challenges WHERE id = ?').run(row.id);
  const stepUpToken = issueStepUpToken(user.id, action);
  res.json({ ok: true, status: 'verified', action, stepUpToken });
});

// ---------- 2-STEP VERIFICATION (ALL 4 METHODS + ZERO AUTO-RESET) ----------

securityVaultRouter.post('/security/two-step/setup', requireAuth, async (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const tok = getCallerToken(req);
  await restoreTwoStepFromFirestoreIfMissing(user.id, tok);

  const secret = generateBase32Secret(20);
  const secretEnc = encryptVaultBlob(secret);
  const label = encodeURIComponent(`LiveConnect:${user.email}`);
  const otpauthUri = `otpauth://totp/${label}?secret=${secret}&issuer=LiveConnect`;

  // ANTI-WIPE: NEVER turn OFF an already-enabled 2-Step config while staging a new TOTP secret!
  upsertUserSecurityPartial(user.id, {
    totp_secret_enc: secretEnc,
    updated_at: nowIso()
  });

  res.json({ ok: true, secret, otpauthUri });
});

securityVaultRouter.post('/security/two-step/verify', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await restoreTwoStepFromFirestoreIfMissing(me, tok);

  const code = String(req.body?.code || '').trim();
  const sec = db
    .prepare('SELECT totp_secret_enc FROM user_security WHERE user_id = ? LIMIT 1')
    .get(me) as { totp_secret_enc?: string | null } | undefined;
  const plainSecret = getPlainTotpSecret(sec?.totp_secret_enc);
  if (!plainSecret || !verifyTotp(plainSecret, code)) {
    res.status(400).json({ error: 'Invalid 6-digit authenticator code' });
    return;
  }

  const now = nowIso();
  upsertUserSecurityPartial(me, {
    two_step_enabled: 1,
    two_step_method: 'totp',
    totp_secret_enc: encryptVaultBlob(plainSecret),
    updated_at: now
  });
  recordSecurityAlert(me, 'two_step_enabled', '2-Step Verification Enabled', 'Authenticator app (TOTP) protection turned on.');
  const twoStepVault = await persistTwoStepToFirestore(me, tok);
  res.json({ ok: true, twoStepEnabled: true, twoStepMethod: 'totp', twoStepVault });
});

securityVaultRouter.post('/security/two-step/method', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await Promise.all([
    restoreTwoStepFromFirestoreIfMissing(me, tok),
    restoreCredentialsFromFirestoreIfMissing(me, tok)
  ]);

  const method = String(req.body?.method || '').trim() as TwoStepMethod;
  if (!['google', 'email', 'password', 'totp'].includes(method)) {
    res.status(400).json({ error: 'Unsupported 2-step method. Choose google, email, password, or totp.' });
    return;
  }

  if (method === 'password') {
    const u = findUserById(me);
    if (!u?.password_hash) {
      res.status(400).json({ error: 'Set an account password first before choosing password 2-step verification.' });
      return;
    }
  }
  if (method === 'totp') {
    const sec = db.prepare('SELECT totp_secret_enc FROM user_security WHERE user_id = ? LIMIT 1').get(me) as
      | { totp_secret_enc?: string | null }
      | undefined;
    if (!sec?.totp_secret_enc) {
      res.status(400).json({ error: 'Set up your Authenticator App QR code first.' });
      return;
    }
  }

  upsertUserSecurityPartial(me, {
    two_step_enabled: 1,
    two_step_method: method,
    updated_at: nowIso()
  });
  recordSecurityAlert(
    me,
    'two_step_updated',
    '2-Step Method Updated',
    `Primary 2-Step verification method set to ${method.toUpperCase()}.`
  );
  const twoStepVault = await persistTwoStepToFirestore(me, tok);
  res.json({ ok: true, twoStepEnabled: true, twoStepMethod: method, twoStepVault });
});

securityVaultRouter.post('/security/two-step/email-enable', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  upsertUserSecurityPartial(me, {
    two_step_enabled: 1,
    two_step_method: 'email',
    updated_at: nowIso()
  });
  recordSecurityAlert(
    me,
    'two_step_enabled',
    '2-Step Verification Enabled',
    'Email verification OTP protection turned on.'
  );
  const twoStepVault = await persistTwoStepToFirestore(me, tok);
  res.json({ ok: true, twoStepEnabled: true, twoStepMethod: 'email', twoStepVault });
});

securityVaultRouter.post('/security/two-step/disable', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  const stepUpToken = String(req.body?.stepUpToken || '');

  if (!verifyStepUpToken(stepUpToken, me, 'two_step_off')) {
    res.status(403).json({
      error: 'Identity verification required to disable 2-Step Verification.',
      code: 'STEP_UP_REQUIRED',
      action: 'two_step_off'
    });
    return;
  }

  upsertUserSecurityPartial(me, {
    two_step_enabled: 0,
    two_step_method: null,
    totp_secret_enc: null,
    updated_at: nowIso()
  });
  recordSecurityAlert(
    me,
    'two_step_disabled',
    '2-Step Verification Disabled',
    '2-Step protection was explicitly turned off after identity verification.'
  );
  const twoStepVault = await persistTwoStepToFirestore(me, tok, { explicitDisable: true });
  res.json({ ok: true, twoStepEnabled: false, twoStepMethod: null, twoStepVault });
});

// ---------- BACKUP CODES (8 RECOVERY CODES, ENCRYPTED VAULT, REVEAL AFTER STEP-UP) ----------

securityVaultRouter.post('/security/backup-codes/generate', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await restoreTwoStepFromFirestoreIfMissing(me, tok);

  const existingCount = Number(
    (
      db.prepare('SELECT COUNT(*) AS cnt FROM backup_codes WHERE user_id = ? AND used_at IS NULL').get(me) as {
        cnt: number;
      }
    )?.cnt || 0
  );
  const stepUpToken = String(req.body?.stepUpToken || '');
  if (existingCount > 0 && !verifyStepUpToken(stepUpToken, me, 'backup_codes_regen')) {
    res.status(403).json({
      error: 'Identity verification required to regenerate backup codes.',
      code: 'STEP_UP_REQUIRED',
      action: 'backup_codes_regen'
    });
    return;
  }

  const now = nowIso();
  db.prepare('DELETE FROM backup_codes WHERE user_id = ?').run(me);
  const plainCodes: string[] = [];
  const stmt = db.prepare(
    `INSERT INTO backup_codes (id, user_id, code_hash, code_enc, used_at, created_at) VALUES (?, ?, ?, ?, NULL, ?)`
  );
  for (let i = 0; i < 8; i++) {
    const code = `${crypto.randomBytes(2).toString('hex').toUpperCase()}-${crypto.randomBytes(2).toString('hex').toUpperCase()}`;
    plainCodes.push(code);
    const hash = crypto.createHash('sha256').update(code).digest('hex');
    const enc = encryptVaultBlob(code);
    stmt.run(generateId(), me, hash, enc, now);
  }
  upsertUserSecurityPartial(me, { updated_at: now });
  recordSecurityAlert(
    me,
    'backup_codes_regenerated',
    'Backup Codes Generated',
    '8 new one-time recovery backup codes were created.'
  );
  const twoStepVault = await persistTwoStepToFirestore(me, tok);
  res.json({ ok: true, codes: plainCodes, unusedBackupCodes: 8, twoStepVault });
});

securityVaultRouter.post('/security/backup-codes/reveal', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  const stepUpToken = String(req.body?.stepUpToken || '');
  if (!verifyStepUpToken(stepUpToken, me, 'backup_codes_reveal')) {
    res.status(403).json({
      error: 'Identity verification required to reveal backup codes.',
      code: 'STEP_UP_REQUIRED',
      action: 'backup_codes_reveal'
    });
    return;
  }

  await restoreTwoStepFromFirestoreIfMissing(me, tok);
  const rows = db
    .prepare('SELECT code_enc FROM backup_codes WHERE user_id = ? AND used_at IS NULL ORDER BY created_at ASC, rowid ASC LIMIT 10')
    .all(me) as Array<{ code_enc?: string | null }>;

  const codes: string[] = [];
  for (const r of rows) {
    const dec = decryptVaultBlob(r.code_enc);
    if (dec) codes.push(dec);
  }
  res.json({ ok: true, codes, unusedBackupCodes: rows.length });
});

// ---------- PASSWORD (NEVER DISAPPEARS, VAULT-BACKED) ----------

securityVaultRouter.post('/security/change-password', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  await restoreCredentialsFromFirestoreIfMissing(me, tok);

  const user = findUserById(me)!;
  const currentPassword = String(req.body?.currentPassword || '');
  const newPassword = String(req.body?.newPassword || '');
  const stepUpToken = String(req.body?.stepUpToken || '');

  if (newPassword.length < 6) {
    res.status(400).json({ error: 'New password must be at least 6 characters' });
    return;
  }

  if (user.password_hash) {
    const stepUpValid = verifyStepUpToken(stepUpToken, me, 'set_password');
    if (!stepUpValid && !verifyPassword(currentPassword, user.password_hash)) {
      res.status(401).json({ error: 'Current password is incorrect' });
      return;
    }
  } else {
    if (!verifyStepUpToken(stepUpToken, me, 'set_password')) {
      res.status(403).json({
        error: 'Identity verification required before setting your account password.',
        code: 'STEP_UP_REQUIRED',
        action: 'set_password'
      });
      return;
    }
  }

  const now = nowIso();
  const nextHash = hashPassword(newPassword);
  db.prepare('UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?').run(nextHash, now, me);
  upsertUserSecurityPartial(me, { password_updated_at: now, updated_at: now });
  recordSecurityAlert(
    me,
    'password_changed',
    user.password_hash ? 'Password Changed' : 'Password Set',
    user.password_hash
      ? 'Your account password was updated successfully.'
      : 'A password was added for Email / @username sign-in.'
  );
  const credentialsVault = await persistCredentialsToFirestore(me, tok);
  res.json({ ok: true, hasPassword: true, passwordUpdatedAt: now, credentialsVault });
});

// ---------- PASSKEYS (WEBAUTHN, RENAME, VAULT-BACKED, STEP-UP PROTECTED) ----------

securityVaultRouter.post('/security/passkeys/register/options', requireAuth, async (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const tok = getCallerToken(req);
  await restoreCredentialsFromFirestoreIfMissing(user.id, tok);

  const prof = getProfileById(user.id);
  const { rpName, rpID } = resolveWebAuthnContext(req);
  const existing = db
    .prepare('SELECT credential_id, transports FROM passkeys WHERE user_id = ?')
    .all(user.id) as Array<{ credential_id: string; transports: string | null }>;

  const excludeCredentials = existing.map((row) => {
    let transports: AuthenticatorTransportFuture[] | undefined;
    try {
      if (row.transports) {
        const parsed = JSON.parse(row.transports);
        if (Array.isArray(parsed)) transports = parsed;
      }
    } catch {}
    return { id: row.credential_id, transports };
  });

  const options = await generateRegistrationOptions({
    rpName,
    rpID,
    userName: prof?.username || user.email,
    userDisplayName: prof?.display_name || prof?.username || user.email,
    userID: new Uint8Array(Buffer.from(user.id, 'utf8')),
    attestationType: 'none',
    authenticatorSelection: {
      residentKey: 'preferred',
      userVerification: 'preferred'
    },
    excludeCredentials
  });

  const challengeId = `wac_${generateId().replace(/-/g, '')}`;
  const now = nowIso();
  const expiresAt = new Date(Date.now() + 5 * 60 * 1000).toISOString();
  db.prepare(
    `INSERT INTO webauthn_challenges (id, user_id, challenge, type, expires_at, created_at)
     VALUES (?, ?, ?, 'register', ?, ?)`
  ).run(challengeId, user.id, options.challenge, expiresAt, now);

  res.json({ ok: true, challengeId, options });
});

securityVaultRouter.post('/security/passkeys/register', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  const stepUpToken = String(req.body?.stepUpToken || '');
  if (!verifyStepUpToken(stepUpToken, me, 'passkey_add')) {
    res.status(403).json({
      error: 'Identity verification required to add a passkey.',
      code: 'STEP_UP_REQUIRED',
      action: 'passkey_add'
    });
    return;
  }

  const name = String(req.body?.name || 'Passkey').trim().slice(0, 60) || 'Passkey';
  const challengeId = String(req.body?.challengeId || '').trim();
  const response = req.body?.response;
  if (!challengeId || !response?.id) {
    res.status(400).json({ error: 'WebAuthn challengeId and attestation response are required' });
    return;
  }

  const chRow = db
    .prepare("SELECT * FROM webauthn_challenges WHERE id = ? AND user_id = ? AND type = 'register' LIMIT 1")
    .get(challengeId, me) as { id: string; challenge: string; expires_at: string } | undefined;
  if (!chRow) {
    res.status(400).json({ error: 'Invalid or already consumed WebAuthn registration challenge' });
    return;
  }
  db.prepare('DELETE FROM webauthn_challenges WHERE id = ?').run(challengeId);
  if (new Date(chRow.expires_at).getTime() < Date.now()) {
    res.status(400).json({ error: 'Passkey registration challenge expired. Please try again.' });
    return;
  }

  const { rpID, expectedOrigin } = resolveWebAuthnContext(req);
  try {
    const verification = await verifyRegistrationResponse({
      response,
      expectedChallenge: chRow.challenge,
      expectedOrigin,
      expectedRPID: rpID,
      requireUserVerification: false
    });
    if (!verification.verified || !verification.registrationInfo) {
      res.status(400).json({ error: 'Passkey cryptographic attestation verification failed' });
      return;
    }

    const { credential } = verification.registrationInfo;
    const id = `pk_${generateId().replace(/-/g, '').slice(0, 12)}`;
    const pubKeyB64 = Buffer.from(credential.publicKey).toString('base64url');
    const transportsJson = JSON.stringify(credential.transports || []);
    const now = nowIso();

    db.prepare(
      `INSERT INTO passkeys (id, user_id, credential_id, public_key, counter, transports, name, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
    ).run(id, me, credential.id, pubKeyB64, credential.counter, transportsJson, name, now);
    upsertUserSecurityPartial(me, { passkeys_updated_at: now, updated_at: now });
    recordSecurityAlert(me, 'passkey_added', 'Passkey Registered', `Cryptographically verified passkey "${name}" added.`);

    const credentialsVault = await persistCredentialsToFirestore(me, tok);
    res.status(201).json({
      ok: true,
      passkey: db.prepare('SELECT id, name, created_at, last_used_at FROM passkeys WHERE id = ?').get(id),
      credentialsVault
    });
  } catch (err) {
    res.status(400).json({
      error: err instanceof Error ? err.message : 'Unable to verify passkey attestation'
    });
  }
});

securityVaultRouter.patch('/security/passkeys/:id', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  const id = String(req.params.id);
  const name = String(req.body?.name || '').trim().slice(0, 60);
  if (name.length < 1) {
    res.status(400).json({ error: 'Enter a passkey name.' });
    return;
  }
  const info = db.prepare('UPDATE passkeys SET name = ? WHERE id = ? AND user_id = ?').run(name, id, me);
  if (!Number(info?.changes || 0)) {
    res.status(404).json({ error: 'Passkey not found.' });
    return;
  }
  upsertUserSecurityPartial(me, { passkeys_updated_at: nowIso(), updated_at: nowIso() });
  const credentialsVault = await persistCredentialsToFirestore(me, tok);
  res.json({
    ok: true,
    passkey: db.prepare('SELECT id, name, created_at, last_used_at FROM passkeys WHERE id = ?').get(id),
    credentialsVault
  });
});

securityVaultRouter.delete('/security/passkeys/:id', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tok = getCallerToken(req);
  const stepUpToken = String(req.body?.stepUpToken || req.query?.stepUpToken || '');
  if (!verifyStepUpToken(stepUpToken, me, 'passkey_remove')) {
    res.status(403).json({
      error: 'Identity verification required to remove a passkey.',
      code: 'STEP_UP_REQUIRED',
      action: 'passkey_remove'
    });
    return;
  }
  const id = String(req.params.id);
  db.prepare('DELETE FROM passkeys WHERE id = ? AND user_id = ?').run(id, me);
  upsertUserSecurityPartial(me, { passkeys_updated_at: nowIso(), updated_at: nowIso() });
  recordSecurityAlert(me, 'passkey_removed', 'Passkey Removed', 'A registered passkey was explicitly deleted.');
  const credentialsVault = await persistCredentialsToFirestore(me, tok, { explicitPasskeyDelete: true });
  res.json({ ok: true, credentialsVault });
});
