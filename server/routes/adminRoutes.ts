import { Router } from 'express';
import crypto from 'node:crypto';
import {
  clearBannedIdentifiersForUser,
  db,
  generateId,
  getAppSetting,
  getProfileById,
  getSocialMediaHandles,
  hashPassword,
  listBannedWords,
  normalizeSocialMediaHandlesInput,
  recordBannedIdentifiers,
  setAppSetting,
  verifyPassword
} from '../db';
import { createNotificationRecord, nowIso, requireStaff, type AuthedRequest } from '../middleware';

export const adminRouter = Router();

adminRouter.use(requireStaff);

function getActiveAdminPinSession(userId: string, tokenHeader: string): Record<string, any> | null {
  if (!tokenHeader) return null;
  const row = db
    .prepare('SELECT * FROM admin_sessions WHERE token = ? AND user_id = ? LIMIT 1')
    .get(tokenHeader, userId) as Record<string, any> | undefined;
  if (!row) return null;
  const nowMs = Date.now();
  const expMs = new Date(row.expires_at).getTime();
  const idleMs = nowMs - new Date(row.last_activity_at).getTime();
  if (expMs < nowMs || idleMs > 15 * 60 * 1000) {
    db.prepare('DELETE FROM admin_sessions WHERE token = ?').run(tokenHeader);
    return null;
  }
  return row;
}

function getPinSessionToken(req: AuthedRequest): string {
  return String(req.headers['x-admin-pin-token'] || '').trim();
}

function requireValidPinSession(req: AuthedRequest): Record<string, any> | null {
  const user = req.authUser!;
  return getActiveAdminPinSession(user.id, getPinSessionToken(req));
}

// ---------- ADMIN PIN GATE ----------

adminRouter.get('/auth/state', (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const role = req.adminRole!;
  const pinToken = getPinSessionToken(req);
  const activeSession = getActiveAdminPinSession(user.id, pinToken);
  res.json({
    ok: true,
    role,
    hasPinConfigured: Boolean(user.pin_hash),
    pinSessionValid: Boolean(activeSession),
    pinLockedUntil: user.pin_locked_until || null,
    idleTimeoutSeconds: 15 * 60,
    permissions: {
      dashboard: role === 'super_admin',
      users: ['super_admin', 'moderator', 'support'].includes(role),
      reports: ['super_admin', 'moderator'].includes(role),
      appeals: ['super_admin', 'moderator'].includes(role),
      verifications: role === 'super_admin',
      families: ['super_admin', 'moderator'].includes(role),
      tickets: ['super_admin', 'support'].includes(role),
      broadcasts: role === 'super_admin' || role === 'moderator',
      bannedWords: ['super_admin', 'moderator'].includes(role),
      settings: role === 'super_admin'
    }
  });
});

adminRouter.post('/auth/pin/setup', (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const pin = String(req.body?.pin || '').trim();
  if (!/^\d{6}$/.test(pin)) {
    res.status(400).json({ error: 'Admin PIN must be exactly 6 digits' });
    return;
  }
  const now = nowIso();
  db.prepare('UPDATE users SET pin_hash = ?, pin_failed_attempts = 0, pin_locked_until = NULL, updated_at = ? WHERE id = ?').run(
    hashPassword(pin),
    now,
    user.id
  );
  const pinToken = `apin_${crypto.randomBytes(20).toString('hex')}`;
  const exp = new Date(Date.now() + 8 * 60 * 60 * 1000).toISOString();
  db.prepare(
    `INSERT INTO admin_sessions (token, user_id, admin_role, created_at, last_activity_at, expires_at)
     VALUES (?, ?, ?, ?, ?, ?)`
  ).run(pinToken, user.id, req.adminRole!, now, now, exp);
  res.json({ ok: true, pinToken });
});

