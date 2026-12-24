import { Router } from 'express';
import crypto from 'node:crypto';
import {
  generateRegistrationOptions,
  verifyRegistrationResponse,
  type AuthenticatorTransportFuture
} from '@simplewebauthn/server';
import {
  db,
  deleteAccountCompletely,
  findMatchedBannedWords,
  generateId,
  getProfileById,
  handleOwnerDepartureFromFamilies,
  hashPassword,
  recordActivityEvent,
  verifyPassword
} from '../db';
import { resolveWebAuthnContext } from '../webauthn';
import { createNotificationRecord, nowIso, requireAuth, type AuthedRequest } from '../middleware';
import { verifyTotp } from './authRoutes';

export const featuresRouter = Router();

function generateBase32Secret(bytes = 20): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const buf = crypto.randomBytes(bytes);
  let bits = '';
  for (const b of buf) bits += b.toString(2).padStart(8, '0');
  let out = '';
  for (let i = 0; i + 5 <= bits.length; i += 5) {
    out += alphabet[parseInt(bits.slice(i, i + 5), 2)];
  }
  return out;
}

// ---------- CALLS ----------

featuresRouter.get('/calls', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT c.*,
              cp.display_name as caller_display_name, cp.username as caller_username, cp.avatar_url as caller_avatar_url,
              rp.display_name as callee_display_name, rp.username as callee_username, rp.avatar_url as callee_avatar_url
       FROM calls c
       LEFT JOIN profiles cp ON cp.id = c.caller_id
       LEFT JOIN profiles rp ON rp.id = c.callee_id
       WHERE (c.caller_id = ? OR c.callee_id = ?)
         AND c.id NOT IN (SELECT call_id FROM deleted_calls WHERE user_id = ?)
       ORDER BY c.created_at DESC LIMIT 80`
    )
    .all(me, me, me);
  res.json({ ok: true, calls: rows });
});

featuresRouter.post('/calls', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const calleeId = String(req.body?.calleeId || '').trim();
  const callType = req.body?.callType === 'video' ? 'video' : 'audio';
  if (!calleeId || calleeId === me) {
    res.status(400).json({ error: 'Valid calleeId is required' });
    return;
  }
  const f1 = db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(me, calleeId);
  const f2 = db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(calleeId, me);
  if (!f1 || !f2) {
    res.status(403).json({ error: 'Mutual follow is required before placing audio/video calls' });
    return;
  }

  const callId = `call_${generateId().replace(/-/g, '').slice(0, 14)}`;
  const now = nowIso();
  const roomName = `lc_room_${callId}`;
  db.prepare(
    `INSERT INTO calls (id, caller_id, callee_id, call_type, status, room_name, started_at, created_at, updated_at)
     VALUES (?, ?, ?, ?, 'calling', ?, ?, ?, ?)`
  ).run(callId, me, calleeId, callType, roomName, now, now, now);

  recordActivityEvent({ eventType: 'call_started', userId: me, callType });
  const meProf = getProfileById(me);
  createNotificationRecord({
    userId: calleeId,
    actorId: me,
    type: callType === 'video' ? 'call_video' : 'call_audio',
    title: callType === 'video' ? 'Incoming Video Call' : 'Incoming Audio Call',
    message: `${meProf?.display_name || 'A friend'} started a ${callType} call with you.`,
    referenceId: callId
  });

  const created = db.prepare('SELECT * FROM calls WHERE id = ?').get(callId);
  res.status(201).json({ ok: true, call: created });
});

featuresRouter.patch('/calls/:callId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const callId = String(req.params.callId);
  const status = String(req.body?.status || '').trim();
  const allowed = ['ringing', 'connected', 'ended', 'rejected', 'missed', 'cancelled'];
  if (!allowed.includes(status)) {
    res.status(400).json({ error: 'Invalid call status' });
    return;
  }
  const row = db.prepare('SELECT * FROM calls WHERE id = ?').get(callId) as Record<string, any> | undefined;
  if (!row || (row.caller_id !== me && row.callee_id !== me)) {
    res.status(404).json({ error: 'Call not found' });
    return;
  }
  const now = nowIso();
  const answeredAt = status === 'connected' && !row.answered_at ? now : row.answered_at;
  const endedAt = ['ended', 'rejected', 'missed', 'cancelled'].includes(status) ? now : row.ended_at;
  db.prepare('UPDATE calls SET status = ?, answered_at = ?, ended_at = ?, updated_at = ? WHERE id = ?').run(
    status,
    answeredAt,
    endedAt,
    now,
    callId
  );
  res.json({ ok: true, call: db.prepare('SELECT * FROM calls WHERE id = ?').get(callId) });
});

featuresRouter.delete('/calls/:callId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('INSERT OR IGNORE INTO deleted_calls (user_id, call_id, deleted_at) VALUES (?, ?, ?)').run(
    me,
    String(req.params.callId),
    nowIso()
  );
  res.json({ ok: true });
});

// ---------- FAMILIES ----------

featuresRouter.get('/families', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const myFamilies = db
    .prepare(
      `SELECT f.*, fm.role as my_role, fm.relation_tag as my_relation_tag
       FROM families f
       JOIN family_members fm ON fm.family_id = f.id AND fm.user_id = ? AND fm.status = 'active'
       ORDER BY COALESCE(f.last_message_at, f.updated_at) DESC`
    )
    .all(me);
  const discoverFamilies = db
    .prepare(
      `SELECT f.* FROM families f
       WHERE f.id NOT IN (SELECT family_id FROM family_members WHERE user_id = ? AND status = 'active')
       ORDER BY f.member_count DESC, f.updated_at DESC LIMIT 20`
    )
    .all(me);
  const pendingInvites = db
    .prepare(`SELECT * FROM family_invites WHERE invitee_id = ? AND status = 'pending' ORDER BY created_at DESC`)
    .all(me);

  res.json({ ok: true, myFamilies, discoverFamilies, pendingInvites });
});

featuresRouter.post('/families', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const name = String(req.body?.name || '').trim().slice(0, 80);
  const joinApprovalRequired = req.body?.joinApprovalRequired !== false ? 1 : 0;
  const onlyAdminsCanSend = req.body?.onlyAdminsCanSend ? 1 : 0;
  if (name.length < 2) {
    res.status(400).json({ error: 'Family name must be at least 2 characters' });
    return;
  }

  const familyId = `fam_${generateId().replace(/-/g, '').slice(0, 14)}`;
  const inviteCode = `LC-${crypto.randomBytes(3).toString('hex').toUpperCase()}`;
  const now = nowIso();
  const meProf = getProfileById(me);

  db.prepare(
    `INSERT INTO families (id, name, owner_id, member_count, max_members, join_approval_required, only_admins_can_send, invite_code, invite_link_enabled, created_at, updated_at)
     VALUES (?, ?, ?, 1, 5000, ?, ?, ?, 1, ?, ?)`
  ).run(familyId, name, me, joinApprovalRequired, onlyAdminsCanSend, inviteCode, now, now);

  db.prepare(
    `INSERT INTO family_members (family_id, user_id, role, status, relation_tag, display_name, username, avatar_url, joined_at, updated_at)
     VALUES (?, ?, 'owner', 'active', 'Founder', ?, ?, ?, ?, ?)`
  ).run(
    familyId,
    me,
    meProf?.display_name || 'Owner',
    meProf?.username || '',
    meProf?.avatar_url || null,
    now,
    now
  );

  res.status(201).json({ ok: true, family: db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) });
});

featuresRouter.post('/families/join', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.body?.familyId || '').trim();
  const inviteCode = String(req.body?.inviteCode || '').trim().toUpperCase();

  const family = familyId
    ? (db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) as Record<string, any> | undefined)
    : (db.prepare('SELECT * FROM families WHERE UPPER(invite_code) = ?').get(inviteCode) as Record<string, any> | undefined);

  if (!family) {
    res.status(404).json({ error: 'Family group not found or invite code expired' });
    return;
  }

  const existing = db
    .prepare('SELECT * FROM family_members WHERE family_id = ? AND user_id = ?')
    .get(family.id, me) as Record<string, any> | undefined;
  if (existing?.status === 'removed') {
    res.status(403).json({ error: 'Removed members require admin approval before rejoining this Family' });
    return;
  }
  if (existing?.status === 'active') {
    res.json({ ok: true, status: 'active', familyId: family.id });
    return;
  }

  const meProf = getProfileById(me);
  const now = nowIso();
  if (family.join_approval_required && !inviteCode) {
    db.prepare(
      `INSERT OR REPLACE INTO family_requests (family_id, user_id, display_name, username, avatar_url, status, created_at)
       VALUES (?, ?, ?, ?, ?, 'pending', ?)`
    ).run(family.id, me, meProf?.display_name || 'User', meProf?.username || '', meProf?.avatar_url || null, now);
    createNotificationRecord({
      userId: family.owner_id,
      actorId: me,
      type: 'family_join_request',
      title: `Join request for ${family.name}`,
      message: `${meProf?.display_name || 'Someone'} asked to join ${family.name}.`,
      referenceId: family.id
    });
    res.json({ ok: true, status: 'pending', familyId: family.id });
    return;
  }

  db.prepare(
    `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
     VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)`
  ).run(family.id, me, meProf?.display_name || 'Member', meProf?.username || '', meProf?.avatar_url || null, now, now);

  const countRow = db
    .prepare("SELECT COUNT(*) as cnt FROM family_members WHERE family_id = ? AND status = 'active'")
    .get(family.id) as { cnt: number };
  db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(
    Number(countRow?.cnt || 1),
    now,
    family.id
  );
  res.json({ ok: true, status: 'active', familyId: family.id });
});

featuresRouter.get('/families/:familyId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const family = db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) as Record<string, any> | undefined;
  const myMember = db
    .prepare("SELECT * FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as Record<string, any> | undefined;
  if (!family || !myMember) {
    res.status(403).json({ error: 'Not a member of this Family group' });
    return;
  }
  const members = db
    .prepare("SELECT * FROM family_members WHERE family_id = ? AND status = 'active' ORDER BY role DESC, display_name ASC LIMIT 200")
    .all(familyId);
  const requests =
    myMember.role === 'owner' || myMember.role === 'admin'
      ? db.prepare("SELECT * FROM family_requests WHERE family_id = ? AND status = 'pending' ORDER BY created_at DESC").all(familyId)
      : [];
  const clearedAt = myMember.cleared_at || '';
  const messages = db
    .prepare(
      `SELECT * FROM family_messages
       WHERE family_id = ? AND (? = '' OR created_at > ?)
       ORDER BY created_at ASC LIMIT 200`
    )
    .all(familyId, clearedAt, clearedAt);

  res.json({ ok: true, family, myMember, members, requests, messages });
});

featuresRouter.post('/families/:familyId/messages', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const content = String(req.body?.content || '').trim();
  const isCheckin = Boolean(req.body?.safeCheckin);
  const family = db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) as Record<string, any> | undefined;
  const member = db
    .prepare("SELECT * FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as Record<string, any> | undefined;
  if (!family || !member) {
    res.status(403).json({ error: 'Not an active Family member' });
    return;
  }
  if (family.only_admins_can_send && member.role === 'member') {
    res.status(403).json({ error: 'Only Family admins can post right now' });
    return;
  }
  const textToSend = isCheckin && !content ? 'I am safe!' : content;
  if (!textToSend) {
    res.status(400).json({ error: 'Message content cannot be empty' });
    return;
  }
  const matched = findMatchedBannedWords(textToSend);
  if (matched.some((w) => w.action === 'block')) {
    res.status(400).json({ error: 'Message violates community guidelines' });
    return;
  }

  const msgId = `fmsg_${generateId().replace(/-/g, '').slice(0, 14)}`;
  const now = nowIso();
  const meProf = getProfileById(me);
  db.prepare(
    `INSERT INTO family_messages (id, family_id, sender_id, sender_name, sender_username, sender_avatar, sender_role, type, content, safe_checkin_at, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
  ).run(
    msgId,
    familyId,
    me,
    meProf?.display_name || member.display_name || 'Member',
    meProf?.username || member.username || '',
    meProf?.avatar_url || null,
    member.role,
    isCheckin ? 'safe_checkin' : 'text',
    textToSend,
    isCheckin ? now : null,
    now,
    now
  );

  db.prepare(
    `UPDATE families SET last_message_id = ?, last_message_text = ?, last_message_sender_id = ?, last_message_sender_name = ?, last_message_at = ?, updated_at = ? WHERE id = ?`
  ).run(msgId, textToSend.slice(0, 200), me, meProf?.display_name || 'Member', now, now, familyId);

  res.status(201).json({ ok: true, message: db.prepare('SELECT * FROM family_messages WHERE id = ?').get(msgId) });
});

