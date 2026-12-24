import { Router } from 'express';
import crypto from 'node:crypto';
import {
  db,
  findPermanentBanByIdentifier,
  findUserByEmail,
  generateId,
  getAppSetting,
  getProfileById,
  getProfileByUsername,
  getSocialMediaHandles,
  listBannedWords,
  recordActivityEvent
} from '../db';
import {
  buildOtpEmailHtml,
  buildPasswordResetEmailHtml,
  buildTwoStepOtpEmailHtml,
  checkOtpRateLimit,
  getVerificationStatus,
  hashOtpCode,
  isSmtpConfigured,
  issueLinkModeToken,
  OTP_CONSTANTS,
  recordOtpSendEvent,
  resolvePublicBaseUrl,
  sendTransactionalEmail,
  verifyOtpHash
} from '../email';
import {
  cleanUsername,
  nowIso,
  optionalAuth,
  requireAuth,
  requireStaff,
  type AuthedRequest
} from '../middleware';

export const androidAuthCompatRouter = Router();

function hashPhone(phone: string): string {
  const secret = process.env.PHONE_HASH_SECRET || 'liveconnect-phone-salt-v1';
  return crypto.createHmac('sha256', secret).update(phone.trim()).digest('hex');
}

function makeId(prefix: string): string {
  return `${prefix}_${generateId()}`;
}

function sha256Hex(value: string): string {
  return crypto.createHash('sha256').update(value).digest('hex');
}

// ---------- AUTH COMPAT (/api/auth/*) ----------

androidAuthCompatRouter.post('/auth/precheck', (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const username = cleanUsername(String(req.body?.username || ''));
  const phone = String(req.body?.phoneNumber || req.body?.phone || '').replace(/\s+/g, '').trim();
  const age = req.body?.age !== undefined ? Number(req.body.age) : null;

  if (age !== null && (!Number.isFinite(age) || age < 18)) {
    res.status(400).json({ ok: false, error: 'You must be at least 18 years old to join LiveConnect.' });
    return;
  }
  if (email) {
    const banned = findPermanentBanByIdentifier({ email });
    if (banned) {
      res.status(403).json({ ok: false, error: 'This account identifier is permanently restricted.' });
      return;
    }
    if (findUserByEmail(email)) {
      res.status(409).json({ ok: false, error: 'An account with this email already exists.' });
      return;
    }
  }
  if (username) {
    const existing = getProfileByUsername(username);
    if (existing) {
      res.status(409).json({ ok: false, error: 'Username is already taken.' });
      return;
    }
  }
  if (phone) {
    const pHash = hashPhone(phone);
    const existingPhone = db
      .prepare('SELECT id FROM profiles WHERE phone_number = ? OR phone_hash = ? LIMIT 1')
      .get(phone, pHash);
    if (existingPhone) {
      res.status(409).json({ ok: false, error: 'Phone number is already registered.' });
      return;
    }
  }
  res.json({ ok: true });
});

androidAuthCompatRouter.post('/auth/otp/send', async (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  if (!email || !email.includes('@')) {
    res.status(400).json({ ok: false, error: 'Valid email is required' });
    return;
  }
  const type = String(req.body?.type || 'signup').trim();
  const status = getVerificationStatus(email, type === 'reset' ? 'reset' : 'signup');
  const expiresAt = new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString();

  if (status.mode === 'verification_link') {
    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      limitReached: status.limitReached,
      reason: status.limitReached ? 'daily_limit_reached' : 'smtp_unavailable',
      linkModeToken: status.linkModeToken,
      expiresAt
    });
    return;
  }

  const rl = checkOtpRateLimit(email, type);
  if (!rl.allowed) {
    res.status(429).json({ ok: false, error: rl.error, retryAfterSeconds: rl.retryAfterSeconds });
    return;
  }

  const otp = String(crypto.randomInt(100000, 999999));
  const otpHash = hashOtpCode(otp, email, type);
  const now = nowIso();

  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, type);
  db.prepare(
    'INSERT INTO user_otps (id, email, otp_code, type, verified, attempts, expires_at, created_at) VALUES (?, ?, ?, ?, 0, 0, ?, ?)'
  ).run(makeId('otp'), email, otpHash, type, expiresAt, now);

  const delivery = await sendTransactionalEmail({
    to: email,
    subject: 'Your LiveConnect verification code',
    html: buildOtpEmailHtml(otp, OTP_CONSTANTS.ttlMinutes),
    text: `Your LiveConnect verification code is ${otp}. It expires in ${OTP_CONSTANTS.ttlMinutes} minutes.`,
    countsTowardOtpQuota: true
  });

  if (!delivery.ok) {
    db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, type);
    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      limitReached: delivery.reason === 'quota_exceeded',
      reason: delivery.reason === 'quota_exceeded' ? 'daily_limit_reached' : 'smtp_unavailable',
      linkModeToken: issueLinkModeToken(email, type === 'reset' ? 'reset' : 'signup'),
      expiresAt
    });
    return;
  }

  recordOtpSendEvent(email, type);
  res.json({
    ok: true,
    success: true,
    mode: 'otp',
    limitReached: false,
    expiresAt
  });
});

