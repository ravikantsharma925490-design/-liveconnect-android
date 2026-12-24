import { Router } from 'express';
import crypto from 'node:crypto';
import {
  generateAuthenticationOptions,
  verifyAuthenticationResponse,
  type AuthenticatorTransportFuture
} from '@simplewebauthn/server';
import {
  createSessionForUser,
  DEFAULT_SESSION_TTL_DAYS,
  db,
  deleteAccountCompletely,
  deleteSessionToken,
  ensureFirebaseUserRowSynced,
  findPermanentBanByIdentifier,
  findUserByEmail,
  findUserById,
  generateId,
  getProfileById,
  getProfileByUsername,
  hashPassword,
  recordActivityEvent,
  restoreFirebaseSessionRow,
  SUPER_ADMIN_EMAIL,
  upsertProfile,
  verifyPassword,
  type DbUserRow
} from '../db';
import {
  buildOtpEmailHtml,
  buildPasswordResetEmailHtml,
  buildTwoStepOtpEmailHtml,
  buildVerificationLinkEmailHtml,
  checkOtpRateLimit,
  getVerificationStatus,
  hashOtpCode,
  issueLinkModeToken,
  issueVerifiedOtpToken,
  OTP_CONSTANTS,
  recordOtpSendEvent,
  resolvePublicBaseUrl,
  sendTransactionalEmail,
  verifyLinkModeToken,
  verifyOtpHash,
  verifyOtpProofToken
} from '../email';
import { resolveWebAuthnContext } from '../webauthn';
import {
  extractCallerFirebaseToken,
  mirrorUserAccountAndProfile,
  restoreUserAndProfileFromFirestore,
  verifyFirebaseIdTokenClaims,
  verifyFirebaseIdTokenEmail
} from '../firestoreBridge';
import {
  applyCredentialsVaultIfNewerOrMissing,
  applyTwoStepVaultIfNewerOrMissing,
  cacheSessionFirebaseToken,
  getPlainTotpSecret,
  persistCredentialsToFirestore,
  persistTwoStepToFirestore,
  restoreCredentialsFromFirestoreIfMissing,
  restoreTwoStepFromFirestoreIfMissing,
  upsertUserSecurityPartial
} from '../securityVault';
import { buildUserBundle, cleanUsername, nowIso, requireAuth, type AuthedRequest } from '../middleware';

export const authRouter = Router();

function hashPhone(phone: string): string {
  const secret = process.env.PHONE_HASH_SECRET || 'liveconnect-phone-salt-v1';
  return crypto.createHmac('sha256', secret).update(phone.trim()).digest('hex');
}

function generateTotpCode(secretBase32: string, stepOffset = 0): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const clean = secretBase32.replace(/=+$/, '').toUpperCase();
  let bits = '';
  for (const ch of clean) {
    const val = alphabet.indexOf(ch);
    if (val >= 0) bits += val.toString(2).padStart(5, '0');
  }
  const bytes: number[] = [];
  for (let i = 0; i + 8 <= bits.length; i += 8) {
    bytes.push(parseInt(bits.slice(i, i + 8), 2));
  }
  const key = Buffer.from(bytes);
  const counter = Math.floor(Date.now() / 1000 / 30) + stepOffset;
  const buf = Buffer.alloc(8);
  buf.writeBigUInt64BE(BigInt(counter));
  const hmac = crypto.createHmac('sha1', key).update(buf).digest();
  const offset = hmac[hmac.length - 1] & 0x0f;
  const bin =
    ((hmac[offset] & 0x7f) << 24) |
    ((hmac[offset + 1] & 0xff) << 16) |
    ((hmac[offset + 2] & 0xff) << 8) |
    (hmac[offset + 3] & 0xff);
  return String(bin % 1_000_000).padStart(6, '0');
}

export function verifyTotp(secretBase32: string, code: string): boolean {
  const cleanCode = String(code || '').replace(/\s+/g, '');
  if (!/^\d{6}$/.test(cleanCode)) return false;
  for (const offset of [-1, 0, 1]) {
    if (generateTotpCode(secretBase32, offset) === cleanCode) return true;
  }
  return false;
}

authRouter.post('/check-username', (req, res) => {
  const raw = String(req.body?.username || '').trim();
  const ignoreUserId = String(req.body?.ignoreUserId || '').trim();
  const cleaned = cleanUsername(raw);
  if (cleaned.length < 3) {
    res.json({ available: false, reason: 'Username must be at least 3 characters', suggestion: `user_${Math.floor(100 + Math.random() * 900)}` });
    return;
  }
  const existing = getProfileByUsername(cleaned);
  if (!existing || (ignoreUserId && existing.id === ignoreUserId)) {
    res.json({ available: true, username: cleaned, suggestion: cleaned });
    return;
  }
  const suggestion = `${cleaned}_${Math.floor(10 + Math.random() * 89)}`.slice(0, 30);
  res.json({ available: false, username: cleaned, suggestion });
});

// ---------- SIGNUP VERIFICATION STATUS & REAL SMTP OTP / LINK AUTO-SWITCH ----------

authRouter.get('/signup/verification-status', (req, res) => {
  const email = String(req.query?.email || '').trim().toLowerCase();
  const status = getVerificationStatus(email || undefined, 'signup');
  res.json({ ok: true, ...status });
});