featuresRouter.post('/families/:familyId/requests/:userId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const targetUserId = String(req.params.userId);
  const action = req.body?.action === 'reject' ? 'reject' : 'approve';
  const myMember = db
    .prepare("SELECT role FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as { role: string } | undefined;
  if (!myMember || (myMember.role !== 'owner' && myMember.role !== 'admin')) {
    res.status(403).json({ error: 'Only Family admins can review join requests' });
    return;
  }

  const now = nowIso();
  const reqRow = db
    .prepare('SELECT * FROM family_requests WHERE family_id = ? AND user_id = ?')
    .get(familyId, targetUserId) as Record<string, any> | undefined;
  if (!reqRow) {
    res.status(404).json({ error: 'Join request not found' });
    return;
  }

  db.prepare('UPDATE family_requests SET status = ?, reviewed_at = ?, reviewed_by = ? WHERE family_id = ? AND user_id = ?').run(
    action === 'approve' ? 'approved' : 'rejected',
    now,
    me,
    familyId,
    targetUserId
  );

  const family = db.prepare('SELECT name FROM families WHERE id = ?').get(familyId) as { name: string } | undefined;
  if (action === 'approve') {
    db.prepare(
      `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
       VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)`
    ).run(familyId, targetUserId, reqRow.display_name, reqRow.username, reqRow.avatar_url || null, now, now);
    const cnt = db
      .prepare("SELECT COUNT(*) as cnt FROM family_members WHERE family_id = ? AND status = 'active'")
      .get(familyId) as { cnt: number };
    db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(Number(cnt?.cnt || 1), now, familyId);
  }

  createNotificationRecord({
    userId: targetUserId,
    actorId: me,
    type: action === 'approve' ? 'family_join_approved' : 'family_join_rejected',
    title: action === 'approve' ? 'Family Request Approved' : 'Family Request Declined',
    message:
      action === 'approve'
        ? `You were approved to join ${family?.name || 'Family Group'}.`
        : `Your request to join ${family?.name || 'Family Group'} was declined.`,
    referenceId: familyId
  });

  res.json({ ok: true });
});