androidAuthCompatRouter.post('/auth/otp/verify', (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const code = String(req.body?.code || req.body?.otp || '').replace(/\D/g, '');
  const type = String(req.body?.type || 'signup').trim();
  if (!email || code.length !== 6) {
    res.status(400).json({ ok: false, error: 'Email and 6-digit code are required' });
    return;
  }
  const row = db
    .prepare(
      `SELECT id, otp_code, type, attempts, expires_at FROM user_otps
       WHERE LOWER(email) = LOWER(?) AND verified = 0
       ORDER BY created_at DESC LIMIT 1`
    )
    .get(email) as { id: string; otp_code: string; type: string; attempts: number; expires_at: string } | undefined;

  if (!row || new Date(row.expires_at).getTime() < Date.now()) {
    res.status(400).json({ ok: false, error: 'Verification code expired or not found' });
    return;
  }
  if (Number(row.attempts || 0) >= OTP_CONSTANTS.maxAttempts) {
    db.prepare('DELETE FROM user_otps WHERE id = ?').run(row.id);
    res.status(429).json({ ok: false, error: 'Too many invalid attempts. Request a new code.' });
    return;
  }
  if (!verifyOtpHash(code, row.otp_code, email, row.type || type)) {
    const nextAttempts = Number(row.attempts || 0) + 1;
    db.prepare('UPDATE user_otps SET attempts = ? WHERE id = ?').run(nextAttempts, row.id);
    res.status(400).json({ ok: false, error: 'Invalid verification code' });
    return;
  }
  db.prepare('UPDATE user_otps SET verified = 1 WHERE id = ?').run(row.id);
  res.json({ ok: true, verified: true });
});

androidAuthCompatRouter.post('/auth/2fa/send', async (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  if (!email || !email.includes('@')) {
    res.status(400).json({ ok: false, error: 'Valid email is required' });
    return;
  }
  const status = getVerificationStatus(email, 'login_2fa');
  const expiresAt = new Date(Date.now() + OTP_CONSTANTS.ttlMinutes * 60 * 1000).toISOString();

  if (status.mode === 'verification_link') {
    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      limitReached: status.limitReached,
      reason: status.limitReached ? 'daily_limit_reached' : 'smtp_unavailable',
      linkModeToken: status.linkModeToken,
      expiresAt
    });
    return;
  }

  const rl = checkOtpRateLimit(email, 'login_2fa');
  if (!rl.allowed) {
    res.status(429).json({ ok: false, error: rl.error, retryAfterSeconds: rl.retryAfterSeconds });
    return;
  }

  const otp = String(crypto.randomInt(100000, 999999));
  const otpHash = hashOtpCode(otp, email, 'login_2fa');
  const now = nowIso();

  db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'login_2fa');
  db.prepare(
    'INSERT INTO user_otps (id, email, otp_code, type, verified, attempts, expires_at, created_at) VALUES (?, ?, ?, ?, 0, 0, ?, ?)'
  ).run(makeId('otp'), email, otpHash, 'login_2fa', expiresAt, now);

  const delivery = await sendTransactionalEmail({
    to: email,
    subject: 'Your LiveConnect 2-Step Verification code',
    html: buildTwoStepOtpEmailHtml(otp, OTP_CONSTANTS.ttlMinutes),
    text: `Your LiveConnect 2-Step Verification code is ${otp}.`,
    countsTowardOtpQuota: true
  });

  if (!delivery.ok) {
    db.prepare('DELETE FROM user_otps WHERE LOWER(email) = LOWER(?) AND type = ?').run(email, 'login_2fa');
    res.json({
      ok: true,
      success: true,
      mode: 'verification_link',
      limitReached: delivery.reason === 'quota_exceeded',
      reason: delivery.reason === 'quota_exceeded' ? 'daily_limit_reached' : 'smtp_unavailable',
      linkModeToken: issueLinkModeToken(email, 'login_2fa'),
      expiresAt
    });
    return;
  }

  recordOtpSendEvent(email, 'login_2fa');
  res.json({
    ok: true,
    success: true,
    mode: 'otp',
    limitReached: false,
    expiresAt
  });
});