async function handleSignupSendOtp(req: any, res: any) {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const username = cleanUsername(String(req.body?.username || ''));
  const phone = String(req.body?.phoneNumber || '').replace(/\s+/g, '').trim();
  const age = req.body?.age !== undefined ? Number(req.body.age) : null;

  if (!email || !email.includes('@')) {
    res.status(400).json({ error: 'Valid email address is required' });
    return;
  }
  if (age !== null && (!Number.isFinite(age) || age < 18)) {
    res.status(400).json({ error: 'You must be 18 years or older to join LiveConnect' });
    return;
  }
  if (username && username.length < 3) {
    res.status(400).json({ error: 'Choose a valid @username (at least 3 letters/numbers)' });
    return;
  }

  const banned = findPermanentBanByIdentifier({ email, phone });
  if (banned) {
    res.status(403).json({ error: 'This identifier is restricted from creating an account' });
    return;
  }
  if (findUserByEmail(email)) {
    res.status(409).json({ error: 'An account with this email already exists' });
    return;
  }
  if (username && getProfileByUsername(username)) {
    res.status(409).json({ error: 'This @username is already taken' });
    return;
  }

  const status = getVerificationStatus(email, 'signup');
  if (status.mode === 'verification_link') {
    const verifyToken = crypto.randomBytes(24).toString('hex');
    const otpId = generateId();
    const now = nowIso();
    const expiresAt = new Date(Date.now() + 30 * 60 * 1000).toISOString();
    const baseUrl = resolvePublicBaseUrl(req);
    const verificationLink = `${baseUrl}/?signup_verify_token=${encodeURIComponent(verifyToken)}&email=${encodeURIComponent(email)}`;
    const linkModeToken = status.linkModeToken || issueLinkModeToken(email, 'signup');

    db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'signup');
    db.prepare(
      `INSERT INTO user_otps (id, email, otp_code, token, type, verified, attempts, expires_at, created_at)
       VALUES (?, ?, ?, ?, 'signup', 0, 0, ?, ?)`
    ).run(otpId, email, hashOtpCode(crypto.randomBytes(12).toString('hex'), email, 'signup'), verifyToken, expiresAt, now);

    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      delivery: 'verification_link',
      email,
      expiresInMinutes: 30,
      linkModeToken,
      verificationLink,
      reason: status.limitReached ? 'daily_limit_reached' : 'smtp_unavailable',
      message: 'Daily OTP email limit reached — switched automatically to Email Verification Link to complete signup.'
    });
    return;
  }

  const rl = checkOtpRateLimit(email, 'signup');
  if (!rl.allowed) {
    res.status(429).json({
      ok: false,
      error: rl.error,
      retryAfterSeconds: rl.retryAfterSeconds,
      reason: rl.reason
    });
    return;
  }

  const otpCode = String(crypto.randomInt(100000, 999999));
  const otpHash = hashOtpCode(otpCode, email, 'signup');
  const verifyToken = crypto.randomBytes(24).toString('hex');
  const otpId = generateId();
  const now = nowIso();
  const expiresAt = new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString();

  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'signup');
  db.prepare(
    `INSERT INTO user_otps (id, email, otp_code, token, type, verified, attempts, expires_at, created_at)
     VALUES (?, ?, ?, ?, 'signup', 0, 0, ?, ?)`
  ).run(otpId, email, otpHash, verifyToken, expiresAt, now);

  const baseUrl = resolvePublicBaseUrl(req);
  const verificationLink = `${baseUrl}/?signup_verify_token=${encodeURIComponent(verifyToken)}&email=${encodeURIComponent(email)}`;

  const mailRes = await sendTransactionalEmail({
    to: email,
    subject: 'LiveConnect 6-Digit Email Verification Code',
    text: `Your LiveConnect verification code is ${otpCode} (expires in ${OTP_CONSTANTS.ttlMinutes} minutes). Or verify at: ${verificationLink}`,
    html: buildOtpEmailHtml(otpCode, OTP_CONSTANTS.ttlMinutes, verificationLink),
    countsTowardOtpQuota: true
  });

  if (mailRes.ok) {
    recordOtpSendEvent(email, 'signup');
    const nextStatus = getVerificationStatus(email, 'signup');
    res.json({
      ok: true,
      success: true,
      mode: 'otp',
      email,
      expiresInMinutes: OTP_CONSTANTS.ttlMinutes,
      delivery: 'smtp',
      provider: mailRes.provider,
      remaining: nextStatus.remaining
    });
    return;
  }

  // Quota hit / auth error / SMTP failure -> auto-switch seamlessly to verification_link
  const linkModeToken = issueLinkModeToken(email, 'signup');
  res.json({
    ok: true,
    success: true,
    mode: 'verification_link',
    email,
    expiresInMinutes: 30,
    delivery: 'verification_link',
    linkModeToken,
    verificationLink,
    reason: mailRes.reason === 'quota_exceeded' ? 'daily_limit_reached' : 'smtp_unavailable',
    message:
      mailRes.reason === 'quota_exceeded'
        ? 'Daily SMTP OTP quota reached — switched automatically to Email Verification Link.'
        : 'Email OTP delivery is temporarily unavailable — continue instantly with Email Verification Link.'
  });
}

authRouter.post('/signup/send-otp', handleSignupSendOtp);
authRouter.post('/signup/request-otp', handleSignupSendOtp);

authRouter.post('/signup/precheck', (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const username = cleanUsername(String(req.body?.username || ''));
  const phone = String(req.body?.phoneNumber || '').replace(/\s+/g, '').trim();
  const age = req.body?.age !== undefined ? Number(req.body.age) : null;
  const otpToken = String(req.body?.otpToken || '').trim();
  const verifyToken = String(req.body?.verifyToken || '').trim();
  const linkModeToken = String(req.body?.linkModeToken || '').trim();
  const verificationMode = String(req.body?.verificationMode || '').trim();

  if (age !== null && (!Number.isFinite(age) || age < 18)) {
    res.status(400).json({ ok: false, error: 'You must be 18 years or older to join LiveConnect' });
    return;
  }
  if (email && findPermanentBanByIdentifier({ email, phone })) {
    res.status(403).json({ ok: false, error: 'This identifier is restricted from creating an account' });
    return;
  }
  if (email && findUserByEmail(email)) {
    res.status(409).json({ ok: false, error: 'An account with this email already exists' });
    return;
  }
  if (username && getProfileByUsername(username)) {
    res.status(409).json({ ok: false, error: 'This @username is already taken' });
    return;
  }
  if (phone) {
    const pHash = hashPhone(phone);
    const existingPhone = db
      .prepare('SELECT id FROM profiles WHERE phone_number = ? OR phone_hash = ? LIMIT 1')
      .get(phone, pHash);
    if (existingPhone) {
      res.status(409).json({ ok: false, error: 'Phone number is already registered' });
      return;
    }
  }

  let proofAccepted = false;
  if (otpToken && email && verifyOtpProofToken(otpToken, email, 'signup')) {
    proofAccepted = true;
  } else if (verifyToken && email) {
    const row = db
      .prepare(`SELECT id, expires_at FROM user_otps WHERE LOWER(email) = LOWER(?) AND token = ? AND type = 'signup' LIMIT 1`)
      .get(email, verifyToken) as { id: string; expires_at: string } | undefined;
    if (row && new Date(row.expires_at).getTime() >= Date.now()) {
      proofAccepted = true;
    }
  } else if (verificationMode === 'link' && linkModeToken && verifyLinkModeToken(linkModeToken, email || undefined, 'signup')) {
    proofAccepted = true;
  }

  if ((otpToken || verifyToken || linkModeToken) && !proofAccepted) {
    res.status(400).json({ ok: false, error: 'Invalid or expired verification proof token.' });
    return;
  }

  res.json({
    ok: true,
    verified: proofAccepted,
    verificationMode: verificationMode === 'link' && proofAccepted ? 'link' : proofAccepted ? 'otp' : 'pending'
  });
});

