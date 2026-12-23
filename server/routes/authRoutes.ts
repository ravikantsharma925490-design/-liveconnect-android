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
  findPermanentBanByIdentifier,
  findUserByEmail,
  findUserById,
  generateId,
  getProfileById,
  getProfileByUsername,
  hashPassword,
  recordActivityEvent,
  SUPER_ADMIN_EMAIL,
  upsertProfile,
  verifyPassword,
  type DbUserRow
} from '../db';
import {
  buildOtpEmailHtml,
  buildPasswordResetEmailHtml,
  isSmtpConfigured,
  resolvePublicBaseUrl,
  sendTransactionalEmail
} from '../email';
import { resolveWebAuthnContext } from '../webauthn';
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

authRouter.post('/signup/request-otp', async (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const username = cleanUsername(String(req.body?.username || ''));
  const phone = String(req.body?.phoneNumber || '').replace(/\s+/g, '').trim();
  const age = Number(req.body?.age || 0);

  if (!email || !email.includes('@')) {
    res.status(400).json({ error: 'Valid email address is required' });
    return;
  }
  if (!Number.isFinite(age) || age < 18) {
    res.status(400).json({ error: 'You must be 18 years or older to join LiveConnect' });
    return;
  }
  if (username.length < 3) {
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
  if (getProfileByUsername(username)) {
    res.status(409).json({ error: 'This @username is already taken' });
    return;
  }

  const otpCode = String(crypto.randomInt(100000, 999999));
  const verifyToken = crypto.randomBytes(24).toString('hex');
  const otpId = generateId();
  const now = nowIso();
  const expiresAt = new Date(Date.now() + 10 * 60 * 1000).toISOString();

  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'signup');
  db.prepare(
    `INSERT INTO user_otps (id, email, otp_code, token, type, verified, expires_at, created_at)
     VALUES (?, ?, ?, ?, 'signup', 0, ?, ?)`
  ).run(otpId, email, otpCode, verifyToken, expiresAt, now);

  const baseUrl = resolvePublicBaseUrl(req);
  const verificationLink = `${baseUrl}/?signup_verify_token=${encodeURIComponent(verifyToken)}&email=${encodeURIComponent(email)}`;
  const isProd = process.env.NODE_ENV === 'production';

  const mailRes = await sendTransactionalEmail({
    to: email,
    subject: 'LiveConnect 6-Digit Email Verification Code',
    text: `Your LiveConnect verification code is ${otpCode} (expires in 10 minutes). Or verify at: ${verificationLink}`,
    html: buildOtpEmailHtml(otpCode, 10, verificationLink),
    countsTowardOtpQuota: true
  });

  if (mailRes.ok) {
    res.json({
      ok: true,
      email,
      expiresInMinutes: 10,
      delivery: 'smtp'
    });
    return;
  }

  if (mailRes.reason === 'quota_exceeded') {
    res.json({
      ok: true,
      email,
      expiresInMinutes: 10,
      delivery: 'verification_link',
      verificationLink,
      message: 'Daily SMTP OTP quota reached — use the verification link to complete signup.'
    });
    return;
  }

  if (mailRes.reason === 'smtp_unconfigured') {
    if (isProd) {
      res.status(503).json({
        error: 'Email service (SMTP) is not configured on this server. Set SMTP_HOST, SMTP_USER, and SMTP_PASS.'
      });
      return;
    }
    res.json({
      ok: true,
      email,
      expiresInMinutes: 10,
      delivery: 'in_app_preview',
      otpPreview: otpCode
    });
    return;
  }

  res.status(502).json({
    error: `Unable to send verification email: ${mailRes.error || 'SMTP delivery failed'}`
  });
});