androidAuthCompatRouter.post('/auth/2fa/verify', (req, res) => {
  const email = String(req.body?.email || '').trim().toLowerCase();
  const code = String(req.body?.code || req.body?.otp || '').replace(/\D/g, '');
  if (code.length !== 6) {
    res.status(400).json({ ok: false, error: 'Valid 6-digit code is required' });
    return;
  }
  const row = email
    ? (db
        .prepare(
          `SELECT id, otp_code, type, attempts, expires_at FROM user_otps
           WHERE LOWER(email) = LOWER(?) AND verified = 0
           ORDER BY created_at DESC LIMIT 1`
        )
        .get(email) as { id: string; otp_code: string; type: string; attempts: number; expires_at: string } | undefined)
    : undefined;
  if (!row || new Date(row.expires_at).getTime() < Date.now()) {
    res.status(400).json({ ok: false, error: 'Invalid or expired code' });
    return;
  }
  if (Number(row.attempts || 0) >= OTP_CONSTANTS.maxAttempts) {
    db.prepare('DELETE FROM user_otps WHERE id = ?').run(row.id);
    res.status(429).json({ ok: false, error: 'Too many invalid attempts. Request a new code.' });
    return;
  }
  if (!verifyOtpHash(code, row.otp_code, email, row.type || 'login_2fa')) {
    const nextAttempts = Number(row.attempts || 0) + 1;
    db.prepare('UPDATE user_otps SET attempts = ? WHERE id = ?').run(nextAttempts, row.id);
    res.status(400).json({ ok: false, error: 'Invalid or expired code' });
    return;
  }
  db.prepare('UPDATE user_otps SET verified = 1 WHERE id = ?').run(row.id);
  res.json({ ok: true, verified: true });
});

androidAuthCompatRouter.post('/auth/step-up/link', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const email = String(req.body?.email || me.email).trim().toLowerCase();
  const purpose = String(req.body?.purpose || 'step_up').trim();
  const rawToken = crypto.randomBytes(24).toString('hex');
  const id = makeId('sul');
  const now = nowIso();
  const expiresAt = new Date(Date.now() + 15 * 60 * 1000).toISOString();

  db.prepare(
    `INSERT INTO step_up_link_challenges (id, user_id, purpose, email, secret_hash, verified, expires_at, created_at)
     VALUES (?, ?, ?, ?, ?, 0, ?, ?)`
  ).run(id, me.id, purpose, email, sha256Hex(rawToken), expiresAt, now);

  const link = `${resolvePublicBaseUrl(req)}/?step_up_token=${encodeURIComponent(rawToken)}&id=${encodeURIComponent(id)}`;
  await sendTransactionalEmail({
    to: email,
    subject: 'Confirm your LiveConnect action',
    html: buildPasswordResetEmailHtml('', link, 15),
    text: `Confirm your LiveConnect security action: ${link}`
  });

  res.json({ ok: true, challengeId: id, expiresAt });
});

androidAuthCompatRouter.post('/auth/sessions/revoke-others', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const keepToken = req.authToken || '';
  const now = nowIso();
  db.prepare('DELETE FROM sessions WHERE user_id = ? AND token != ?').run(me, keepToken);
  db.prepare('UPDATE users SET sessions_invalidated_before = ?, updated_at = ? WHERE id = ?').run(now, now, me);
  res.json({ ok: true });
});