authRouter.post('/signup/verify-otp', (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const otpCode = String(req.body?.otpCode || '').replace(/\D/g, '').trim();
  const verifyToken = String(req.body?.verifyToken || '').trim();
  const otpToken = String(req.body?.otpToken || '').trim();
  const linkModeToken = String(req.body?.linkModeToken || '').trim();
  const verificationMode = String(req.body?.verificationMode || '').trim();
  const password = String(req.body?.password || '');
  const username = cleanUsername(String(req.body?.username || ''));
  const displayName = String(req.body?.displayName || username).trim().slice(0, 80);
  const phoneNumber = String(req.body?.phoneNumber || '').replace(/\s+/g, '').trim() || null;
  const age = Math.max(18, Number(req.body?.age || 18));
  const country = String(req.body?.country || 'India').trim().slice(0, 64);

  if (!email || (!otpCode && !verifyToken && !otpToken && !linkModeToken) || password.length < 6 || username.length < 3) {
    res.status(400).json({ error: 'Complete email, verification code or link token, password (6+ chars), and username' });
    return;
  }

  let verified = false;
  if (otpToken && verifyOtpProofToken(otpToken, email, 'signup')) {
    verified = true;
  } else if (
    verificationMode === 'link' &&
    linkModeToken &&
    verifyLinkModeToken(linkModeToken, email, 'signup')
  ) {
    verified = true;
  } else if (verifyToken) {
    const tokenRow = db
      .prepare(
        `SELECT id, expires_at FROM user_otps WHERE LOWER(email) = LOWER(?) AND token = ? AND type = 'signup' ORDER BY created_at DESC LIMIT 1`
      )
      .get(email, verifyToken) as { id: string; expires_at: string } | undefined;
    if (!tokenRow) {
      res.status(400).json({ error: 'Invalid verification link token' });
      return;
    }
    if (new Date(tokenRow.expires_at).getTime() < Date.now()) {
      res.status(400).json({ error: 'This verification link has expired. Request a new one.' });
      return;
    }
    verified = true;
  } else {
    const otpRow = db
      .prepare(
        `SELECT id, otp_code, attempts, expires_at FROM user_otps
         WHERE LOWER(email) = LOWER(?) AND type = 'signup' AND verified = 0
         ORDER BY created_at DESC LIMIT 1`
      )
      .get(email) as { id: string; otp_code: string; attempts: number; expires_at: string } | undefined;

    if (!otpRow || new Date(otpRow.expires_at).getTime() < Date.now()) {
      res.status(400).json({ error: 'This verification code has expired. Request a new code.' });
      return;
    }
    if (Number(otpRow.attempts || 0) >= OTP_CONSTANTS.maxAttempts) {
      db.prepare('DELETE FROM user_otps WHERE id = ?').run(otpRow.id);
      res.status(429).json({ error: 'Maximum verification attempts reached (5). Request a new code.' });
      return;
    }
    if (!verifyOtpHash(otpCode, otpRow.otp_code, email, 'signup')) {
      const nextAttempts = Number(otpRow.attempts || 0) + 1;
      if (nextAttempts >= OTP_CONSTANTS.maxAttempts) {
        db.prepare('DELETE FROM user_otps WHERE id = ?').run(otpRow.id);
        res.status(429).json({ error: 'Too many invalid attempts. Request a new code.' });
        return;
      }
      db.prepare('UPDATE user_otps SET attempts = ? WHERE id = ?').run(nextAttempts, otpRow.id);
      res.status(400).json({
        error: `Invalid verification code. ${OTP_CONSTANTS.maxAttempts - nextAttempts} attempt(s) remaining.`
      });
      return;
    }
    verified = true;
  }

  if (!verified) {
    res.status(400).json({ error: 'Email verification failed.' });
    return;
  }

  if (findUserByEmail(email)) {
    res.status(409).json({ error: 'An account with this email already exists' });
    return;
  }

  const userId = `usr_${crypto.randomBytes(8).toString('hex')}`;
  const now = nowIso();
  const passwordHash = hashPassword(password);
  const isSuperAdmin = email === SUPER_ADMIN_EMAIL.toLowerCase();

  db.prepare(
    `INSERT INTO users (id, email, password_hash, email_confirmed, phone, user_metadata, role, admin_role, status, is_verified, created_at, updated_at)
     VALUES (?, ?, ?, 1, ?, ?, ?, ?, 'active', ?, ?, ?)`
  ).run(
    userId,
    email,
    passwordHash,
    phoneNumber,
    JSON.stringify({ provider: 'email', age_confirmed: true, verification_mode: verificationMode === 'link' ? 'link' : 'otp' }),
    isSuperAdmin ? 'admin' : 'user',
    isSuperAdmin ? 'super_admin' : 'none',
    isSuperAdmin ? 1 : 0,
    now,
    now
  );

  upsertProfile({
    id: userId,
    username,
    display_name: displayName || username,
    email,
    phone_number: phoneNumber,
    phone_hash: phoneNumber ? hashPhone(phoneNumber) : null,
    age,
    country,
    is_online: true,
    is_verified: isSuperAdmin
  });

  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?)').run(email);
  recordActivityEvent({ eventType: 'signup', userId });

  const session = createSessionForUser(userId, DEFAULT_SESSION_TTL_DAYS, 'full', null, {
    platform: 'web',
    userAgent: String(req.headers['user-agent'] || '')
  });
  const createdUser = findUserById(userId)!;
  void mirrorUserAccountAndProfile(userId, extractCallerFirebaseToken(req));

  res.status(201).json({
    ok: true,
    token: session.access_token,
    otpToken: issueVerifiedOtpToken(email, 'signup'),
    ...buildUserBundle(createdUser)
  });
});

