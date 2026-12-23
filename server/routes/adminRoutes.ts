import { Router } from 'express';
import crypto from 'node:crypto';
import {
  clearBannedIdentifiersForUser,
  db,
  generateId,
  getAppSetting,
  getSocialMediaHandles,
  hashPassword,
  listBannedWords,
  normalizeSocialMediaHandlesInput,
  recordBannedIdentifiers,
  setAppSetting,
  SUPER_ADMIN_EMAIL,
  verifyPassword
} from '../db';
import {
  deleteAnnouncementMirror,
  deleteBannedWordMirror,
  extractCallerFirebaseToken,
  mirrorAnnouncement,
  mirrorAppConfigSettings,
  mirrorBannedWord,
  mirrorForceLogout
} from '../firestoreBridge';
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
  return String(req.headers['x-admin-pin-token'] || req.headers['x-admin-token'] || '').trim();
}

function requireValidPinSession(req: AuthedRequest): Record<string, any> | null {
  const user = req.authUser!;
  return getActiveAdminPinSession(user.id, getPinSessionToken(req));
}

function readNormalizedBoolSetting(snakeKey: string, camelKey: string, fallback = 'false'): boolean {
  const snake = getAppSetting(snakeKey, '');
  if (snake === 'true' || snake === 'false') return snake === 'true';
  return getAppSetting(camelKey, fallback) === 'true';
}

function readSettingsPayload() {
  return {
    maintenanceMode: readNormalizedBoolSetting('maintenance_mode', 'maintenanceMode', 'false'),
    officialChatModeratorsEnabled: readNormalizedBoolSetting(
      'official_chat_moderators_enabled',
      'officialChatModeratorsEnabled',
      'false'
    ),
    warningThreshold: Math.max(1, Math.min(20, Number(getAppSetting('warning_threshold', '3')) || 3)),
    warningAutoAction: (['restrict', 'suspend', 'permanent_ban'].includes(getAppSetting('warning_auto_action', 'suspend'))
      ? getAppSetting('warning_auto_action', 'suspend')
      : 'suspend') as 'restrict' | 'suspend' | 'permanent_ban',
    warningSuspendDays: Math.max(1, Math.min(365, Number(getAppSetting('warning_suspend_days', '7')) || 7)),
    socialHandles: getSocialMediaHandles()
  };
}