androidAuthCompatRouter.post('/auth/passkey/register/verify', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const credentialId = String(req.body?.credentialId || '').trim();
  const publicKey = String(req.body?.publicKey || '').trim();
  const name = String(req.body?.name || 'Android Passkey').trim().slice(0, 80);
  const transports = String(req.body?.transports || 'internal').trim();
  if (!credentialId || !publicKey) {
    res.status(400).json({ ok: false, error: 'credentialId and publicKey are required' });
    return;
  }
  const id = makeId('pk');
  const now = nowIso();
  db.prepare(
    `INSERT INTO passkeys (id, user_id, credential_id, public_key, counter, transports, name, created_at)
     VALUES (?, ?, ?, ?, 0, ?, ?, ?)`
  ).run(id, me, credentialId, publicKey, transports, name, now);
  res.json({ ok: true, passkey: { id, credentialId, name, createdAt: now } });
});

// ---------- PROFILE COMPAT ----------

androidAuthCompatRouter.patch('/users/privacy', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const updates: string[] = [];
  const params: unknown[] = [];

  if (req.body?.isPrivate !== undefined || req.body?.is_private !== undefined) {
    updates.push('is_private = ?');
    params.push(req.body?.isPrivate ?? req.body?.is_private ? 1 : 0);
  }
  if (req.body?.findFriendsEnabled !== undefined || req.body?.find_friends_enabled !== undefined) {
    updates.push('find_friends_enabled = ?');
    params.push(req.body?.findFriendsEnabled ?? req.body?.find_friends_enabled ? 1 : 0);
  }
  if (req.body?.useMyLocation !== undefined || req.body?.use_my_location !== undefined) {
    updates.push('use_my_location = ?');
    params.push(req.body?.useMyLocation ?? req.body?.use_my_location ? 1 : 0);
  }
  if (updates.length > 0) {
    updates.push('updated_at = ?');
    params.push(nowIso(), me);
    db.prepare(`UPDATE profiles SET ${updates.join(', ')} WHERE id = ?`).run(...(params as any[]));
  }
  res.json({ ok: true, profile: getProfileById(me) });
});

androidAuthCompatRouter.post('/profile/privacy', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const isPrivate = req.body?.isPrivate ?? req.body?.is_private ? 1 : 0;
  db.prepare('UPDATE profiles SET is_private = ?, updated_at = ? WHERE id = ?').run(isPrivate, nowIso(), me);
  res.json({ ok: true, isPrivate: Boolean(isPrivate) });
});

androidAuthCompatRouter.post('/profile/find-friends', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const enabled = req.body?.enabled ? 1 : 0;
  db.prepare('UPDATE profiles SET find_friends_enabled = ?, updated_at = ? WHERE id = ?').run(enabled, nowIso(), me);
  res.json({ ok: true, enabled: Boolean(enabled) });
});

androidAuthCompatRouter.post('/profile/location', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const country = req.body?.country ? String(req.body.country).trim().slice(0, 80) : null;
  const region = req.body?.region ? String(req.body.region).trim().slice(0, 80) : null;
  const city = req.body?.city ? String(req.body.city).trim().slice(0, 80) : null;
  const source = String(req.body?.source || 'gps').trim().slice(0, 32);
  db.prepare(
    'UPDATE profiles SET country = COALESCE(?, country), region = ?, city = ?, location_source = ?, updated_at = ? WHERE id = ?'
  ).run(country, region, city, source, nowIso(), me);
  res.json({ ok: true });
});

androidAuthCompatRouter.post('/profile/bubble-style', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const bubbleStyle = String(req.body?.bubbleStyle || req.body?.bubble_style || 'default').trim().slice(0, 40);
  db.prepare('UPDATE profiles SET bubble_style = ?, updated_at = ? WHERE id = ?').run(bubbleStyle, nowIso(), me);
  res.json({ ok: true, bubbleStyle });
});

// ---------- APP CONFIG, TELEMETRY & MODERATION ----------

androidAuthCompatRouter.get('/app/config', optionalAuth, (_req, res) => {
  const bannedWords = listBannedWords().map((w: any) => ({
    id: w.id,
    word: w.word,
    matchMode: w.match_mode || 'substring',
    action: w.action || 'block',
    createdAt: w.created_at
  }));
  res.json({
    ok: true,
    appName: 'LiveConnect',
    maintenanceMode: getAppSetting('maintenance_mode', 'false') === 'true',
    warningThreshold: Number(getAppSetting('warning_threshold', '3')) || 3,
    socialHandles: getSocialMediaHandles(),
    bannedWords
  });
});