authRouter.post('/login', async (req, res) => {
  const identifier = String(req.body?.identifier || req.body?.email || '').trim();
  const password = String(req.body?.password || '');
  const totpCode = String(req.body?.totpCode || '').trim();

  if (!identifier || !password) {
    res.status(400).json({ error: 'Enter your email, @username, or phone and password' });
    return;
  }

  let userRow: DbUserRow | undefined;
  if (identifier.includes('@') && !identifier.startsWith('@')) {
    userRow = findUserByEmail(identifier);
  } else if (identifier.startsWith('@') || /^[a-zA-Z0-9_]+$/.test(identifier)) {
    const prof = getProfileByUsername(cleanUsername(identifier.replace(/^@/, '')));
    if (prof) userRow = findUserById(prof.id);
  }
  if (!userRow) {
    const phoneLookup = db
      .prepare('SELECT id FROM profiles WHERE phone_number = ? LIMIT 1')
      .get(identifier.replace(/\s+/g, '')) as { id: string } | undefined;
    if (phoneLookup) userRow = findUserById(phoneLookup.id);
  }

  const callerTok = extractCallerFirebaseToken(req);
  if (userRow) {
    await Promise.all([
      restoreCredentialsFromFirestoreIfMissing(userRow.id, callerTok),
      restoreTwoStepFromFirestoreIfMissing(userRow.id, callerTok)
    ]);
    userRow = findUserById(userRow.id);
  }

  if (!userRow || !verifyPassword(password, userRow.password_hash)) {
    res.status(401).json({ error: 'Invalid credentials' });
    return;
  }

  const secRow = db
    .prepare('SELECT two_step_enabled, two_step_method, totp_secret_enc FROM user_security WHERE user_id = ? LIMIT 1')
    .get(userRow.id) as { two_step_enabled: number; two_step_method?: string | null; totp_secret_enc: string | null } | undefined;

  if (secRow?.two_step_enabled) {
    const method = secRow.two_step_method || (secRow.totp_secret_enc ? 'totp' : 'email');
    if (method === 'totp' && secRow.totp_secret_enc) {
      if (!totpCode) {
        res.status(202).json({
          requiresTwoStep: true,
          twoStepMethod: 'totp',
          message: 'Enter your 6-digit authenticator code or backup code to continue.'
        });
        return;
      }
      const plainTotp = getPlainTotpSecret(secRow.totp_secret_enc);
      const validTotp = Boolean(plainTotp && verifyTotp(plainTotp, totpCode));
      let validBackup = false;
      if (!validTotp) {
        const codeHash = crypto.createHash('sha256').update(totpCode.toUpperCase()).digest('hex');
        const bk = db
          .prepare('SELECT id FROM backup_codes WHERE user_id = ? AND code_hash = ? AND used_at IS NULL LIMIT 1')
          .get(userRow.id, codeHash) as { id: string } | undefined;
        if (bk) {
          validBackup = true;
          db.prepare('UPDATE backup_codes SET used_at = ? WHERE id = ?').run(nowIso(), bk.id);
          void persistTwoStepToFirestore(userRow.id, callerTok);
        }
      }
      if (!validTotp && !validBackup) {
        res.status(401).json({ error: 'Invalid 2-Step verification code' });
        return;
      }
    } else if (method === 'email' || method === 'google') {
      const linkChallengeIdInput = String(req.body?.linkChallengeId || '').trim();
      if (!totpCode && !linkChallengeIdInput) {
        const emailLower = userRow.email.toLowerCase();
        const status = getVerificationStatus(emailLower, 'login_2fa');
        if (status.mode === 'verification_link') {
          const challengeId = `sul_${generateId().replace(/-/g, '').slice(0, 18)}`;
          const secretHash = crypto.createHash('sha256').update(crypto.randomBytes(24).toString('hex')).digest('hex');
          db.prepare(
            `INSERT INTO step_up_link_challenges (id, user_id, purpose, email, secret_hash, verified, expires_at, created_at)
             VALUES (?, ?, 'login_2fa', ?, ?, 0, ?, ?)`
          ).run(challengeId, userRow.id, emailLower, secretHash, new Date(Date.now() + 10 * 60 * 1000).toISOString(), nowIso());

          res.status(202).json({
            requiresTwoStep: true,
            twoStepMethod: method,
            mode: 'verification_link',
            linkChallengeId: challengeId,
            linkModeToken: status.linkModeToken,
            email: userRow.email,
            reason: status.limitReached ? 'daily_limit_reached' : 'smtp_unavailable',
            message: 'Daily OTP email limit reached. Verify via email link, Google, or an unused backup recovery code.'
          });
          return;
        }

        const emailOtp = String(crypto.randomInt(100000, 999999));
        const otpHash = hashOtpCode(emailOtp, emailLower, 'login_2fa');
        db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(emailLower, 'login_2fa');
        db.prepare(
          `INSERT INTO user_otps (id, email, otp_code, type, verified, attempts, expires_at, created_at)
           VALUES (?, ?, ?, 'login_2fa', 0, 0, ?, ?)`
        ).run(generateId(), emailLower, otpHash, new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString(), nowIso());

        const mailRes = await sendTransactionalEmail({
          to: userRow.email,
          subject: 'LiveConnect 2-Step Sign-In Code',
          text: `Your 2-Step sign-in code is ${emailOtp} (expires in ${OTP_CONSTANTS.ttlMinutes} minutes).`,
          html: buildTwoStepOtpEmailHtml(emailOtp, OTP_CONSTANTS.ttlMinutes),
          countsTowardOtpQuota: true
        });

        if (mailRes.ok) {
          recordOtpSendEvent(emailLower, 'login_2fa');
          res.status(202).json({
            requiresTwoStep: true,
            twoStepMethod: method,
            mode: 'otp',
            email: userRow.email,
            message: `Enter the 6-digit code sent to ${userRow.email} or a backup recovery code.`
          });
          return;
        }

        // Auto-switch to verification_link on quota exhaustion
        db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(emailLower, 'login_2fa');
        const challengeId = `sul_${generateId().replace(/-/g, '').slice(0, 18)}`;
        const secretHash = crypto.createHash('sha256').update(crypto.randomBytes(24).toString('hex')).digest('hex');
        db.prepare(
          `INSERT INTO step_up_link_challenges (id, user_id, purpose, email, secret_hash, verified, expires_at, created_at)
           VALUES (?, ?, 'login_2fa', ?, ?, 0, ?, ?)`
        ).run(challengeId, userRow.id, emailLower, secretHash, new Date(Date.now() + 10 * 60 * 1000).toISOString(), nowIso());

        res.status(202).json({
          requiresTwoStep: true,
          twoStepMethod: method,
          mode: 'verification_link',
          linkChallengeId: challengeId,
          linkModeToken: issueLinkModeToken(emailLower, 'login_2fa'),
          email: userRow.email,
          reason: mailRes.reason === 'quota_exceeded' ? 'daily_limit_reached' : 'smtp_unavailable',
          message: 'Switched automatically to Email Verification Link or backup code.'
        });
        return;
      }

      let validEmailOtp = false;
      if (linkChallengeIdInput) {
        const ch = db
          .prepare(
            `SELECT id, user_id, verified, expires_at FROM step_up_link_challenges
             WHERE id = ? AND user_id = ? AND purpose = 'login_2fa' LIMIT 1`
          )
          .get(linkChallengeIdInput, userRow.id) as
          | { id: string; user_id: string; verified: number; expires_at: string }
          | undefined;
        if (ch && ch.verified && new Date(ch.expires_at).getTime() >= Date.now()) {
          validEmailOtp = true;
          db.prepare('DELETE FROM step_up_link_challenges WHERE id = ?').run(ch.id);
        }
      }

      if (!validEmailOtp && totpCode) {
        const emailLower = userRow.email.toLowerCase();
        const otpRow = db
          .prepare(
            `SELECT id, otp_code, attempts, expires_at FROM user_otps
             WHERE LOWER(email) = LOWER(?) AND type = 'login_2fa' AND verified = 0
             ORDER BY created_at DESC LIMIT 1`
          )
          .get(emailLower) as { id: string; otp_code: string; attempts: number; expires_at: string } | undefined;

        if (otpRow && new Date(otpRow.expires_at).getTime() >= Date.now()) {
          if (Number(otpRow.attempts || 0) >= OTP_CONSTANTS.maxAttempts) {
            db.prepare('DELETE FROM user_otps WHERE id = ?').run(otpRow.id);
          } else if (verifyOtpHash(totpCode, otpRow.otp_code, emailLower, 'login_2fa')) {
            validEmailOtp = true;
            db.prepare('DELETE FROM user_otps WHERE id = ?').run(otpRow.id);
          } else {
            db.prepare('UPDATE user_otps SET attempts = ? WHERE id = ?').run(
              Number(otpRow.attempts || 0) + 1,
              otpRow.id
            );
          }
        }
      }

      let validBackup = false;
      if (!validEmailOtp && totpCode) {
        const codeHash = crypto.createHash('sha256').update(totpCode.toUpperCase()).digest('hex');
        const bk = db
          .prepare('SELECT id FROM backup_codes WHERE user_id = ? AND code_hash = ? AND used_at IS NULL LIMIT 1')
          .get(userRow.id, codeHash) as { id: string } | undefined;
        if (bk) {
          validBackup = true;
          db.prepare('UPDATE backup_codes SET used_at = ? WHERE id = ?').run(nowIso(), bk.id);
          void persistTwoStepToFirestore(userRow.id, callerTok);
        }
      }
      if (!validEmailOtp && !validBackup) {
        res.status(401).json({ error: 'Invalid 2-Step verification or backup code' });
        return;
      }
    }
    // Note: if method === 'password', primary password check above already passed!
  }

  db.prepare('UPDATE profiles SET is_online = 1, last_seen = ?, updated_at = ? WHERE id = ?').run(
    nowIso(),
    nowIso(),
    userRow.id
  );
  recordActivityEvent({ eventType: 'login', userId: userRow.id });

  const session = createSessionForUser(userRow.id, DEFAULT_SESSION_TTL_DAYS, 'full', null, {
    platform: 'web',
    userAgent: String(req.headers['user-agent'] || '')
  });

  res.json({
    ok: true,
    token: session.access_token,
    ...buildUserBundle(userRow)
  });
});