adminRouter.post('/auth/pin/verify', (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const pin = String(req.body?.pin || '').trim();
  if (user.pin_locked_until && new Date(user.pin_locked_until).getTime() > Date.now()) {
    res.status(423).json({
      error: 'Admin PIN locked due to failed attempts',
      pinLockedUntil: user.pin_locked_until
    });
    return;
  }
  if (!user.pin_hash || !verifyPassword(pin, user.pin_hash)) {
    const nextAttempts = Number(user.pin_failed_attempts || 0) + 1;
    const lockedUntil = nextAttempts >= 5 ? new Date(Date.now() + 15 * 60 * 1000).toISOString() : null;
    db.prepare('UPDATE users SET pin_failed_attempts = ?, pin_locked_until = ? WHERE id = ?').run(
      nextAttempts,
      lockedUntil,
      user.id
    );
    res.status(401).json({
      error: lockedUntil ? 'Too many invalid attempts. Locked for 15 minutes.' : 'Incorrect 6-digit Admin PIN',
      pinLockedUntil: lockedUntil
    });
    return;
  }

  const now = nowIso();
  db.prepare('UPDATE users SET pin_failed_attempts = 0, pin_locked_until = NULL WHERE id = ?').run(user.id);
  const pinToken = `apin_${crypto.randomBytes(20).toString('hex')}`;
  const exp = new Date(Date.now() + 8 * 60 * 60 * 1000).toISOString();
  db.prepare(
    `INSERT INTO admin_sessions (token, user_id, admin_role, created_at, last_activity_at, expires_at)
     VALUES (?, ?, ?, ?, ?, ?)`
  ).run(pinToken, user.id, req.adminRole!, now, now, exp);
  res.json({ ok: true, pinToken });
});

adminRouter.post('/auth/pin/change', (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const currentPin = String(req.body?.currentPin || '').trim();
  const newPin = String(req.body?.newPin || '').trim();
  if (!/^\d{6}$/.test(newPin)) {
    res.status(400).json({ error: 'New PIN must be 6 digits' });
    return;
  }
  if (user.pin_hash && !verifyPassword(currentPin, user.pin_hash)) {
    res.status(401).json({ error: 'Current PIN is incorrect' });
    return;
  }
  db.prepare('UPDATE users SET pin_hash = ?, updated_at = ? WHERE id = ?').run(hashPassword(newPin), nowIso(), user.id);
  res.json({ ok: true });
});

adminRouter.post('/auth/ping', (req: AuthedRequest, res) => {
  const sess = requireValidPinSession(req);
  if (!sess) {
    res.status(401).json({ error: 'Admin PIN session expired', code: 'liveconnect_admin_pin_expired' });
    return;
  }
  db.prepare('UPDATE admin_sessions SET last_activity_at = ? WHERE token = ?').run(nowIso(), sess.token);
  res.json({ ok: true });
});

adminRouter.post('/auth/logout', (req: AuthedRequest, res) => {
  const pinToken = getPinSessionToken(req);
  if (pinToken) {
    db.prepare('DELETE FROM admin_sessions WHERE token = ?').run(pinToken);
  }
  res.json({ ok: true });
});

// Gate all operational routes below on valid PIN session
adminRouter.use((req: AuthedRequest, res, next) => {
  if (!requireValidPinSession(req)) {
    res.status(401).json({ error: 'Admin PIN session required', code: 'liveconnect_admin_pin_expired' });
    return;
  }
  next();
});

// ---------- DASHBOARD ----------

adminRouter.get('/dashboard', (req: AuthedRequest, res) => {
  if (req.adminRole !== 'super_admin') {
    res.status(403).json({ error: 'Super admin access required' });
    return;
  }
  const totalUsers = Number((db.prepare('SELECT COUNT(*) as cnt FROM users').get() as { cnt: number })?.cnt || 0);
  const onlineUsers = Number((db.prepare('SELECT COUNT(*) as cnt FROM profiles WHERE is_online = 1').get() as { cnt: number })?.cnt || 0);
  const pendingReports = Number((db.prepare("SELECT COUNT(*) as cnt FROM user_reports WHERE status = 'pending'").get() as { cnt: number })?.cnt || 0);
  const pendingAppeals = Number((db.prepare("SELECT COUNT(*) as cnt FROM appeals WHERE status = 'pending'").get() as { cnt: number })?.cnt || 0);
  const openTickets = Number((db.prepare("SELECT COUNT(*) as cnt FROM support_tickets WHERE status != 'closed'").get() as { cnt: number })?.cnt || 0);
  const totalFamilies = Number((db.prepare('SELECT COUNT(*) as cnt FROM families').get() as { cnt: number })?.cnt || 0);
  const totalMessages = Number((db.prepare('SELECT COUNT(*) as cnt FROM messages').get() as { cnt: number })?.cnt || 0);
  const totalCalls = Number((db.prepare('SELECT COUNT(*) as cnt FROM calls').get() as { cnt: number })?.cnt || 0);

  res.json({
    ok: true,
    metrics: {
      totalUsers,
      onlineUsers,
      pendingReports,
      pendingAppeals,
      openTickets,
      totalFamilies,
      totalMessages,
      totalCalls
    }
  });
});