androidAuthCompatRouter.post('/app/telemetry', optionalAuth, (req: AuthedRequest, res) => {
  const eventType = String(req.body?.eventType || 'app_event').trim().slice(0, 80);
  const userId = req.authUser?.id || null;
  try {
    recordActivityEvent(eventType, userId, null, null);
  } catch {
    // Non-fatal telemetry logging
  }
  res.json({ ok: true });
});

androidAuthCompatRouter.post('/moderation/check-text', optionalAuth, (req, res) => {
  const text = String(req.body?.text || '');
  const lower = text.toLowerCase();
  const rules = listBannedWords() as Array<{ word: string; word_lower: string; match_mode: string; action: string }>;
  const matchedWords: string[] = [];
  let blocked = false;
  let flagged = false;

  for (const r of rules) {
    const target = (r.word_lower || r.word || '').toLowerCase();
    if (!target) continue;
    const hit =
      r.match_mode === 'exact'
        ? lower.trim() === target
        : r.match_mode === 'word'
          ? new RegExp(`\\b${target.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}\\b`, 'i').test(text)
          : lower.includes(target);
    if (hit) {
      matchedWords.push(r.word);
      if (r.action === 'flag') flagged = true;
      else blocked = true;
    }
  }
  res.json({
    ok: true,
    blocked,
    flagged,
    matchedWords,
    errorMessage: blocked ? 'Your text contains restricted language.' : null
  });
});

androidAuthCompatRouter.post('/media/transcode', requireAuth, (_req, res) => {
  // Server-side ffmpeg transcode is optional; return graceful no-op so Android uses original uploaded URL.
  res.json({ ok: true, transcoded: false, url: null });
});

// ---------- ACCOUNT STATUS / EXPORT / DEACTIVATE / TEMPLATES / WARNINGS ----------

androidAuthCompatRouter.get('/account/status', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const warnings = db
    .prepare('SELECT * FROM user_warnings WHERE user_id = ? ORDER BY created_at DESC LIMIT 50')
    .all(me.id);
  const bans = db
    .prepare('SELECT * FROM bans WHERE user_id = ? ORDER BY created_at DESC LIMIT 20')
    .all(me.id);
  res.json({
    ok: true,
    status: me.status || 'active',
    strikeCount: Number(me.strike_count || 0),
    banReason: me.ban_reason || null,
    ruleBroken: me.rule_broken || null,
    banUntil: me.ban_until || null,
    restrictedUntil: me.restricted_until || null,
    scheduledDeletionAt: me.scheduled_deletion_at || null,
    warningThreshold: Number(getAppSetting('warning_threshold', '3')) || 3,
    warnings,
    bans
  });
});

androidAuthCompatRouter.get('/account/export-data', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const profile = getProfileById(me.id);
  const messages = db
    .prepare('SELECT id, conversation_id, content, media_type, created_at FROM messages WHERE sender_id = ? ORDER BY created_at DESC LIMIT 500')
    .all(me.id);
  const follows = db
    .prepare('SELECT following_id, created_at FROM follows WHERE follower_id = ?')
    .all(me.id);
  const calls = db
    .prepare('SELECT id, caller_id, callee_id, call_type, status, started_at, ended_at FROM calls WHERE caller_id = ? OR callee_id = ? ORDER BY started_at DESC LIMIT 200')
    .all(me.id, me.id);
  res.json({
    ok: true,
    exportedAt: nowIso(),
    account: { id: me.id, email: me.email, status: me.status, createdAt: me.created_at },
    profile,
    messages,
    follows,
    calls
  });
});

androidAuthCompatRouter.post('/account/deactivate', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const now = nowIso();
  db.prepare("UPDATE users SET status = 'deactivated', updated_at = ? WHERE id = ?").run(now, me);
  db.prepare('DELETE FROM sessions WHERE user_id = ?').run(me);
  res.json({ ok: true, status: 'deactivated' });
});