authRouter.post('/firebase-sync', async (req, res) => {
  const uid = String(req.body?.uid || '').trim();
  const email = String(req.body?.email || '').trim().toLowerCase();
  const displayName = String(req.body?.displayName || '').trim() || email.split('@')[0] || 'User';
  const photoURL = req.body?.photoURL ? String(req.body.photoURL).trim() : null;
  const provider = String(req.body?.provider || 'google').trim();
  const callerTok = extractCallerFirebaseToken(req);

  if (!uid || !email) {
    res.status(400).json({ error: 'Firebase uid and email are required' });
    return;
  }
  if (!callerTok) {
    res.status(401).json({ error: 'Verified Firebase ID token is required to sync account.' });
    return;
  }
  const verifiedClaims = await verifyFirebaseIdTokenClaims(callerTok);
  if (!verifiedClaims || verifiedClaims.uid !== uid || verifiedClaims.email !== email) {
    res.status(401).json({ error: 'Firebase session could not be verified for this account.' });
    return;
  }
  cacheSessionFirebaseToken(uid, callerTok);

  const banned = findPermanentBanByIdentifier({ email });
  if (banned) {
    res.status(403).json({ error: 'This account has been permanently restricted' });
    return;
  }

  let existing = findUserById(uid) || findUserByEmail(email);
  const now = nowIso();
  const isSuper = email === SUPER_ADMIN_EMAIL.toLowerCase();

  // First try rehydrating wiped account/profile from Firestore before synthesizing defaults
  if (!existing) {
    await restoreUserAndProfileFromFirestore(uid, callerTok);
    existing = findUserById(uid) || findUserByEmail(email);
  }

  if (!existing) {
    ensureFirebaseUserRowSynced({ uid, email, emailVerified: true, displayName, photoURL, provider });
    existing = findUserById(uid) || findUserByEmail(email);
  }

  if (!existing) {
    const baseUsername = cleanUsername(email.split('@')[0] || 'user') || 'user';
    let candidate = baseUsername.length >= 3 ? baseUsername : `${baseUsername}_lc`;
    if (getProfileByUsername(candidate)) {
      candidate = `${candidate.slice(0, 22)}_${crypto.randomInt(100, 999)}`;
    }
    db.prepare(
      `INSERT INTO users (id, email, password_hash, email_confirmed, user_metadata, role, admin_role, status, is_verified, created_at, updated_at)
       VALUES (?, ?, NULL, 1, ?, ?, ?, 'active', ?, ?, ?)`
    ).run(
      uid,
      email,
      JSON.stringify({ provider, age_confirmed: true }),
      isSuper ? 'admin' : 'user',
      isSuper ? 'super_admin' : 'none',
      isSuper ? 1 : 0,
      now,
      now
    );
    existing = findUserById(uid)!;
  }

  if (!getProfileById(existing.id)) {
    await restoreUserAndProfileFromFirestore(existing.id, callerTok);
  }

  const existingProfile = getProfileById(existing.id);
  if (!existingProfile) {
    const baseUsername = cleanUsername(email.split('@')[0] || 'user') || `user_${existing.id.slice(0, 6)}`;
    let candidate = baseUsername.length >= 3 ? baseUsername : `${baseUsername}_lc`;
    if (getProfileByUsername(candidate)) {
      candidate = `${candidate.slice(0, 22)}_${crypto.randomInt(100, 999)}`;
    }
    upsertProfile({
      id: existing.id,
      username: candidate,
      display_name: displayName,
      avatar_url: photoURL,
      email,
      age: 18,
      is_online: true,
      is_verified: isSuper || Boolean(existing.is_verified)
    });
  } else {
    db.prepare('UPDATE profiles SET is_online = 1, last_seen = ?, updated_at = ? WHERE id = ?').run(
      now,
      now,
      existing.id
    );
  }

  // Hydrate Cloud Vault security state immediately so linking/re-login NEVER resets 2-Step, Password, Passkeys, or Backup Codes
  if (req.body?.twoStepPayload && typeof req.body.twoStepPayload === 'object') {
    applyTwoStepVaultIfNewerOrMissing(existing.id, req.body.twoStepPayload);
  }
  if (req.body?.credentialsPayload && typeof req.body.credentialsPayload === 'object') {
    applyCredentialsVaultIfNewerOrMissing(existing.id, req.body.credentialsPayload);
  }
  await Promise.all([
    restoreTwoStepFromFirestoreIfMissing(existing.id, callerTok),
    restoreCredentialsFromFirestoreIfMissing(existing.id, callerTok)
  ]);

  const incomingBearer = String(req.headers.authorization || '').replace(/^Bearer\s+/i, '').trim();
  const existingToken = String(req.body?.currentToken || incomingBearer || '').trim();
  const sessionState = existingToken
    ? restoreFirebaseSessionRow(existingToken, existing.id, {
        platform: 'web',
        userAgent: String(req.headers['user-agent'] || '')
      })
    : {
        ok: true,
        revoked: false,
        replaced: true,
        token: createSessionForUser(existing.id, DEFAULT_SESSION_TTL_DAYS, 'full', null, {
          platform: 'web',
          userAgent: String(req.headers['user-agent'] || '')
        }).access_token
      };

  const sessionToken =
    sessionState.revoked || !sessionState.token
      ? createSessionForUser(existing.id, DEFAULT_SESSION_TTL_DAYS, 'full', null, {
          platform: 'web',
          userAgent: String(req.headers['user-agent'] || '')
        }).access_token
      : sessionState.token;

  void mirrorUserAccountAndProfile(existing.id, callerTok);

  res.setHeader('X-Refreshed-Session-Token', sessionToken);
  res.setHeader('X-Session-Renewed', sessionToken);
  res.json({
    ok: true,
    token: sessionToken,
    ...buildUserBundle(findUserById(existing.id)!)
  });
});