featuresRouter.post('/families/:familyId/leave', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const fam = db.prepare('SELECT owner_id FROM families WHERE id = ?').get(familyId) as { owner_id: string } | undefined;
  if (fam?.owner_id === me) {
    handleOwnerDepartureFromFamilies(me);
  }
  db.prepare('DELETE FROM family_members WHERE family_id = ? AND user_id = ?').run(familyId, me);
  const cnt = db
    .prepare("SELECT COUNT(*) as cnt FROM family_members WHERE family_id = ? AND status = 'active'")
    .get(familyId) as { cnt: number };
  db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(Number(cnt?.cnt || 0), nowIso(), familyId);
  res.json({ ok: true });
});

// ---------- NOTIFICATIONS ----------

featuresRouter.get('/notifications', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare('SELECT * FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT 100')
    .all(me) as Array<Record<string, any>>;
  const notifications = rows.map((r) => {
    let actor: Record<string, any> | null = null;
    try {
      actor = r.actor_json ? JSON.parse(r.actor_json) : null;
    } catch {}
    return {
      id: r.id,
      userId: r.user_id,
      actorId: r.actor_id,
      actorDisplayName: actor?.displayName || null,
      actorUsername: actor?.username || null,
      actorAvatarUrl: actor?.avatarUrl || null,
      type: r.type,
      title: r.title,
      message: r.message,
      referenceId: r.reference_id,
      isRead: Boolean(r.is_read),
      createdAt: r.created_at
    };
  });
  const unreadCount = notifications.filter((n) => !n.isRead).length;
  res.json({ ok: true, notifications, unreadCount });
});