// ---------- USERS & ENFORCEMENT ----------

adminRouter.get('/users', (_req, res) => {
  const rows = db
    .prepare(
      `SELECT u.id, u.email, u.status, u.strike_count, u.role, u.admin_role, u.is_verified, u.created_at,
              p.username, p.display_name, p.avatar_url, p.is_online, p.country
       FROM users u
       LEFT JOIN profiles p ON p.id = u.id
       ORDER BY u.created_at DESC LIMIT 100`
    )
    .all();
  res.json({ ok: true, users: rows });
});

adminRouter.post('/users/:userId/enforce', (req: AuthedRequest, res) => {
  const admin = req.authUser!;
  const targetId = String(req.params.userId);
  const action = String(req.body?.action || '').trim();
  const reason = String(req.body?.reason || 'Policy violation').trim();
  const ruleBroken = String(req.body?.ruleBroken || 'community_guidelines').trim();
  const durationDays = Number(req.body?.durationDays || 7);
  const now = nowIso();

  const target = db.prepare('SELECT * FROM users WHERE id = ?').get(targetId) as Record<string, any> | undefined;
  if (!target) {
    res.status(404).json({ error: 'Target user not found' });
    return;
  }

  if (action === 'warn') {
    db.prepare(
      `INSERT INTO user_warnings (id, user_id, admin_id, reason, rule_broken, created_at) VALUES (?, ?, ?, ?, ?, ?)`
    ).run(generateId(), targetId, admin.id, reason, ruleBroken, now);
    db.prepare('UPDATE users SET strike_count = strike_count + 1, updated_at = ? WHERE id = ?').run(now, targetId);
    createNotificationRecord({
      userId: targetId,
      actorId: admin.id,
      type: 'account_warning',
      title: 'Community Guidelines Warning',
      message: reason
    });
  } else if (action === 'restrict' || action === 'suspend' || action === 'disable') {
    const statusApplied = action === 'restrict' ? 'restricted' : action === 'suspend' ? 'suspended' : 'disabled';
    const until = action === 'disable' ? null : new Date(Date.now() + durationDays * 86400_000).toISOString();
    db.prepare(
      `UPDATE users SET status = ?, ban_reason = ?, rule_broken = ?, ban_until = ?, strike_count = strike_count + 1, updated_at = ? WHERE id = ?`
    ).run(statusApplied, reason, ruleBroken, until, now, targetId);
    db.prepare(
      `INSERT INTO bans (id, user_id, admin_id, action_type, status_applied, reason, rule_broken, severity, strike_number, duration_days, ban_until, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, 'high', ?, ?, ?, ?)`
    ).run(
      generateId(),
      targetId,
      admin.id,
      action,
      statusApplied,
      reason,
      ruleBroken,
      Number(target.strike_count || 0) + 1,
      durationDays,
      until,
      now
    );
    if (action === 'disable') {
      recordBannedIdentifiers(targetId, targetId, { email: target.email, phone: target.phone });
    }
    createNotificationRecord({
      userId: targetId,
      actorId: admin.id,
      type: `account_${statusApplied}`,
      title: `Account ${statusApplied}`,
      message: reason
    });
  } else if (action === 'restore') {
    db.prepare(
      `UPDATE users SET status = 'active', ban_reason = NULL, ban_until = NULL, restricted_until = NULL, restored_at = ?, restored_notice_pending = 1, updated_at = ? WHERE id = ?`
    ).run(now, now, targetId);
    clearBannedIdentifiersForUser(targetId);
    createNotificationRecord({
      userId: targetId,
      actorId: admin.id,
      type: 'account_restored',
      title: 'Account Restored',
      message: reason || 'Your account access has been restored.'
    });
  } else {
    res.status(400).json({ error: 'Invalid enforcement action' });
    return;
  }

  db.prepare(
    `INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), admin.id, targetId, action, reason, now);

  res.json({ ok: true });
});

// ---------- REPORTS, APPEALS, VERIFICATIONS, FAMILIES ----------

adminRouter.get('/reports', (_req, res) => {
  const reports = db.prepare('SELECT * FROM user_reports ORDER BY created_at DESC LIMIT 100').all();
  res.json({ ok: true, reports });
});

adminRouter.post('/reports/:reportId/review', (req: AuthedRequest, res) => {
  const status = req.body?.status === 'dismissed' ? 'dismissed' : 'resolved';
  const adminNote = String(req.body?.adminNote || '').trim();
  db.prepare(
    `UPDATE user_reports SET status = ?, admin_id = ?, admin_note = ?, reviewed_at = ?, updated_at = ? WHERE id = ?`
  ).run(status, req.authUser!.id, adminNote || null, nowIso(), nowIso(), String(req.params.reportId));
  res.json({ ok: true });
});

adminRouter.get('/appeals', (_req, res) => {
  const appeals = db
    .prepare(
      `SELECT a.*, u.email, p.username, p.display_name
       FROM appeals a
       LEFT JOIN users u ON u.id = a.user_id
       LEFT JOIN profiles p ON p.id = a.user_id
       ORDER BY a.created_at DESC LIMIT 100`
    )
    .all();
  res.json({ ok: true, appeals });
});

adminRouter.post('/appeals/:appealId/review', (req: AuthedRequest, res) => {
  const appealId = String(req.params.appealId);
  const decision = req.body?.decision === 'approved' ? 'approved' : 'rejected';
  const adminNote = String(req.body?.adminNote || '').trim();
  const now = nowIso();
  const row = db.prepare('SELECT user_id FROM appeals WHERE id = ?').get(appealId) as { user_id: string } | undefined;
  if (!row) {
    res.status(404).json({ error: 'Appeal not found' });
    return;
  }
  db.prepare('UPDATE appeals SET status = ?, admin_id = ?, admin_note = ?, reviewed_at = ?, updated_at = ? WHERE id = ?').run(
    decision,
    req.authUser!.id,
    adminNote || null,
    now,
    now,
    appealId
  );
  if (decision === 'approved') {
    db.prepare(`UPDATE users SET status = 'active', ban_reason = NULL, ban_until = NULL, restored_at = ?, updated_at = ? WHERE id = ?`).run(
      now,
      now,
      row.user_id
    );
    clearBannedIdentifiersForUser(row.user_id);
  }
  createNotificationRecord({
    userId: row.user_id,
    actorId: req.authUser!.id,
    type: 'appeal_update',
    title: decision === 'approved' ? 'Appeal Approved' : 'Appeal Decision',
    message: adminNote || (decision === 'approved' ? 'Your appeal was approved and access is restored.' : 'Your appeal was declined.')
  });
  res.json({ ok: true });
});

adminRouter.get('/verifications', (_req, res) => {
  const rows = db
    .prepare(
      `SELECT vr.*, p.username, p.display_name, p.avatar_url
       FROM verification_requests vr
       LEFT JOIN profiles p ON p.id = vr.user_id
       ORDER BY vr.created_at DESC LIMIT 80`
    )
    .all();
  res.json({ ok: true, requests: rows });
});

adminRouter.post('/verifications/:id/review', (req: AuthedRequest, res) => {
  const id = String(req.params.id);
  const approve = Boolean(req.body?.approve);
  const rejectionReason = String(req.body?.rejectionReason || '').trim();
  const row = db.prepare('SELECT user_id FROM verification_requests WHERE id = ?').get(id) as { user_id: string } | undefined;
  if (!row) {
    res.status(404).json({ error: 'Request not found' });
    return;
  }
  const now = nowIso();
  db.prepare(
    `UPDATE verification_requests SET status = ?, reviewed_by = ?, rejection_reason = ?, reviewed_at = ?, updated_at = ? WHERE id = ?`
  ).run(approve ? 'approved' : 'rejected', req.authUser!.id, approve ? null : rejectionReason || null, now, now, id);
  if (approve) {
    db.prepare('UPDATE users SET is_verified = 1, updated_at = ? WHERE id = ?').run(now, row.user_id);
    db.prepare('UPDATE profiles SET is_verified = 1, updated_at = ? WHERE id = ?').run(now, row.user_id);
  }
  createNotificationRecord({
    userId: row.user_id,
    actorId: req.authUser!.id,
    type: approve ? 'verification_approved' : 'verification_rejected',
    title: approve ? 'Verification Badge Approved' : 'Verification Request Update',
    message: approve ? 'Your verified badge is now active on LiveConnect.' : rejectionReason || 'Not eligible at this time.'
  });
  res.json({ ok: true });
});

adminRouter.get('/families', (_req, res) => {
  const families = db.prepare('SELECT * FROM families ORDER BY created_at DESC LIMIT 80').all();
  res.json({ ok: true, families });
});

adminRouter.post('/families/:familyId/suspend', (req: AuthedRequest, res) => {
  const famId = String(req.params.familyId);
  const suspend = Boolean(req.body?.suspend);
  const reason = String(req.body?.reason || '').trim() || null;
  const now = nowIso();
  db.prepare(
    'UPDATE families SET is_suspended = ?, suspended_reason = ?, suspended_at = ?, suspended_by = ?, updated_at = ? WHERE id = ?'
  ).run(suspend ? 1 : 0, suspend ? reason : null, suspend ? now : null, suspend ? req.authUser!.id : null, now, famId);
  db.prepare(
    `INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), req.authUser!.id, famId, suspend ? 'suspend_family' : 'unsuspend_family', reason || 'Moderation action', now);
  res.json({ ok: true });
});