// ---------- 2-STEP RESEND OTP & VERIFICATION LINK POLLING ----------

authRouter.post('/two-step/resend-otp', async (req, res) => {
  const identifier = String(req.body?.identifier || req.body?.email || '').trim();
  if (!identifier) {
    res.status(400).json({ error: 'Account identifier or email is required.' });
    return;
  }

  let userRow: DbUserRow | undefined;
  if (identifier.includes('@') && !identifier.startsWith('@')) {
    userRow = findUserByEmail(identifier);
  } else {
    const prof = getProfileByUsername(cleanUsername(identifier.replace(/^@/, '')));
    if (prof) userRow = findUserById(prof.id);
  }
  if (!userRow) {
    res.json({ ok: true, mode: 'otp', message: 'If an account matches, a new code has been sent.' });
    return;
  }

  const emailLower = userRow.email.toLowerCase();
  const status = getVerificationStatus(emailLower, 'login_2fa');
  if (status.mode === 'verification_link') {
    const challengeId = `sul_${generateId().replace(/-/g, '').slice(0, 18)}`;
    const secretHash = crypto.createHash('sha256').update(crypto.randomBytes(24).toString('hex')).digest('hex');
    db.prepare(
      `INSERT INTO step_up_link_challenges (id, user_id, purpose, email, secret_hash, verified, expires_at, created_at)
       VALUES (?, ?, 'login_2fa', ?, ?, 0, ?, ?)`
    ).run(challengeId, userRow.id, emailLower, secretHash, new Date(Date.now() + 10 * 60 * 1000).toISOString(), nowIso());

    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      linkChallengeId: challengeId,
      linkModeToken: status.linkModeToken,
      reason: status.limitReached ? 'daily_limit_reached' : 'smtp_unavailable',
      message: 'Daily OTP email limit reached. Switched automatically to Email Verification Link.'
    });
    return;
  }

  const rl = checkOtpRateLimit(emailLower, 'login_2fa');
  if (!rl.allowed) {
    res.status(429).json({ ok: false, error: rl.error, retryAfterSeconds: rl.retryAfterSeconds });
    return;
  }

  const emailOtp = String(crypto.randomInt(100000, 999999));
  const otpHash = hashOtpCode(emailOtp, emailLower, 'login_2fa');
  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(emailLower, 'login_2fa');
  db.prepare(
    `INSERT INTO user_otps (id, email, otp_code, type, verified, attempts, expires_at, created_at)
     VALUES (?, ?, ?, 'login_2fa', 0, 0, ?, ?)`
  ).run(generateId(), emailLower, otpHash, new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString(), nowIso());

  const mailRes = await sendTransactionalEmail({
    to: userRow.email,
    subject: 'LiveConnect 2-Step Sign-In Code',
    text: `Your 2-Step sign-in code is ${emailOtp} (expires in ${OTP_CONSTANTS.ttlMinutes} minutes).`,
    html: buildTwoStepOtpEmailHtml(emailOtp, OTP_CONSTANTS.ttlMinutes),
    countsTowardOtpQuota: true
  });

  if (mailRes.ok) {
    recordOtpSendEvent(emailLower, 'login_2fa');
    res.json({ ok: true, success: true, mode: 'otp', message: `New 6-digit code sent to ${userRow.email}.` });
    return;
  }

  const challengeId = `sul_${generateId().replace(/-/g, '').slice(0, 18)}`;
  const secretHash = crypto.createHash('sha256').update(crypto.randomBytes(24).toString('hex')).digest('hex');
  db.prepare(
    `INSERT INTO step_up_link_challenges (id, user_id, purpose, email, secret_hash, verified, expires_at, created_at)
     VALUES (?, ?, 'login_2fa', ?, ?, 0, ?, ?)`
  ).run(challengeId, userRow.id, emailLower, secretHash, new Date(Date.now() + 10 * 60 * 1000).toISOString(), nowIso());

  res.json({
    ok: true,
    success: true,
    mode: 'verification_link',
    linkChallengeId: challengeId,
    linkModeToken: issueLinkModeToken(emailLower, 'login_2fa'),
    reason: mailRes.reason === 'quota_exceeded' ? 'daily_limit_reached' : 'smtp_unavailable',
    message: 'Switched automatically to Email Verification Link or backup code.'
  });
});

authRouter.get('/two-step/link-status', (req, res) => {
  const challengeId = String(req.query?.challengeId || '').trim();
  if (!challengeId) {
    res.status(400).json({ ok: false, error: 'challengeId is required' });
    return;
  }
  const row = db
    .prepare(
      `SELECT id, verified, expires_at FROM step_up_link_challenges
       WHERE id = ? AND purpose = 'login_2fa' LIMIT 1`
    )
    .get(challengeId) as { id: string; verified: number; expires_at: string } | undefined;
  if (!row) {
    res.json({ ok: true, status: 'not_found' });
    return;
  }
  if (new Date(row.expires_at).getTime() < Date.now()) {
    res.json({ ok: true, status: 'expired' });
    return;
  }
  res.json({ ok: true, status: row.verified ? 'verified' : 'pending' });
});

// ---------- FORGOT & RESET PASSWORD (REAL SMTP + AUTO-SWITCH + CLOUD VAULT) ----------