function maskPhone(phone?: string | null): string | null {
  if (!phone) return null;
  const trimmed = String(phone).trim();
  if (trimmed.length <= 4) return '****';
  return `${'*'.repeat(Math.max(2, trimmed.length - 4))}${trimmed.slice(-4)}`;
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
      problems: ['super_admin', 'support'].includes(role),
      broadcasts: role === 'super_admin' || role === 'moderator',
      bannedWords: ['super_admin', 'moderator'].includes(role),
      auditLogs: ['super_admin', 'moderator'].includes(role),
      roles: role === 'super_admin',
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

// ---------- ROLES MANAGEMENT (SUPER ADMIN) ----------

adminRouter.get('/roles', (req: AuthedRequest, res) => {
  if (req.adminRole !== 'super_admin') {
    res.status(403).json({ error: 'Super admin access required' });
    return;
  }
  const staff = db
    .prepare(
      `SELECT u.id, u.email, u.role, u.admin_role, u.status, u.created_at,
              p.username, p.display_name, p.avatar_url
       FROM users u
       LEFT JOIN profiles p ON p.id = u.id
       WHERE u.admin_role != 'none' OR LOWER(u.email) = ?
       ORDER BY u.admin_role ASC, u.email ASC`
    )
    .all(SUPER_ADMIN_EMAIL.toLowerCase());
  res.json({ ok: true, roles: staff, staff });
});

adminRouter.post('/roles', (req: AuthedRequest, res) => {
  if (req.adminRole !== 'super_admin') {
    res.status(403).json({ error: 'Super admin access required' });
    return;
  }
  const admin = req.authUser!;
  const targetUserId = String(req.body?.userId || '').trim();
  const targetEmail = String(req.body?.email || '').trim().toLowerCase();
  const nextRole = String(req.body?.role || req.body?.adminRole || '').trim();
  if (!['super_admin', 'moderator', 'support', 'none'].includes(nextRole)) {
    res.status(400).json({ error: 'Role must be super_admin, moderator, support, or none' });
    return;
  }
  const target = (
    targetUserId
      ? db.prepare('SELECT * FROM users WHERE id = ? LIMIT 1').get(targetUserId)
      : targetEmail
        ? db.prepare('SELECT * FROM users WHERE LOWER(email) = ? LIMIT 1').get(targetEmail)
        : undefined
  ) as Record<string, any> | undefined;

  if (!target) {
    res.status(404).json({ error: 'User not found' });
    return;
  }
  if (String(target.email || '').toLowerCase() === SUPER_ADMIN_EMAIL.toLowerCase() && nextRole !== 'super_admin') {
    res.status(400).json({ error: 'Primary super admin cannot be demoted' });
    return;
  }

  const now = nowIso();
  const baseRole = nextRole === 'none' ? 'user' : nextRole;
  db.prepare('UPDATE users SET admin_role = ?, role = ?, updated_at = ? WHERE id = ?').run(nextRole, baseRole, now, target.id);
  db.prepare(
    `INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), admin.id, target.id, 'role_change', `Set admin role to ${nextRole}`, now);

  res.json({ ok: true, userId: target.id, adminRole: nextRole });
});

// ---------- USERS & ENFORCEMENT ----------

adminRouter.get('/users', (_req, res) => {
  const rows = db
    .prepare(
      `SELECT u.id, u.email, u.phone, u.status, u.strike_count, u.role, u.admin_role, u.is_verified,
              u.ban_reason, u.ban_until, u.force_logout_after, u.created_at,
              p.username, p.display_name, p.avatar_url, p.is_online, p.country
       FROM users u
       LEFT JOIN profiles p ON p.id = u.id
       ORDER BY u.created_at DESC LIMIT 100`
    )
    .all() as Array<Record<string, any>>;
  const users = rows.map((u) => ({
    ...u,
    hasPhone: Boolean(u.phone),
    phoneMasked: maskPhone(u.phone),
    phone: undefined
  }));
  res.json({ ok: true, users });
});

adminRouter.get('/users/:userId', (req: AuthedRequest, res) => {
  const targetId = String(req.params.userId);
  const user = db
    .prepare(
      `SELECT u.id, u.email, u.phone, u.status, u.strike_count, u.role, u.admin_role, u.is_verified,
              u.ban_reason, u.rule_broken, u.ban_until, u.force_logout_after, u.created_at, u.updated_at,
              p.username, p.display_name, p.avatar_url, p.bio, p.country, p.city, p.is_online, p.last_seen
       FROM users u
       LEFT JOIN profiles p ON p.id = u.id
       WHERE u.id = ? LIMIT 1`
    )
    .get(targetId) as Record<string, any> | undefined;
  if (!user) {
    res.status(404).json({ error: 'User not found' });
    return;
  }
  const warnings = db
    .prepare('SELECT id, reason, rule_broken, admin_id, created_at FROM user_warnings WHERE user_id = ? ORDER BY created_at DESC LIMIT 20')
    .all(targetId);
  const bans = db
    .prepare('SELECT id, action_type, status_applied, reason, rule_broken, duration_days, ban_until, created_at FROM bans WHERE user_id = ? ORDER BY created_at DESC LIMIT 20')
    .all(targetId);
  res.json({
    ok: true,
    user: {
      ...user,
      hasPhone: Boolean(user.phone),
      phoneMasked: maskPhone(user.phone),
      phone: undefined
    },
    warnings,
    bans
  });
});

const revealPhoneHandler = (req: AuthedRequest, res: any) => {
  if (req.adminRole !== 'super_admin') {
    res.status(403).json({ error: 'Only super admins can reveal user phone numbers' });
    return;
  }
  const targetId = String(req.params.userId);
  const target = db.prepare('SELECT id, phone FROM users WHERE id = ? LIMIT 1').get(targetId) as
    | { id: string; phone?: string | null }
    | undefined;
  if (!target) {
    res.status(404).json({ error: 'User not found' });
    return;
  }
  const now = nowIso();
  db.prepare(
    `INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), req.authUser!.id, targetId, 'reveal_phone', 'Viewed private phone number', now);
  res.json({ ok: true, userId: targetId, phone: target.phone || null, phoneNumber: target.phone || null });
};

adminRouter.get('/users/:userId/reveal-phone', revealPhoneHandler);
adminRouter.post('/users/:userId/reveal-phone', revealPhoneHandler);

adminRouter.post('/users/:userId/force-logout', (req: AuthedRequest, res) => {
  const admin = req.authUser!;
  const targetId = String(req.params.userId);
  const target = db.prepare('SELECT id FROM users WHERE id = ? LIMIT 1').get(targetId) as { id: string } | undefined;
  if (!target) {
    res.status(404).json({ error: 'User not found' });
    return;
  }
  const now = nowIso();
  db.prepare('UPDATE users SET force_logout_after = ?, updated_at = ? WHERE id = ?').run(now, now, targetId);
  db.prepare('DELETE FROM sessions WHERE user_id = ?').run(targetId);
  db.prepare('DELETE FROM admin_sessions WHERE user_id = ?').run(targetId);
  db.prepare(
    `INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), admin.id, targetId, 'force_logout', String(req.body?.reason || 'Forced session revocation').trim(), now);
  mirrorForceLogout(targetId, now, extractCallerFirebaseToken(req));
  res.json({ ok: true, userId: targetId, forceLogoutAfter: now });
});

const enforceUserHandler = (req: AuthedRequest, res: any) => {
  const admin = req.authUser!;
  const targetId = String(req.params.userId);
  const action = String(req.body?.action || '').trim();
  const reason = String(req.body?.reason || 'Policy violation').trim();
  const ruleBroken = String(req.body?.ruleBroken || 'community_guidelines').trim();
  const durationDays = Math.max(1, Number(req.body?.durationDays || 7));
  const now = nowIso();

  const target = db.prepare('SELECT * FROM users WHERE id = ?').get(targetId) as Record<string, any> | undefined;
  if (!target) {
    res.status(404).json({ error: 'Target user not found' });
    return;
  }

  let autoEscalated: string | null = null;

  if (action === 'warn') {
    const nextStrikes = Number(target.strike_count || 0) + 1;
    db.prepare(
      `INSERT INTO user_warnings (id, user_id, admin_id, reason, rule_broken, created_at) VALUES (?, ?, ?, ?, ?, ?)`
    ).run(generateId(), targetId, admin.id, reason, ruleBroken, now);
    db.prepare('UPDATE users SET strike_count = ?, updated_at = ? WHERE id = ?').run(nextStrikes, now, targetId);
    createNotificationRecord({
      userId: targetId,
      actorId: admin.id,
      type: 'account_warning',
      title: 'Community Guidelines Warning',
      message: reason
    });

    // Strike threshold auto-escalation check
    const cfg = readSettingsPayload();
    if (nextStrikes >= cfg.warningThreshold && target.status === 'active') {
      autoEscalated = cfg.warningAutoAction;
      const escStatus =
        autoEscalated === 'restrict'
          ? 'restricted'
          : autoEscalated === 'permanent_ban'
            ? 'banned'
            : 'suspended';
      const escUntil =
        autoEscalated === 'permanent_ban' ? null : new Date(Date.now() + cfg.warningSuspendDays * 86400_000).toISOString();
      const escReason = `Auto-escalated (${nextStrikes}/${cfg.warningThreshold} strikes): ${reason}`;
      db.prepare('UPDATE users SET status = ?, ban_reason = ?, rule_broken = ?, ban_until = ?, updated_at = ? WHERE id = ?').run(
        escStatus,
        escReason,
        ruleBroken,
        escUntil,
        now,
        targetId
      );
      db.prepare(
        `INSERT INTO bans (id, user_id, admin_id, action_type, status_applied, reason, rule_broken, severity, strike_number, duration_days, ban_until, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, 'high', ?, ?, ?, ?)`
      ).run(
        generateId(),
        targetId,
        admin.id,
        `auto_${autoEscalated}`,
        escStatus,
        escReason,
        ruleBroken,
        nextStrikes,
        autoEscalated === 'permanent_ban' ? null : cfg.warningSuspendDays,
        escUntil,
        now
      );
      if (autoEscalated === 'permanent_ban') {
        recordBannedIdentifiers(targetId, targetId, { email: target.email, phone: target.phone });
        db.prepare('UPDATE users SET force_logout_after = ? WHERE id = ?').run(now, targetId);
        db.prepare('DELETE FROM sessions WHERE user_id = ?').run(targetId);
        mirrorForceLogout(targetId, now, extractCallerFirebaseToken(req));
      }
      createNotificationRecord({
        userId: targetId,
        actorId: admin.id,
        type: `account_${escStatus}`,
        title: `Account ${escStatus}`,
        message: escReason
      });
    }
  } else if (action === 'restrict' || action === 'suspend' || action === 'disable' || action === 'permanent_ban') {
    const isPermanent = action === 'disable' || action === 'permanent_ban';
    const statusApplied =
      action === 'restrict'
        ? 'restricted'
        : action === 'suspend'
          ? 'suspended'
          : action === 'permanent_ban'
            ? 'banned'
            : 'disabled';
    const until = isPermanent ? null : new Date(Date.now() + durationDays * 86400_000).toISOString();
    const nextStrikes = Number(target.strike_count || 0) + 1;
    db.prepare(
      `UPDATE users SET status = ?, ban_reason = ?, rule_broken = ?, ban_until = ?, strike_count = ?, updated_at = ? WHERE id = ?`
    ).run(statusApplied, reason, ruleBroken, until, nextStrikes, now, targetId);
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
      nextStrikes,
      isPermanent ? null : durationDays,
      until,
      now
    );
    if (isPermanent) {
      recordBannedIdentifiers(targetId, targetId, { email: target.email, phone: target.phone });
      db.prepare('UPDATE users SET force_logout_after = ? WHERE id = ?').run(now, targetId);
      db.prepare('DELETE FROM sessions WHERE user_id = ?').run(targetId);
      mirrorForceLogout(targetId, now, extractCallerFirebaseToken(req));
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

  res.json({ ok: true, autoEscalated });
};

adminRouter.post('/users/:userId/enforce', enforceUserHandler);
adminRouter.post('/users/:userId/moderate', enforceUserHandler);

// ---------- REPORTS, APPEALS, VERIFICATIONS, FAMILIES ----------

adminRouter.get('/reports', (_req, res) => {
  const reports = db.prepare('SELECT * FROM user_reports ORDER BY created_at DESC LIMIT 100').all();
  res.json({ ok: true, reports });
});

const reviewReportHandler = (req: AuthedRequest, res: any) => {
  const raw = String(req.body?.status || req.body?.action || '').trim();
  const status = raw === 'dismissed' || raw === 'dismiss' ? 'dismissed' : 'resolved';
  const adminNote = String(req.body?.adminNote || '').trim();
  db.prepare(
    `UPDATE user_reports SET status = ?, admin_id = ?, admin_note = ?, reviewed_at = ?, updated_at = ? WHERE id = ?`
  ).run(status, req.authUser!.id, adminNote || null, nowIso(), nowIso(), String(req.params.reportId));
  res.json({ ok: true, status });
};

adminRouter.post('/reports/:reportId/review', reviewReportHandler);
adminRouter.post('/reports/:reportId/action', reviewReportHandler);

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

const reviewAppealHandler = (req: AuthedRequest, res: any) => {
  const appealId = String(req.params.appealId);
  const decision = req.body?.decision === 'approved' || req.body?.approve === true ? 'approved' : 'rejected';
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
  res.json({ ok: true, decision });
};

adminRouter.post('/appeals/:appealId/review', reviewAppealHandler);
adminRouter.post('/appeals/:appealId/decide', reviewAppealHandler);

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

const reviewVerificationHandler = (req: AuthedRequest, res: any) => {
  const id = String(req.params.id);
  const approve = req.body?.approve === true || req.body?.decision === 'approved';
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
  res.json({ ok: true, approved: approve });
};

adminRouter.post('/verifications/:id/review', reviewVerificationHandler);
adminRouter.post('/verifications/:id/decide', reviewVerificationHandler);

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

adminRouter.post('/families/:familyId/transfer-owner', (req: AuthedRequest, res) => {
  const famId = String(req.params.familyId);
  const newOwnerRaw = String(req.body?.newOwnerId || req.body?.userId || req.body?.username || '').trim();
  if (!newOwnerRaw) {
    res.status(400).json({ error: 'newOwnerId or username is required' });
    return;
  }
  const fam = db.prepare('SELECT id, owner_id FROM families WHERE id = ? LIMIT 1').get(famId) as
    | { id: string; owner_id: string }
    | undefined;
  if (!fam) {
    res.status(404).json({ error: 'Family not found' });
    return;
  }
  const cleaned = newOwnerRaw.replace(/^@/, '').toLowerCase();
  const targetUser = db
    .prepare(
      `SELECT u.id FROM users u LEFT JOIN profiles p ON p.id = u.id
       WHERE u.id = ? OR LOWER(p.username) = ? LIMIT 1`
    )
    .get(newOwnerRaw, cleaned) as { id: string } | undefined;
  if (!targetUser) {
    res.status(404).json({ error: 'Target user not found' });
    return;
  }
  const now = nowIso();
  db.prepare("UPDATE family_members SET role = 'member' WHERE family_id = ? AND user_id = ?").run(famId, fam.owner_id);
  db.prepare(
    `INSERT INTO family_members (family_id, user_id, role, status, joined_at)
     VALUES (?, ?, 'owner', 'active', ?)
     ON CONFLICT(family_id, user_id) DO UPDATE SET role = 'owner', status = 'active'`
  ).run(famId, targetUser.id, now);
  db.prepare('UPDATE families SET owner_id = ?, updated_at = ? WHERE id = ?').run(targetUser.id, now, famId);
  db.prepare(
    `INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), req.authUser!.id, famId, 'transfer_family_owner', `Transferred ownership to ${targetUser.id}`, now);
  res.json({ ok: true, familyId: famId, ownerId: targetUser.id });
});