adminRouter.delete('/families/:familyId', (req: AuthedRequest, res) => {
  const famId = String(req.params.familyId);
  db.prepare('DELETE FROM family_messages WHERE family_id = ?').run(famId);
  db.prepare('DELETE FROM family_members WHERE family_id = ?').run(famId);
  db.prepare('DELETE FROM family_requests WHERE family_id = ?').run(famId);
  db.prepare('DELETE FROM families WHERE id = ?').run(famId);
  res.json({ ok: true });
});

adminRouter.get('/audit-logs', (_req, res) => {
  const logs = db
    .prepare(
      `SELECT al.*, ap.username as admin_username, ap.display_name as admin_name
       FROM audit_logs al
       LEFT JOIN profiles ap ON ap.id = al.admin_id
       ORDER BY al.created_at DESC LIMIT 120`
    )
    .all();
  res.json({ ok: true, logs });
});

adminRouter.get('/problem-reports', (_req, res) => {
  const reports = db
    .prepare(
      `SELECT pr.*, p.username, p.display_name
       FROM problem_reports pr
       LEFT JOIN profiles p ON p.id = pr.user_id
       ORDER BY pr.created_at DESC LIMIT 80`
    )
    .all();
  res.json({ ok: true, reports });
});

adminRouter.patch('/problem-reports/:id', (req, res) => {
  const status = req.body?.status === 'resolved' ? 'resolved' : 'reviewed';
  db.prepare('UPDATE problem_reports SET status = ? WHERE id = ?').run(status, String(req.params.id));
  res.json({ ok: true });
});