authRouter.post('/forgot-password', async (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  if (!email || !email.includes('@')) {
    res.status(400).json({ error: 'Valid email is required' });
    return;
  }

  const user = findUserByEmail(email);
  const status = getVerificationStatus(email, 'reset');

  if (status.mode === 'verification_link') {
    const resetToken = crypto.randomBytes(24).toString('hex');
    if (user) {
      db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'reset');
      db.prepare(
        `INSERT INTO user_otps (id, email, otp_code, token, type, verified, attempts, expires_at, created_at)
         VALUES (?, ?, ?, ?, 'reset', 0, 0, ?, ?)`
      ).run(
        generateId(),
        email,
        hashOtpCode(crypto.randomBytes(12).toString('hex'), email, 'reset'),
        resetToken,
        new Date(Date.now() + 30 * 60 * 1000).toISOString(),
        nowIso()
      );
    }
    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      delivery: 'verification_link',
      reason: status.limitReached ? 'daily_limit_reached' : 'smtp_unavailable',
      linkModeToken: status.linkModeToken || issueLinkModeToken(email, 'reset'),
      message:
        'Daily OTP email limit reached — switched automatically to Password Reset Link. Use the link option below to reset your password.'
    });
    return;
  }

  const rl = checkOtpRateLimit(email, 'reset');
  if (!rl.allowed) {
    res.status(429).json({
      ok: false,
      error: rl.error,
      retryAfterSeconds: rl.retryAfterSeconds,
      reason: rl.reason
    });
    return;
  }

  if (user) {
    const code = String(crypto.randomInt(100000, 999999));
    const otpHash = hashOtpCode(code, email, 'reset');
    const resetToken = crypto.randomBytes(24).toString('hex');
    db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'reset');
    db.prepare(
      `INSERT INTO user_otps (id, email, otp_code, token, type, verified, attempts, expires_at, created_at)
       VALUES (?, ?, ?, ?, 'reset', 0, 0, ?, ?)`
    ).run(generateId(), email, otpHash, resetToken, new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString(), nowIso());

    const baseUrl = resolvePublicBaseUrl(req);
    const resetUrl = `${baseUrl}/?reset_token=${encodeURIComponent(resetToken)}&email=${encodeURIComponent(email)}`;
    const mailRes = await sendTransactionalEmail({
      to: email,
      subject: 'LiveConnect Password Reset Instructions',
      text: `Your LiveConnect password reset code is ${code} (expires in ${OTP_CONSTANTS.ttlMinutes} minutes). Reset link: ${resetUrl}`,
      html: buildPasswordResetEmailHtml(code, resetUrl, OTP_CONSTANTS.ttlMinutes),
      countsTowardOtpQuota: true
    });

    if (mailRes.ok) {
      recordOtpSendEvent(email, 'reset');
      res.json({
        ok: true,
        success: true,
        mode: 'otp',
        delivery: 'smtp',
        provider: mailRes.provider,
        message: 'If an account matches that email, a 6-digit password reset code and reset link have been sent.'
      });
      return;
    }

    // Provider hit quota or failed -> auto-switch seamlessly to verification_link
    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      delivery: 'verification_link',
      reason: mailRes.reason === 'quota_exceeded' ? 'daily_limit_reached' : 'smtp_unavailable',
      linkModeToken: issueLinkModeToken(email, 'reset'),
      message: 'Daily SMTP limit reached — switched automatically to Password Reset Link.'
    });
    return;
  }

  recordOtpSendEvent(email, 'reset');
  res.json({
    ok: true,
    success: true,
    mode: 'otp',
    delivery: 'smtp',
    message: 'If an account matches that email, a 6-digit password reset code and reset link have been sent.'
  });
});

authRouter.post('/reset-password', async (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const otpCode = String(req.body?.otpCode || '').replace(/\D/g, '').trim();
  const token = String(req.body?.token || '').trim();
  const linkModeToken = String(req.body?.linkModeToken || '').trim();
  const newPassword = String(req.body?.newPassword || '');
  const callerTok = extractCallerFirebaseToken(req);

  if (newPassword.length < 6) {
    res.status(400).json({ error: 'New password must be at least 6 characters' });
    return;
  }
  if (!token && !linkModeToken && (!email || !otpCode)) {
    res.status(400).json({ error: 'Provide your email with the 6-digit reset code or a valid reset link token' });
    return;
  }

  let targetEmail = email;
  let verified = false;

  if (linkModeToken && email && verifyLinkModeToken(linkModeToken, email, 'reset')) {
    // Strictly verify the Firebase ID token belongs to the target email and is verified
    const verifiedCaller = await verifyFirebaseIdTokenEmail(callerTok);
    if (!verifiedCaller || verifiedCaller.email !== email || !verifiedCaller.emailVerified) {
      res.status(403).json({
        error: 'Verified Firebase session matching this email is required for link-mode password reset. Use the Firebase password reset email link instead.'
      });
      return;
    }
    verified = true;
    targetEmail = email;
  } else if (token) {
    const row = db
      .prepare(
        `SELECT id, email, expires_at FROM user_otps
         WHERE token = ? AND type = 'reset' ${email ? 'AND LOWER(email) = LOWER(?)' : ''}
         ORDER BY created_at DESC LIMIT 1`
      )
      .get(...(email ? [token, email] : [token])) as { id: string; email: string; expires_at: string } | undefined;
    if (!row || new Date(row.expires_at).getTime() < Date.now()) {
      res.status(400).json({ error: 'Invalid or expired password reset link token.' });
      return;
    }
    targetEmail = row.email.toLowerCase();
    verified = true;
  } else {
    const row = db
      .prepare(
        `SELECT id, email, otp_code, attempts, expires_at FROM user_otps
         WHERE LOWER(email) = LOWER(?) AND type = 'reset' AND verified = 0
         ORDER BY created_at DESC LIMIT 1`
      )
      .get(email) as { id: string; email: string; otp_code: string; attempts: number; expires_at: string } | undefined;

    if (!row || new Date(row.expires_at).getTime() < Date.now()) {
      res.status(400).json({ error: 'This password reset code has expired. Request a new one.' });
      return;
    }
    if (Number(row.attempts || 0) >= OTP_CONSTANTS.maxAttempts) {
      db.prepare('DELETE FROM user_otps WHERE id = ?').run(row.id);
      res.status(429).json({ error: 'Maximum verification attempts reached (5). Request a new reset code.' });
      return;
    }
    if (!verifyOtpHash(otpCode, row.otp_code, email, 'reset')) {
      const nextAttempts = Number(row.attempts || 0) + 1;
      if (nextAttempts >= OTP_CONSTANTS.maxAttempts) {
        db.prepare('DELETE FROM user_otps WHERE id = ?').run(row.id);
        res.status(429).json({ error: 'Too many invalid attempts. Request a new reset code.' });
        return;
      }
      db.prepare('UPDATE user_otps SET attempts = ? WHERE id = ?').run(nextAttempts, row.id);
      res.status(400).json({
        error: `Invalid reset code. ${OTP_CONSTANTS.maxAttempts - nextAttempts} attempt(s) remaining.`
      });
      return;
    }
    targetEmail = row.email.toLowerCase();
    verified = true;
  }

  if (!verified) {
    res.status(400).json({ error: 'Unable to verify password reset request.' });
    return;
  }

  const user = findUserByEmail(targetEmail);
  if (!user) {
    res.status(404).json({ error: 'Account not found' });
    return;
  }

  const now = nowIso();
  db.prepare('UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?').run(
    hashPassword(newPassword),
    now,
    user.id
  );
  upsertUserSecurityPartial(user.id, { password_updated_at: now, updated_at: now });
  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(targetEmail, 'reset');
  db.prepare(
    `INSERT INTO security_alerts (id, user_id, type, title, detail, created_at)
     VALUES (?, ?, 'password_reset', 'Password Reset Completed', 'Your password was reset cleanly and synced to Cloud Vault.', ?)`
  ).run(generateId(), user.id, now);

  const credentialsVault = await persistCredentialsToFirestore(user.id, callerTok);

  res.json({
    ok: true,
    credentialsVault,
    message: 'Password updated! Sign in with your new password.'
  });
});

// ---------- REAL CRYPTOGRAPHIC PASSKEY (WEBAUTHN) SIGN-IN ----------