adminRouter.delete('/families/:familyId/members/:userId', (req: AuthedRequest, res) => {
  const famId = String(req.params.familyId);
  const userId = String(req.params.userId);
  db.prepare('DELETE FROM family_members WHERE family_id = ? AND user_id = ?').run(famId, userId);
  const cnt = db
    .prepare("SELECT COUNT(*) as cnt FROM family_members WHERE family_id = ? AND status = 'active'")
    .get(famId) as { cnt: number };
  db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(Number(cnt?.cnt || 0), nowIso(), famId);
  db.prepare(
    `INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(generateId(), req.authUser!.id, userId, 'remove_family_member', `Removed from family ${famId}`, nowIso());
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

adminRouter.post('/tickets/:id/status', (req: AuthedRequest, res) => {
  const ticketId = String(req.params.id);
  const status = String(req.body?.status || '').trim();
  if (!['open', 'in_progress', 'resolved', 'closed'].includes(status)) {
    res.status(400).json({ error: 'Invalid ticket status' });
    return;
  }
  db.prepare('UPDATE support_tickets SET status = ?, updated_at = ? WHERE id = ?').run(status, nowIso(), ticketId);
  res.json({ ok: true, status });
});

adminRouter.get('/announcements', (_req, res) => {
  const announcements = db.prepare('SELECT * FROM announcements ORDER BY created_at DESC LIMIT 60').all();
  res.json({ ok: true, announcements });
});

adminRouter.post('/announcements', (req: AuthedRequest, res) => {
  const title = String(req.body?.title || '').trim();
  const message = String(req.body?.message || '').trim();
  if (!title || !message) {
    res.status(400).json({ error: 'Title and message are required' });
    return;
  }
  const id = `ann_${generateId().replace(/-/g, '').slice(0, 12)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO announcements (id, title, message, created_by, created_by_email, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(id, title, message, req.authUser!.id, req.authUser!.email, now);
  mirrorAnnouncement(
    { id, title, message, created_by: req.authUser!.id, created_by_email: req.authUser!.email, created_at: now },
    extractCallerFirebaseToken(req)
  );
  res.status(201).json({ ok: true, id });
});

adminRouter.delete('/announcements/:id', (req: AuthedRequest, res) => {
  const id = String(req.params.id);
  db.prepare('DELETE FROM announcements WHERE id = ?').run(id);
  deleteAnnouncementMirror(id, extractCallerFirebaseToken(req));
  res.json({ ok: true });
});

adminRouter.post('/official-messages', (req: AuthedRequest, res) => {
  const modEnabled = readNormalizedBoolSetting('official_chat_moderators_enabled', 'officialChatModeratorsEnabled', 'false');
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
  mirrorBannedWord({ id, word, match_mode: matchMode, action, updated_at: now }, extractCallerFirebaseToken(req));
  res.status(201).json({ ok: true, id });
});

adminRouter.put('/banned-words/:id', (req: AuthedRequest, res) => {
  const id = String(req.params.id);
  const existing = db.prepare('SELECT * FROM banned_words WHERE id = ? LIMIT 1').get(id) as Record<string, any> | undefined;
  if (!existing) {
    res.status(404).json({ error: 'Banned word not found' });
    return;
  }
  const word = req.body?.word !== undefined ? String(req.body.word).trim() : String(existing.word);
  if (word.length < 2) {
    res.status(400).json({ error: 'Word must be at least 2 characters' });
    return;
  }
  const matchMode =
    req.body?.matchMode !== undefined
      ? req.body.matchMode === 'exact'
        ? 'exact'
        : 'substring'
      : String(existing.match_mode || 'substring');
  const action =
    req.body?.action !== undefined
      ? req.body.action === 'flag'
        ? 'flag'
        : 'block'
      : String(existing.action || 'block');
  const now = nowIso();
  db.prepare(
    `UPDATE banned_words SET word = ?, word_lower = ?, match_mode = ?, action = ?, updated_at = ? WHERE id = ?`
  ).run(word, word.toLowerCase(), matchMode, action, now, id);
  mirrorBannedWord({ id, word, match_mode: matchMode, action, updated_at: now }, extractCallerFirebaseToken(req));
  res.json({ ok: true, word: { id, word, match_mode: matchMode, action, updated_at: now } });
});

adminRouter.delete('/banned-words/:id', (req: AuthedRequest, res) => {
  const id = String(req.params.id);
  db.prepare('DELETE FROM banned_words WHERE id = ?').run(id);
  deleteBannedWordMirror(id, extractCallerFirebaseToken(req));
  res.json({ ok: true });
});

adminRouter.get('/settings', (_req, res) => {
  res.json({ ok: true, settings: readSettingsPayload() });
});

const updateSettingsHandler = (req: AuthedRequest, res: any) => {
  if (req.adminRole !== 'super_admin') {
    res.status(403).json({ error: 'Super admin required' });
    return;
  }
  const uid = req.authUser!.id;
  const body = req.body || {};

  // Support Android AdminApiClient `{ key, value }` single-key updates
  const entries: Record<string, any> =
    typeof body.key === 'string' && 'value' in body ? { [body.key]: body.value } : body;

  if (entries.maintenanceMode !== undefined || entries.maintenance_mode !== undefined) {
    const raw = entries.maintenanceMode ?? entries.maintenance_mode;
    const val = raw === true || raw === 'true' ? 'true' : 'false';
    setAppSetting('maintenance_mode', val, uid);
    setAppSetting('maintenanceMode', val, uid);
  }
  if (entries.officialChatModeratorsEnabled !== undefined || entries.official_chat_moderators_enabled !== undefined) {
    const raw = entries.officialChatModeratorsEnabled ?? entries.official_chat_moderators_enabled;
    const val = raw === true || raw === 'true' ? 'true' : 'false';
    setAppSetting('official_chat_moderators_enabled', val, uid);
    setAppSetting('officialChatModeratorsEnabled', val, uid);
  }
  if (entries.warningThreshold !== undefined || entries.warning_threshold !== undefined) {
    const num = Math.max(1, Math.min(20, Number(entries.warningThreshold ?? entries.warning_threshold) || 3));
    setAppSetting('warning_threshold', String(num), uid);
  }
  if (entries.warningAutoAction !== undefined || entries.warning_auto_action !== undefined) {
    const act = String(entries.warningAutoAction ?? entries.warning_auto_action);
    if (['restrict', 'suspend', 'permanent_ban'].includes(act)) {
      setAppSetting('warning_auto_action', act, uid);
    }
  }
  if (entries.warningSuspendDays !== undefined || entries.warning_suspend_days !== undefined) {
    const days = Math.max(1, Math.min(365, Number(entries.warningSuspendDays ?? entries.warning_suspend_days) || 7));
    setAppSetting('warning_suspend_days', String(days), uid);
  }
  if (entries.socialHandles !== undefined) {
    const normalized = normalizeSocialMediaHandlesInput(entries.socialHandles);
    if (normalized.ok) {
      setAppSetting('social_media_handles', JSON.stringify(normalized.handles), uid);
    }
  }

  const nextSettings = readSettingsPayload();
  mirrorAppConfigSettings(nextSettings, extractCallerFirebaseToken(req));
  res.json({ ok: true, settings: nextSettings });
};

adminRouter.patch('/settings', updateSettingsHandler);
adminRouter.post('/settings', updateSettingsHandler);