// ---------- SUPPORT TICKETS, BROADCASTS, BANNED WORDS, SETTINGS ----------

adminRouter.get('/tickets', (_req, res) => {
  const tickets = db.prepare('SELECT * FROM support_tickets ORDER BY updated_at DESC LIMIT 80').all() as Array<Record<string, any>>;
  const withReplies = tickets.map((t) => ({
    ...t,
    replies: db.prepare('SELECT * FROM support_ticket_replies WHERE ticket_id = ? ORDER BY created_at ASC').all(t.id)
  }));
  res.json({ ok: true, tickets: withReplies });
});

adminRouter.post('/tickets/:id/reply', (req: AuthedRequest, res) => {
  const ticketId = String(req.params.id);
  const message = String(req.body?.message || '').trim();
  const status = String(req.body?.status || 'in_progress');
  const ticket = db.prepare('SELECT * FROM support_tickets WHERE id = ?').get(ticketId) as Record<string, any> | undefined;
  if (!ticket) {
    res.status(404).json({ error: 'Ticket not found' });
    return;
  }
  const now = nowIso();
  if (message) {
    db.prepare(
      `INSERT INTO support_ticket_replies (id, ticket_id, sender_id, sender_role, sender_name, message, created_at)
       VALUES (?, ?, ?, ?, 'LiveConnect Support', ?, ?)`
    ).run(generateId(), ticketId, req.authUser!.id, req.adminRole!, message, now);
    createNotificationRecord({
      userId: ticket.user_id,
      actorId: req.authUser!.id,
      type: 'support_reply',
      title: `Support reply: ${ticket.subject}`,
      message: message.slice(0, 140),
      referenceId: ticketId
    });
  }
  db.prepare('UPDATE support_tickets SET status = ?, updated_at = ? WHERE id = ?').run(status, now, ticketId);
  res.json({ ok: true });
});