featuresRouter.post('/notifications/:id/read', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?').run(
    String(req.params.id),
    req.authUser!.id
  );
  res.json({ ok: true });
});

featuresRouter.post('/notifications/read-all', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('UPDATE notifications SET is_read = 1 WHERE user_id = ?').run(req.authUser!.id);
  res.json({ ok: true });
});

featuresRouter.delete('/notifications/:id', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('DELETE FROM notifications WHERE id = ? AND user_id = ?').run(String(req.params.id), req.authUser!.id);
  res.json({ ok: true });
});

function readNotificationPreferences(userId: string) {
  const row = db
    .prepare(
      'SELECT messages, calls, follows, families, announcements, sound_enabled, updated_at FROM notification_preferences WHERE user_id = ? LIMIT 1'
    )
    .get(userId) as
    | {
        messages: number;
        calls: number;
        follows: number;
        families: number;
        announcements: number;
        sound_enabled: number;
        updated_at: string;
      }
    | undefined;
  if (!row) {
    return {
      messages: true,
      calls: true,
      follows: true,
      families: true,
      announcements: true,
      soundEnabled: true,
      updatedAt: null
    };
  }
  return {
    messages: Boolean(row.messages),
    calls: Boolean(row.calls),
    follows: Boolean(row.follows),
    families: Boolean(row.families),
    announcements: Boolean(row.announcements),
    soundEnabled: Boolean(row.sound_enabled),
    updatedAt: row.updated_at
  };
}

featuresRouter.get('/notifications/preferences', requireAuth, (req: AuthedRequest, res) => {
  const preferences = readNotificationPreferences(req.authUser!.id);
  res.json({ ok: true, preferences });
});

const upsertNotificationPrefsHandler = (req: AuthedRequest, res: any) => {
  const me = req.authUser!.id;
  const current = readNotificationPreferences(me);
  const body = req.body || {};
  const next = {
    messages: body.messages !== undefined ? Boolean(body.messages) : current.messages,
    calls: body.calls !== undefined ? Boolean(body.calls) : current.calls,
    follows: body.follows !== undefined ? Boolean(body.follows) : current.follows,
    families: body.families !== undefined ? Boolean(body.families) : current.families,
    announcements: body.announcements !== undefined ? Boolean(body.announcements) : current.announcements,
    soundEnabled: body.soundEnabled !== undefined ? Boolean(body.soundEnabled) : current.soundEnabled
  };
  const now = nowIso();
  db.prepare(
    `INSERT INTO notification_preferences (user_id, messages, calls, follows, families, announcements, sound_enabled, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?)
     ON CONFLICT(user_id) DO UPDATE SET
       messages = excluded.messages,
       calls = excluded.calls,
       follows = excluded.follows,
       families = excluded.families,
       announcements = excluded.announcements,
       sound_enabled = excluded.sound_enabled,
       updated_at = excluded.updated_at`
  ).run(
    me,
    next.messages ? 1 : 0,
    next.calls ? 1 : 0,
    next.follows ? 1 : 0,
    next.families ? 1 : 0,
    next.announcements ? 1 : 0,
    next.soundEnabled ? 1 : 0,
    now
  );
  res.json({ ok: true, preferences: { ...next, updatedAt: now } });
};