authRouter.post('/signup/verify-otp', (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const otpCode = String(req.body?.otpCode || '').trim();
  const verifyToken = String(req.body?.verifyToken || '').trim();
  const password = String(req.body?.password || '');
  const username = cleanUsername(String(req.body?.username || ''));
  const displayName = String(req.body?.displayName || username).trim().slice(0, 80);
  const phoneNumber = String(req.body?.phoneNumber || '').replace(/\s+/g, '').trim() || null;
  const age = Math.max(18, Number(req.body?.age || 18));
  const country = String(req.body?.country || 'India').trim().slice(0, 64);

  if (!email || (!otpCode && !verifyToken) || password.length < 6 || username.length < 3) {
    res.status(400).json({ error: 'Complete email, verification code or link token, password (6+ chars), and username' });
    return;
  }

  const otpRow = (verifyToken
    ? db
        .prepare(
          `SELECT * FROM user_otps WHERE LOWER(email) = LOWER(?) AND token = ? AND type = 'signup' ORDER BY created_at DESC LIMIT 1`
        )
        .get(email, verifyToken)
    : db
        .prepare(
          `SELECT * FROM user_otps WHERE LOWER(email) = LOWER(?) AND otp_code = ? AND type = 'signup' ORDER BY created_at DESC LIMIT 1`
        )
        .get(email, otpCode)) as { id: string; expires_at: string } | undefined;

  if (!otpRow) {
    res.status(400).json({ error: 'Invalid verification code or verification link' });
    return;
  }
  if (new Date(otpRow.expires_at).getTime() < Date.now()) {
    res.status(400).json({ error: 'This verification code has expired. Request a new code.' });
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
    JSON.stringify({ provider: 'email', age_confirmed: true }),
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

  res.status(201).json({
    ok: true,
    token: session.access_token,
    ...buildUserBundle(createdUser)
  });
});

authRouter.post('/login', (req, res) => {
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

  if (!userRow || !verifyPassword(password, userRow.password_hash)) {
    res.status(401).json({ error: 'Invalid credentials' });
    return;
  }

  const secRow = db
    .prepare('SELECT two_step_enabled, totp_secret_enc FROM user_security WHERE user_id = ? LIMIT 1')
    .get(userRow.id) as { two_step_enabled: number; totp_secret_enc: string | null } | undefined;

  if (secRow?.two_step_enabled && secRow.totp_secret_enc) {
    if (!totpCode) {
      res.status(202).json({
        requiresTwoStep: true,
        message: 'Enter your 6-digit authenticator code or backup code to continue.'
      });
      return;
    }
    const validTotp = verifyTotp(secRow.totp_secret_enc, totpCode);
    let validBackup = false;
    if (!validTotp) {
      const codeHash = crypto.createHash('sha256').update(totpCode.toUpperCase()).digest('hex');
      const bk = db
        .prepare('SELECT id FROM backup_codes WHERE user_id = ? AND code_hash = ? AND used_at IS NULL LIMIT 1')
        .get(userRow.id, codeHash) as { id: string } | undefined;
      if (bk) {
        validBackup = true;
        db.prepare('UPDATE backup_codes SET used_at = ? WHERE id = ?').run(nowIso(), bk.id);
      }
    }
    if (!validTotp && !validBackup) {
      res.status(401).json({ error: 'Invalid 2-Step verification code' });
      return;
    }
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

authRouter.post('/firebase-sync', (req, res) => {
  const uid = String(req.body?.uid || '').trim();
  const email = String(req.body?.email || '').trim().toLowerCase();
  const displayName = String(req.body?.displayName || '').trim() || email.split('@')[0] || 'User';
  const photoURL = req.body?.photoURL ? String(req.body.photoURL).trim() : null;
  const provider = String(req.body?.provider || 'google').trim();

  if (!uid || !email) {
    res.status(400).json({ error: 'Firebase uid and email are required' });
    return;
  }

  const banned = findPermanentBanByIdentifier({ email });
  if (banned) {
    res.status(403).json({ error: 'This account has been permanently restricted' });
    return;
  }

  let existing = findUserById(uid) || findUserByEmail(email);
  const now = nowIso();
  const isSuper = email === SUPER_ADMIN_EMAIL.toLowerCase();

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
    upsertProfile({
      id: uid,
      username: candidate,
      display_name: displayName,
      avatar_url: photoURL,
      email,
      age: 18,
      is_online: true,
      is_verified: isSuper
    });
    existing = findUserById(uid)!;
  } else {
    const existingProfile = getProfileById(existing.id);
    if (!existingProfile) {
      const candidate = cleanUsername(email.split('@')[0] || 'user') || `user_${existing.id.slice(0, 6)}`;
      upsertProfile({
        id: existing.id,
        username: getProfileByUsername(candidate) ? `${candidate}_${crypto.randomInt(10, 99)}` : candidate,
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
  }

  const session = createSessionForUser(existing.id, DEFAULT_SESSION_TTL_DAYS, 'full', null, {
    platform: 'web',
    userAgent: String(req.headers['user-agent'] || '')
  });

  res.json({
    ok: true,
    token: session.access_token,
    ...buildUserBundle(existing)
  });
});

authRouter.post('/forgot-password', async (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  if (!email || !email.includes('@')) {
    res.status(400).json({ error: 'Valid email is required' });
    return;
  }
  const user = findUserByEmail(email);
  const isProd = process.env.NODE_ENV === 'production';
  const smtpReady = isSmtpConfigured();

  let otpPreview: string | undefined;
  let delivery: 'smtp' | 'reset_link_fallback' | 'in_app_preview' | 'none' = 'none';
  let resetLinkFallback: string | undefined;

  if (user) {
    const code = String(crypto.randomInt(100000, 999999));
    const resetToken = crypto.randomBytes(24).toString('hex');
    db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'reset');
    db.prepare(
      `INSERT INTO user_otps (id, email, otp_code, token, type, verified, expires_at, created_at)
       VALUES (?, ?, ?, ?, 'reset', 0, ?, ?)`
    ).run(generateId(), email, code, resetToken, new Date(Date.now() + 15 * 60 * 1000).toISOString(), nowIso());

    const baseUrl = resolvePublicBaseUrl(req);
    const resetUrl = `${baseUrl}/?reset_token=${encodeURIComponent(resetToken)}&email=${encodeURIComponent(email)}`;
    const mailRes = await sendTransactionalEmail({
      to: email,
      subject: 'LiveConnect Password Reset Instructions',
      text: `Your LiveConnect password reset code is ${code} (expires in 15 minutes). Reset link: ${resetUrl}`,
      html: buildPasswordResetEmailHtml(code, resetUrl, 15),
      countsTowardOtpQuota: true
    });

    if (mailRes.ok) {
      delivery = 'smtp';
    } else if (mailRes.reason === 'quota_exceeded') {
      delivery = 'reset_link_fallback';
      resetLinkFallback = resetUrl;
    } else if (mailRes.reason === 'smtp_unconfigured') {
      if (!isProd) {
        delivery = 'in_app_preview';
        otpPreview = code;
      } else {
        res.status(503).json({
          error: 'Email service (SMTP) is not configured on this server. Set SMTP_HOST, SMTP_USER, and SMTP_PASS.'
        });
        return;
      }
    } else {
      res.status(502).json({ error: `Unable to send password reset email: ${mailRes.error || 'SMTP error'}` });
      return;
    }
  }

  res.json({
    ok: true,
    delivery,
    ...(resetLinkFallback ? { resetLink: resetLinkFallback } : {}),
    ...(!isProd && !smtpReady && otpPreview ? { otpPreview } : {}),
    message: 'If an account matches that email, a 6-digit password reset code and reset link have been issued.'
  });
});

authRouter.post('/reset-password', (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const otpCode = String(req.body?.otpCode || '').trim();
  const token = String(req.body?.token || '').trim();
  const newPassword = String(req.body?.newPassword || '');

  if (newPassword.length < 6) {
    res.status(400).json({ error: 'New password must be at least 6 characters' });
    return;
  }
  if (!token && (!email || !otpCode)) {
    res.status(400).json({ error: 'Provide your email with the 6-digit reset code or a valid reset token' });
    return;
  }

  const row = (token
    ? db
        .prepare(
          `SELECT * FROM user_otps WHERE token = ? AND type = 'reset' ${email ? 'AND LOWER(email) = LOWER(?)' : ''} ORDER BY created_at DESC LIMIT 1`
        )
        .get(...(email ? [token, email] : [token]))
    : db
        .prepare(
          `SELECT * FROM user_otps WHERE LOWER(email) = LOWER(?) AND otp_code = ? AND type = 'reset' ORDER BY created_at DESC LIMIT 1`
        )
        .get(email, otpCode)) as { id: string; email: string; expires_at: string } | undefined;

  if (!row) {
    res.status(400).json({ error: 'Invalid password reset code or link token' });
    return;
  }
  if (new Date(row.expires_at).getTime() < Date.now()) {
    res.status(400).json({ error: 'This password reset code has expired. Request a new one.' });
    return;
  }

  const user = findUserByEmail(row.email);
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
  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(row.email, 'reset');
  db.prepare(
    `INSERT INTO security_alerts (id, user_id, type, title, detail, created_at) VALUES (?, ?, 'password_reset', 'Password Reset Completed', 'Your password was reset cleanly.', ?)`
  ).run(generateId(), user.id, now);

  res.json({
    ok: true,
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

authRouter.get('/me', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const bundle = buildUserBundle(user);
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