adminRouter.post('/announcements', (req: AuthedRequest, res) => {
  const title = String(req.body?.title || '').trim();
  const message = String(req.body?.message || '').trim();
  if (!title || !message) {
    res.status(400).json({ error: 'Title and message are required' });
    return;
  }
  const id = `ann_${generateId().replace(/-/g, '').slice(0, 12)}`;
  db.prepare(
    `INSERT INTO announcements (id, title, message, created_by, created_by_email, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(id, title, message, req.authUser!.id, req.authUser!.email, nowIso());
  res.status(201).json({ ok: true, id });
});

adminRouter.post('/official-messages', (req: AuthedRequest, res) => {
  const modEnabled = getAppSetting('officialChatModeratorsEnabled', 'false') === 'true';
  if (req.adminRole !== 'super_admin' && !(req.adminRole === 'moderator' && modEnabled)) {
    res.status(403).json({ error: 'Not permitted to send Official Chat broadcasts' });
    return;
  }
  const text = String(req.body?.text || '').trim();
  const imageUrl = req.body?.imageUrl ? String(req.body.imageUrl).trim() : null;
  if (!text && !imageUrl) {
    res.status(400).json({ error: 'Message text or image is required' });
    return;
  }
  const id = `omsg_${generateId().replace(/-/g, '').slice(0, 12)}`;
  const now = nowIso();
  const userCount = Number((db.prepare('SELECT COUNT(*) as cnt FROM users').get() as { cnt: number })?.cnt || 0);
  db.prepare(
    `INSERT INTO official_messages (id, text, image_url, sender_id, sender_email, sender_role, delivered_count, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
  ).run(id, text, imageUrl, req.authUser!.id, req.authUser!.email, req.adminRole!, userCount, now, now);
  res.status(201).json({ ok: true, message: db.prepare('SELECT * FROM official_messages WHERE id = ?').get(id) });
});

adminRouter.delete('/official-messages/:id', (req: AuthedRequest, res) => {
  db.prepare('UPDATE official_messages SET is_deleted = 1, deleted_by = ?, deleted_at = ?, updated_at = ? WHERE id = ?').run(
    req.authUser!.id,
    nowIso(),
    nowIso(),
    String(req.params.id)
  );
  res.json({ ok: true });
});

adminRouter.get('/banned-words', (_req, res) => {
  res.json({ ok: true, words: listBannedWords() });
});

adminRouter.post('/banned-words', (req: AuthedRequest, res) => {
  const word = String(req.body?.word || '').trim();
  const matchMode = req.body?.matchMode === 'exact' ? 'exact' : 'substring';
  const action = req.body?.action === 'flag' ? 'flag' : 'block';
  if (word.length < 2) {
    res.status(400).json({ error: 'Word must be at least 2 characters' });
    return;
  }
  const now = nowIso();
  const id = `bw_${generateId().replace(/-/g, '').slice(0, 12)}`;
  db.prepare(
    `INSERT OR REPLACE INTO banned_words (id, word, word_lower, match_mode, action, created_by, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
  ).run(id, word, word.toLowerCase(), matchMode, action, req.authUser!.id, now, now);
  res.status(201).json({ ok: true });
});

adminRouter.delete('/banned-words/:id', (req, res) => {
  db.prepare('DELETE FROM banned_words WHERE id = ?').run(String(req.params.id));
  res.json({ ok: true });
});

adminRouter.get('/settings', (_req, res) => {
  res.json({
    ok: true,
    settings: {
      maintenanceMode: getAppSetting('maintenanceMode', 'false') === 'true',
      officialChatModeratorsEnabled: getAppSetting('officialChatModeratorsEnabled', 'false') === 'true',
      socialHandles: getSocialMediaHandles()
    }
  });
});

adminRouter.patch('/settings', (req: AuthedRequest, res) => {
  if (req.adminRole !== 'super_admin') {
    res.status(403).json({ error: 'Super admin required' });
    return;
  }
  if (req.body?.maintenanceMode !== undefined) {
    setAppSetting('maintenanceMode', req.body.maintenanceMode ? 'true' : 'false', req.authUser!.id);
  }
  if (req.body?.officialChatModeratorsEnabled !== undefined) {
    setAppSetting(
      'officialChatModeratorsEnabled',
      req.body.officialChatModeratorsEnabled ? 'true' : 'false',
      req.authUser!.id
    );
  }
  if (req.body?.socialHandles !== undefined) {
    const normalized = normalizeSocialMediaHandlesInput(req.body.socialHandles);
    if (normalized.ok) {
      setAppSetting('social_media_handles', JSON.stringify(normalized.handles), req.authUser!.id);
    }
  }
  res.json({ ok: true });
});