featuresRouter.put('/notifications/preferences', requireAuth, upsertNotificationPrefsHandler);
featuresRouter.patch('/notifications/preferences', requireAuth, upsertNotificationPrefsHandler);

// ---------- SECURITY & SETTINGS ----------

featuresRouter.get('/security/state', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const sec = db.prepare('SELECT * FROM user_security WHERE user_id = ?').get(me) as
    | { two_step_enabled: number; two_step_method: string | null }
    | undefined;
  const passkeys = db
    .prepare('SELECT id, name, created_at, last_used_at FROM passkeys WHERE user_id = ? ORDER BY created_at DESC')
    .all(me);
  const alerts = db
    .prepare('SELECT * FROM security_alerts WHERE user_id = ? ORDER BY created_at DESC LIMIT 30')
    .all(me) as Array<{ id: string; read_at?: string | null }>;
  const unreadAlertsCount = Number(
    (
      db
        .prepare('SELECT COUNT(*) as cnt FROM security_alerts WHERE user_id = ? AND read_at IS NULL')
        .get(me) as { cnt: number }
    )?.cnt || 0
  );
  const unusedBackupCodes = Number(
    (
      db
        .prepare('SELECT COUNT(*) as cnt FROM backup_codes WHERE user_id = ? AND used_at IS NULL')
        .get(me) as { cnt: number }
    )?.cnt || 0
  );

  res.json({
    ok: true,
    twoStepEnabled: Boolean(sec?.two_step_enabled),
    twoStepMethod: sec?.two_step_method || null,
    unusedBackupCodes,
    backupCodesCount: unusedBackupCodes,
    unreadAlertsCount,
    passkeys,
    alerts,
    hasPassword: Boolean(req.authUser!.password_hash)
  });
});

featuresRouter.post('/security/alerts/:id/read', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const id = String(req.params.id);
  db.prepare('UPDATE security_alerts SET read_at = ? WHERE id = ? AND user_id = ? AND read_at IS NULL').run(
    nowIso(),
    id,
    me
  );
  res.json({ ok: true });
});

featuresRouter.post('/security/alerts/read-all', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('UPDATE security_alerts SET read_at = ? WHERE user_id = ? AND read_at IS NULL').run(nowIso(), me);
  res.json({ ok: true });
});

featuresRouter.post('/security/two-step/email-enable', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const now = nowIso();
  db.prepare(
    `INSERT OR REPLACE INTO user_security (user_id, two_step_enabled, two_step_method, totp_secret_enc, updated_at)
     VALUES (?, 1, 'email', NULL, ?)`
  ).run(me, now);
  db.prepare(
    `INSERT INTO security_alerts (id, user_id, type, title, detail, created_at) VALUES (?, ?, 'two_step_enabled', '2-Step Verification Enabled', 'Email / Google verification protection turned on.', ?)`
  ).run(generateId(), me, now);
  res.json({ ok: true, twoStepEnabled: true, twoStepMethod: 'email' });
});

featuresRouter.get('/moderation/banned-words', (_req, res) => {
  const rows = db
    .prepare("SELECT word_lower, match_mode FROM banned_words WHERE action = 'block'")
    .all() as Array<{ word_lower: string; match_mode: string }>;
  res.json({ ok: true, words: rows });
});