authRouter.post('/passkey/options', async (req, res) => {
  const identifier = String(req.body?.identifier || '').trim();
  const { rpID } = resolveWebAuthnContext(req);

  let userRow: DbUserRow | undefined;
  if (identifier) {
    if (identifier.includes('@') && !identifier.startsWith('@')) {
      userRow = findUserByEmail(identifier);
    } else {
      const prof = getProfileByUsername(cleanUsername(identifier.replace(/^@/, '')));
      if (prof) userRow = findUserById(prof.id);
    }
  }

  let allowCredentials: Array<{ id: string; transports?: AuthenticatorTransportFuture[] }> | undefined;
  if (userRow) {
    await restoreCredentialsFromFirestoreIfMissing(userRow.id, extractCallerFirebaseToken(req));
    const pks = db
      .prepare('SELECT credential_id, transports FROM passkeys WHERE user_id = ?')
      .all(userRow.id) as Array<{ credential_id: string; transports: string | null }>;
    if (pks.length > 0) {
      allowCredentials = pks.map((p) => {
        let transports: AuthenticatorTransportFuture[] | undefined;
        try {
          if (p.transports) {
            const parsed = JSON.parse(p.transports);
            if (Array.isArray(parsed)) transports = parsed;
          }
        } catch {}
        return { id: p.credential_id, transports };
      });
    }
  }

  const options = await generateAuthenticationOptions({
    rpID,
    userVerification: 'preferred',
    ...(allowCredentials ? { allowCredentials } : {})
  });

  const challengeId = `wac_${generateId().replace(/-/g, '')}`;
  const now = nowIso();
  const expiresAt = new Date(Date.now() + 5 * 60 * 1000).toISOString();
  db.prepare(
    `INSERT INTO webauthn_challenges (id, user_id, challenge, type, expires_at, created_at)
     VALUES (?, ?, ?, 'auth', ?, ?)`
  ).run(challengeId, userRow?.id || null, options.challenge, expiresAt, now);

  res.json({ ok: true, challengeId, options });
});

authRouter.post('/passkey/verify', async (req, res) => {
  const challengeId = String(req.body?.challengeId || '').trim();
  const response = req.body?.response;
  if (!challengeId || !response?.id) {
    res.status(400).json({ error: 'Challenge ID and WebAuthn assertion response are required' });
    return;
  }

  const chRow = db
    .prepare("SELECT * FROM webauthn_challenges WHERE id = ? AND type = 'auth' LIMIT 1")
    .get(challengeId) as { id: string; user_id: string | null; challenge: string; expires_at: string } | undefined;

  if (!chRow) {
    res.status(400).json({ error: 'Invalid or already used passkey challenge' });
    return;
  }
  db.prepare('DELETE FROM webauthn_challenges WHERE id = ?').run(challengeId);

  if (new Date(chRow.expires_at).getTime() < Date.now()) {
    res.status(400).json({ error: 'Passkey sign-in challenge expired. Please try again.' });
    return;
  }

  const pkRow = db
    .prepare('SELECT * FROM passkeys WHERE credential_id = ? LIMIT 1')
    .get(String(response.id)) as
    | { id: string; user_id: string; credential_id: string; public_key: string; counter: number; transports: string | null }
    | undefined;

  if (!pkRow) {
    res.status(401).json({ error: 'Passkey credential is not registered to any account' });
    return;
  }
  if (chRow.user_id && chRow.user_id !== pkRow.user_id) {
    res.status(401).json({ error: 'Passkey does not match the requested account' });
    return;
  }

  const userRow = findUserById(pkRow.user_id);
  if (!userRow) {
    res.status(404).json({ error: 'Account not found' });
    return;
  }
  if (findPermanentBanByIdentifier({ email: userRow.email, phone: userRow.phone || undefined })) {
    res.status(403).json({ error: 'This account has been permanently restricted' });
    return;
  }

  const { rpID, expectedOrigin } = resolveWebAuthnContext(req);
  let transports: AuthenticatorTransportFuture[] | undefined;
  try {
    if (pkRow.transports) {
      const parsed = JSON.parse(pkRow.transports);
      if (Array.isArray(parsed)) transports = parsed;
    }
  } catch {}

  try {
    const verification = await verifyAuthenticationResponse({
      response,
      expectedChallenge: chRow.challenge,
      expectedOrigin,
      expectedRPID: rpID,
      requireUserVerification: false,
      credential: {
        id: pkRow.credential_id,
        publicKey: new Uint8Array(Buffer.from(pkRow.public_key, 'base64url')),
        counter: Number(pkRow.counter || 0),
        transports
      }
    });

    if (!verification.verified) {
      res.status(401).json({ error: 'Passkey cryptographic verification failed' });
      return;
    }

    const now = nowIso();
    db.prepare('UPDATE passkeys SET counter = ?, last_used_at = ? WHERE id = ?').run(
      verification.authenticationInfo.newCounter,
      now,
      pkRow.id
    );
    void persistCredentialsToFirestore(userRow.id, extractCallerFirebaseToken(req));
    db.prepare('UPDATE profiles SET is_online = 1, last_seen = ?, updated_at = ? WHERE id = ?').run(
      now,
      now,
      userRow.id
    );
    recordActivityEvent({ eventType: 'login', userId: userRow.id });

    const session = createSessionForUser(userRow.id, DEFAULT_SESSION_TTL_DAYS, 'full', null, {
      platform: 'web',
      userAgent: String(req.headers['user-agent'] || '')
    });

    res.json({
      ok: true,
      token: session.access_token,
      ...buildUserBundle(userRow)
    });
  } catch (err) {
    res.status(401).json({
      error: err instanceof Error ? err.message : 'Passkey assertion verification failed'
    });
  }
});

authRouter.get('/me', requireAuth, async (req: AuthedRequest, res) => {
  const user = req.authUser!;
  if (!getProfileById(user.id)) {
    await restoreUserAndProfileFromFirestore(user.id, extractCallerFirebaseToken(req));
  }
  const bundle = buildUserBundle(findUserById(user.id) || user);
  const unreadNotifications = Number(
    (
      db
        .prepare('SELECT COUNT(*) as cnt FROM notifications WHERE user_id = ? AND is_read = 0')
        .get(user.id) as { cnt: number }
    )?.cnt || 0
  );
  const maintenanceMode =
    db.prepare("SELECT value FROM app_settings WHERE key = 'maintenanceMode'").get() as
      | { value: string }
      | undefined;

  res.json({
    ok: true,
    ...bundle,
    unreadNotifications,
    maintenanceMode: maintenanceMode?.value === 'true'
  });
});

authRouter.post('/logout', requireAuth, (req: AuthedRequest, res) => {
  if (req.authUser) {
    db.prepare('UPDATE profiles SET is_online = 0, last_seen = ? WHERE id = ?').run(nowIso(), req.authUser.id);
  }
  if (req.authToken) {
    deleteSessionToken(req.authToken);
  }
  res.json({ ok: true });
});

authRouter.delete('/account', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const confirmText = String(req.body?.confirmText || '').trim().toUpperCase();
  const password = String(req.body?.password || '');

  if (confirmText !== 'DELETE') {
    res.status(400).json({ error: 'Type DELETE to confirm permanent account removal' });
    return;
  }
  if (user.password_hash && password && !verifyPassword(password, user.password_hash)) {
    res.status(401).json({ error: 'Incorrect current password' });
    return;
  }

  deleteAccountCompletely(user.id, false);
  res.json({ ok: true, deleted: true });
});