androidAuthCompatRouter.get('/account/templates', requireAuth, (_req, res) => {
  res.json({
    ok: true,
    templates: [
      { id: 'harassment', label: 'Harassment or bullying', category: 'safety' },
      { id: 'spam', label: 'Spam or scam', category: 'spam' },
      { id: 'impersonation', label: 'Impersonation', category: 'identity' },
      { id: 'appeal_review', label: 'Request review of restriction', category: 'appeal' }
    ]
  });
});

androidAuthCompatRouter.post('/app/warnings/ack', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const ids = Array.isArray(req.body?.warningIds) ? req.body.warningIds.map(String).filter(Boolean) : [];
  if (ids.length > 0) {
    const stmt = db.prepare('UPDATE user_warnings SET acknowledged = 1 WHERE id = ? AND user_id = ?');
    for (const id of ids) stmt.run(id, me);
  }
  res.json({ ok: true, acknowledged: ids.length });
});

androidAuthCompatRouter.post('/appeals/upload', requireAuth, (req: AuthedRequest, res) => {
  const fileName = String(req.body?.fileName || 'appeal_evidence').slice(0, 120);
  const url = req.body?.url ? String(req.body.url) : null;
  res.json({
    ok: true,
    id: makeId('doc'),
    fileName,
    url: url || ''
  });
});

// ---------- OFFICIAL CHAT, SUPPORT TICKETS & ADMIN EMAIL COMPAT ----------

androidAuthCompatRouter.delete('/official-chat/:msgId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const msgId = String(req.params.msgId || '').trim();
  if (!msgId) {
    res.status(400).json({ ok: false, error: 'messageId required' });
    return;
  }
  db.prepare(
    'INSERT OR REPLACE INTO official_chat_user_deleted (user_id, message_id, deleted_at) VALUES (?, ?, ?)'
  ).run(me, msgId, nowIso());
  res.json({ ok: true });
});

androidAuthCompatRouter.post('/support/tickets/:ticketId/reply', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const ticketId = String(req.params.ticketId || '').trim();
  const message = String(req.body?.message || req.body?.text || '').trim();
  if (!ticketId || !message) {
    res.status(400).json({ ok: false, error: 'message is required' });
    return;
  }
  const ticket = db
    .prepare('SELECT id, user_id FROM support_tickets WHERE id = ? LIMIT 1')
    .get(ticketId) as { id: string; user_id: string } | undefined;
  if (!ticket || (ticket.user_id !== me.id && req.adminRole === 'none')) {
    res.status(404).json({ ok: false, error: 'Ticket not found' });
    return;
  }
  const prof = getProfileById(me.id);
  const replyId = makeId('str');
  const now = nowIso();
  db.prepare(
    `INSERT INTO support_ticket_replies (id, ticket_id, sender_id, sender_role, sender_name, message, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?)`
  ).run(replyId, ticketId, me.id, 'user', prof?.display_name || me.email, message, now);
  db.prepare('UPDATE support_tickets SET updated_at = ? WHERE id = ?').run(now, ticketId);
  res.json({ ok: true, id: replyId });
});

androidAuthCompatRouter.post('/support/tickets/:ticketId/status', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const ticketId = String(req.params.ticketId || '').trim();
  const status = String(req.body?.status || 'closed').trim();
  const ticket = db
    .prepare('SELECT id, user_id FROM support_tickets WHERE id = ? LIMIT 1')
    .get(ticketId) as { id: string; user_id: string } | undefined;
  if (!ticket || (ticket.user_id !== me.id && req.adminRole === 'none')) {
    res.status(404).json({ ok: false, error: 'Ticket not found' });
    return;
  }
  db.prepare('UPDATE support_tickets SET status = ?, updated_at = ? WHERE id = ?').run(status, nowIso(), ticketId);
  res.json({ ok: true, status });
});

androidAuthCompatRouter.post('/admin/moderation/email', requireStaff, async (req: AuthedRequest, res) => {
  const to = String(req.body?.to || '').trim();
  const subject = String(req.body?.subject || 'LiveConnect Account Notice').trim();
  const html = String(req.body?.html || '').trim();
  if (!to || !to.includes('@') || !html) {
    res.status(400).json({ ok: false, error: 'to and html are required' });
    return;
  }
  const result = await sendTransactionalEmail({ to, subject, html, text: subject });
  res.json({ ok: result.ok || !isSmtpConfigured(), sent: result.ok });
});