featuresRouter.patch('/account/private-details', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const me = user.id;
  const now = nowIso();
  const nextEmailRaw = req.body?.email;
  const nextPhoneRaw = req.body?.phoneNumber;
  const nextAgeRaw = req.body?.age;

  let changed: string[] = [];

  if (nextEmailRaw !== undefined) {
    const email = String(nextEmailRaw || '').trim().toLowerCase();
    if (!email || !email.includes('@')) {
      res.status(400).json({ error: 'Enter a valid email address.' });
      return;
    }
    if (email !== user.email.toLowerCase()) {
      const conflict = db
        .prepare('SELECT id FROM users WHERE LOWER(email) = LOWER(?) AND id != ? LIMIT 1')
        .get(email, me) as { id: string } | undefined;
      if (conflict) {
        res.status(409).json({ error: 'This email address is already in use by another account.' });
        return;
      }
      db.prepare('UPDATE users SET email = ?, updated_at = ? WHERE id = ?').run(email, now, me);
      db.prepare('UPDATE profiles SET email = ?, updated_at = ? WHERE id = ?').run(email, now, me);
      changed.push('email');
    }
  }

  if (nextPhoneRaw !== undefined) {
    const cleanedPhone = String(nextPhoneRaw || '').replace(/\s+/g, '').trim();
    const digits = cleanedPhone.replace(/\D/g, '');
    if (digits.length < 7 || digits.length > 15) {
      res.status(400).json({ error: 'Enter a valid phone number (7–15 digits).' });
      return;
    }
    const secret = process.env.PHONE_HASH_SECRET || 'liveconnect-phone-salt-v1';
    const phoneHash = crypto.createHmac('sha256', secret).update(cleanedPhone).digest('hex');
    const conflict = db
      .prepare('SELECT id FROM profiles WHERE (phone_number = ? OR phone_hash = ?) AND id != ? LIMIT 1')
      .get(cleanedPhone, phoneHash, me) as { id: string } | undefined;
    if (conflict) {
      res.status(409).json({ error: 'This phone number is already associated with another account.' });
      return;
    }
    db.prepare('UPDATE users SET phone = ?, updated_at = ? WHERE id = ?').run(cleanedPhone, now, me);
    db.prepare('UPDATE profiles SET phone_number = ?, phone_hash = ?, updated_at = ? WHERE id = ?').run(
      cleanedPhone,
      phoneHash,
      now,
      me
    );
    changed.push('phone');
  }

  if (nextAgeRaw !== undefined) {
    const age = Number(nextAgeRaw);
    if (!Number.isFinite(age) || age < 18 || age > 120) {
      res.status(400).json({ error: 'Age must be between 18 and 120.' });
      return;
    }
    db.prepare('UPDATE profiles SET age = ?, updated_at = ? WHERE id = ?').run(Math.floor(age), now, me);
    changed.push('age');
  }

  if (changed.length > 0 && (changed.includes('email') || changed.includes('phone'))) {
    db.prepare(
      `INSERT INTO security_alerts (id, user_id, type, title, detail, created_at) VALUES (?, ?, 'account_updated', 'Account Information Updated', ?, ?)`
    ).run(generateId(), me, `Updated private account fields: ${changed.join(', ')}.`, now);
  }

  const prof = db.prepare('SELECT email, phone_number, age FROM profiles WHERE id = ?').get(me) as {
    email?: string;
    phone_number?: string;
    age?: number;
  };
  res.json({
    ok: true,
    selfMeta: {
      email: prof?.email || user.email,
      phoneNumber: prof?.phone_number || null,
      age: prof?.age ? Number(prof.age) : null
    }
  });
});

featuresRouter.post('/account/delete', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const confirmText = String(req.body?.confirmText || '').trim().toUpperCase();
  const password = String(req.body?.password || '');

  if (confirmText !== 'DELETE') {
    res.status(400).json({ error: 'Type DELETE exactly to confirm permanent account removal.' });
    return;
  }
  if (user.password_hash && (!password || !verifyPassword(password, user.password_hash))) {
    res.status(401).json({ error: 'Incorrect current password.' });
    return;
  }

  deleteAccountCompletely(user.id, false);
  res.json({ ok: true, deleted: true });
});

featuresRouter.post('/security/step-up', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const password = String(req.body?.password || '');
  if (!user.password_hash) {
    res.json({ ok: true, method: 'oauth_session' });
    return;
  }
  if (!verifyPassword(password, user.password_hash)) {
    res.status(401).json({ error: 'Incorrect current password' });
    return;
  }
  res.json({ ok: true, method: 'password' });
});

featuresRouter.post('/security/two-step/setup', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const secret = generateBase32Secret(20);
  const label = encodeURIComponent(`LiveConnect:${user.email}`);
  const otpauthUri = `otpauth://totp/${label}?secret=${secret}&issuer=LiveConnect`;
  db.prepare(
    `INSERT OR REPLACE INTO user_security (user_id, two_step_enabled, two_step_method, totp_secret_enc, updated_at)
     VALUES (?, 0, 'totp', ?, ?)`
  ).run(user.id, secret, nowIso());

  res.json({ ok: true, secret, otpauthUri });
});

featuresRouter.post('/security/two-step/verify', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const code = String(req.body?.code || '').trim();
  const sec = db.prepare('SELECT totp_secret_enc FROM user_security WHERE user_id = ?').get(me) as
    | { totp_secret_enc: string | null }
    | undefined;
  if (!sec?.totp_secret_enc || !verifyTotp(sec.totp_secret_enc, code)) {
    res.status(400).json({ error: 'Invalid 6-digit authenticator code' });
    return;
  }
  db.prepare('UPDATE user_security SET two_step_enabled = 1, updated_at = ? WHERE user_id = ?').run(nowIso(), me);
  db.prepare(
    `INSERT INTO security_alerts (id, user_id, type, title, detail, created_at) VALUES (?, ?, 'two_step_enabled', '2-Step Verification Enabled', 'Authenticator app protection turned on.', ?)`
  ).run(generateId(), me, nowIso());
  res.json({ ok: true, twoStepEnabled: true });
});

featuresRouter.post('/security/two-step/disable', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare(
    `INSERT OR REPLACE INTO user_security (user_id, two_step_enabled, two_step_method, totp_secret_enc, updated_at)
     VALUES (?, 0, NULL, NULL, ?)`
  ).run(me, nowIso());
  res.json({ ok: true, twoStepEnabled: false });
});

featuresRouter.post('/security/backup-codes/generate', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const now = nowIso();
  db.prepare('DELETE FROM backup_codes WHERE user_id = ?').run(me);
  const plainCodes: string[] = [];
  const stmt = db.prepare(
    `INSERT INTO backup_codes (id, user_id, code_hash, created_at) VALUES (?, ?, ?, ?)`
  );
  for (let i = 0; i < 8; i++) {
    const code = `${crypto.randomBytes(2).toString('hex').toUpperCase()}-${crypto.randomBytes(2).toString('hex').toUpperCase()}`;
    plainCodes.push(code);
    const hash = crypto.createHash('sha256').update(code).digest('hex');
    stmt.run(generateId(), me, hash, now);
  }
  res.json({ ok: true, codes: plainCodes });
});

featuresRouter.post('/security/change-password', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const currentPassword = String(req.body?.currentPassword || '');
  const newPassword = String(req.body?.newPassword || '');
  if (newPassword.length < 6) {
    res.status(400).json({ error: 'New password must be at least 6 characters' });
    return;
  }
  if (user.password_hash && !verifyPassword(currentPassword, user.password_hash)) {
    res.status(401).json({ error: 'Current password is incorrect' });
    return;
  }
  db.prepare('UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?').run(
    hashPassword(newPassword),
    nowIso(),
    user.id
  );
  res.json({ ok: true });
});

featuresRouter.post('/security/passkeys/register/options', requireAuth, async (req: AuthedRequest, res) => {
  const user = req.authUser!;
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

featuresRouter.post('/security/passkeys/register', requireAuth, async (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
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

    db.prepare(
      `INSERT INTO security_alerts (id, user_id, type, title, detail, created_at) VALUES (?, ?, 'passkey_added', 'Passkey Registered', ?, ?)`
    ).run(generateId(), me, `Cryptographically verified passkey "${name}" added.`, now);

    res.status(201).json({
      ok: true,
      passkey: db.prepare('SELECT id, name, created_at FROM passkeys WHERE id = ?').get(id)
    });
  } catch (err) {
    res.status(400).json({
      error: err instanceof Error ? err.message : 'Unable to verify passkey attestation'
    });
  }
});

featuresRouter.delete('/security/passkeys/:id', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('DELETE FROM passkeys WHERE id = ? AND user_id = ?').run(String(req.params.id), req.authUser!.id);
  res.json({ ok: true });
});

// ---------- ANNOUNCEMENTS, SUPPORT, REPORTS, VERIFICATION & APPEALS ----------

featuresRouter.get('/announcements', requireAuth, (_req, res) => {
  const rows = db.prepare('SELECT * FROM announcements ORDER BY created_at DESC LIMIT 30').all();
  res.json({ ok: true, announcements: rows });
});

featuresRouter.get('/support/tickets', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const tickets = db
    .prepare('SELECT * FROM support_tickets WHERE user_id = ? ORDER BY updated_at DESC LIMIT 50')
    .all(me) as Array<Record<string, any>>;
  const withReplies = tickets.map((t) => ({
    ...t,
    replies: db.prepare('SELECT * FROM support_ticket_replies WHERE ticket_id = ? ORDER BY created_at ASC').all(t.id)
  }));
  res.json({ ok: true, tickets: withReplies });
});

featuresRouter.post('/support/tickets', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const prof = getProfileById(user.id);
  const category = String(req.body?.category || 'general').trim().slice(0, 48);
  const subject = String(req.body?.subject || '').trim().slice(0, 140);
  const message = String(req.body?.message || '').trim().slice(0, 3000);
  if (subject.length < 3 || message.length < 5) {
    res.status(400).json({ error: 'Provide a clear subject and description' });
    return;
  }
  const id = `tkt_${generateId().replace(/-/g, '').slice(0, 12)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO support_tickets (id, user_id, user_email, username, display_name, category, subject, message, status, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'open', ?, ?)`
  ).run(id, user.id, user.email, prof?.username || null, prof?.display_name || null, category, subject, message, now, now);

  res.status(201).json({ ok: true, ticket: db.prepare('SELECT * FROM support_tickets WHERE id = ?').get(id) });
});

featuresRouter.post('/support/tickets/:id/replies', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const ticketId = String(req.params.id);
  const message = String(req.body?.message || '').trim().slice(0, 2000);
  const ticket = db.prepare('SELECT * FROM support_tickets WHERE id = ?').get(ticketId) as Record<string, any> | undefined;
  if (!ticket || ticket.user_id !== user.id) {
    res.status(404).json({ error: 'Support ticket not found' });
    return;
  }
  if (!message) {
    res.status(400).json({ error: 'Reply cannot be empty' });
    return;
  }
  const prof = getProfileById(user.id);
  const replyId = `rep_${generateId().replace(/-/g, '').slice(0, 12)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO support_ticket_replies (id, ticket_id, sender_id, sender_role, sender_name, message, created_at)
     VALUES (?, ?, ?, 'user', ?, ?, ?)`
  ).run(replyId, ticketId, user.id, prof?.display_name || user.email, message, now);
  db.prepare('UPDATE support_tickets SET updated_at = ? WHERE id = ?').run(now, ticketId);
  res.status(201).json({ ok: true });
});

featuresRouter.post('/reports/user', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const reportedUserId = String(req.body?.reportedUserId || '').trim();
  const category = String(req.body?.category || 'other').trim();
  const details = String(req.body?.details || '').trim().slice(0, 1500);
  const source = String(req.body?.source || 'profile').trim();
  const alsoBlock = Boolean(req.body?.alsoBlock);

  if (!reportedUserId || reportedUserId === me) {
    res.status(400).json({ error: 'Valid target user is required' });
    return;
  }
  const targetProf = getProfileById(reportedUserId);
  const id = `rpt_${generateId().replace(/-/g, '').slice(0, 14)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO user_reports (id, reporter_id, reported_user_id, reported_username, reported_display_name, category, details, source, also_blocked, status, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'pending', ?, ?)`
  ).run(
    id,
    me,
    reportedUserId,
    targetProf?.username || null,
    targetProf?.display_name || null,
    category,
    details || null,
    source,
    alsoBlock ? 1 : 0,
    now,
    now
  );

  if (alsoBlock) {
    db.prepare('INSERT OR IGNORE INTO blocked_users (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)').run(
      me,
      reportedUserId,
      now
    );
  }
  res.status(201).json({ ok: true, reportId: id });
});

featuresRouter.post('/reports/problem', requireAuth, (req: AuthedRequest, res) => {
  const id = `prob_${generateId().replace(/-/g, '').slice(0, 12)}`;
  const category = String(req.body?.category || 'bug').trim();
  const description = String(req.body?.description || '').trim();
  if (description.length < 5) {
    res.status(400).json({ error: 'Describe the issue cleanly' });
    return;
  }
  db.prepare(
    `INSERT INTO problem_reports (id, user_id, category, description, status, created_at) VALUES (?, ?, ?, ?, 'submitted', ?)`
  ).run(id, req.authUser!.id, category, description, nowIso());
  res.status(201).json({ ok: true, id });
});

featuresRouter.get('/verification-requests/me', requireAuth, (req: AuthedRequest, res) => {
  const rows = db
    .prepare('SELECT * FROM verification_requests WHERE user_id = ? ORDER BY created_at DESC LIMIT 10')
    .all(req.authUser!.id);
  res.json({ ok: true, requests: rows });
});

featuresRouter.post('/verification-requests', requireAuth, (req: AuthedRequest, res) => {
  const fullName = String(req.body?.fullName || '').trim().slice(0, 100);
  const reason = String(req.body?.reason || '').trim().slice(0, 1000);
  const link = req.body?.link ? String(req.body.link).trim().slice(0, 400) : null;
  if (fullName.length < 2 || reason.length < 10) {
    res.status(400).json({ error: 'Enter full name and verification reason' });
    return;
  }
  const id = `vr_${generateId().replace(/-/g, '').slice(0, 12)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO verification_requests (id, user_id, full_name, reason, link, status, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, 'pending', ?, ?)`
  ).run(id, req.authUser!.id, fullName, reason, link, now, now);
  res.status(201).json({ ok: true, id });
});

featuresRouter.get('/appeals/me', requireAuth, (req: AuthedRequest, res) => {
  const appeals = db
    .prepare('SELECT * FROM appeals WHERE user_id = ? ORDER BY created_at DESC LIMIT 10')
    .all(req.authUser!.id);
  res.json({ ok: true, appeals });
});

featuresRouter.post('/appeals', requireAuth, (req: AuthedRequest, res) => {
  const reason = String(req.body?.reason || '').trim().slice(0, 1500);
  if (reason.length < 10) {
    res.status(400).json({ error: 'Please explain why the restriction or ban should be reviewed' });
    return;
  }
  const id = `apl_${generateId().replace(/-/g, '').slice(0, 12)}`;
  const now = nowIso();
  const due = new Date(Date.now() + 3 * 24 * 60 * 60 * 1000).toISOString();
  db.prepare(
    `INSERT INTO appeals (id, user_id, reason, status, decision_due_at, created_at, updated_at)
     VALUES (?, ?, ?, 'pending', ?, ?, ?)`
  ).run(id, req.authUser!.id, reason, due, now, now);
  res.status(201).json({ ok: true, id });
});
