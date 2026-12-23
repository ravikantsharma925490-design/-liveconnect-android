import { Router } from 'express';
import crypto from 'node:crypto';
import { db, generateId, getProfileById } from '../db';
import { createNotificationRecord, nowIso, requireAuth, type AuthedRequest } from '../middleware';

export const androidFamilyCompatRouter = Router();

function makeId(prefix: string): string {
  return `${prefix}_${generateId()}`;
}

function makeInviteCode(): string {
  return crypto.randomBytes(4).toString('hex').toUpperCase();
}

function safeJsonParse<T>(raw: string | null | undefined, fallback: T): T {
  if (!raw) return fallback;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

androidFamilyCompatRouter.post('/family', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const prof = getProfileById(me.id);
  const name = String(req.body?.name || 'New Family').trim().slice(0, 80);
  const photoUrl = req.body?.photoUrl ? String(req.body.photoUrl) : null;
  const joinApproval = req.body?.joinApprovalRequired ? 1 : 0;
  const onlyAdmins = req.body?.onlyAdminsCanSend ? 1 : 0;
  const familyId = String(req.body?.id || makeId('fam'));
  const code = makeInviteCode();
  const now = nowIso();

  db.prepare(
    `INSERT INTO families (id, name, photo_url, owner_id, member_count, max_members, join_approval_required, only_admins_can_send, invite_code, invite_link_enabled, created_at, updated_at)
     VALUES (?, ?, ?, ?, 1, 5000, ?, ?, ?, 1, ?, ?)`
  ).run(familyId, name, photoUrl, me.id, joinApproval, onlyAdmins, code, now, now);

  db.prepare(
    `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
     VALUES (?, ?, 'owner', 'active', ?, ?, ?, ?, ?)`
  ).run(familyId, me.id, prof?.display_name || me.email, prof?.username || 'user', prof?.avatar_url || null, now, now);

  res.status(201).json({ ok: true, family: db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) });
});

androidFamilyCompatRouter.patch('/family/:familyId', requireAuth, (req: AuthedRequest, res) => {
  const familyId = String(req.params.familyId || '').trim();
  const name = req.body?.name ? String(req.body.name).trim().slice(0, 80) : null;
  const now = nowIso();
  if (name) db.prepare('UPDATE families SET name = ?, updated_at = ? WHERE id = ?').run(name, now, familyId);
  if (req.body?.joinApprovalRequired !== undefined) {
    db.prepare('UPDATE families SET join_approval_required = ?, updated_at = ? WHERE id = ?').run(
      req.body.joinApprovalRequired ? 1 : 0,
      now,
      familyId
    );
  }
  if (req.body?.onlyAdminsCanSend !== undefined) {
    db.prepare('UPDATE families SET only_admins_can_send = ?, updated_at = ? WHERE id = ?').run(
      req.body.onlyAdminsCanSend ? 1 : 0,
      now,
      familyId
    );
  }
  res.json({ ok: true, family: db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) });
});

androidFamilyCompatRouter.delete('/family/:familyId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const fam = db.prepare('SELECT owner_id FROM families WHERE id = ?').get(familyId) as { owner_id: string } | undefined;
  if (!fam || fam.owner_id !== me) {
    res.status(403).json({ ok: false, error: 'Only the owner can delete this family' });
    return;
  }
  db.prepare('DELETE FROM family_messages WHERE family_id = ?').run(familyId);
  db.prepare('DELETE FROM family_members WHERE family_id = ?').run(familyId);
  db.prepare('DELETE FROM family_requests WHERE family_id = ?').run(familyId);
  db.prepare('DELETE FROM family_invites WHERE family_id = ?').run(familyId);
  db.prepare('DELETE FROM families WHERE id = ?').run(familyId);
  res.json({ ok: true });
});

androidFamilyCompatRouter.post('/family/:familyId/invites', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const prof = getProfileById(me.id);
  const familyId = String(req.params.familyId || '').trim();
  const fam = db.prepare('SELECT name, photo_url FROM families WHERE id = ?').get(familyId) as
    | { name: string; photo_url: string | null }
    | undefined;
  if (!fam) {
    res.status(404).json({ ok: false, error: 'Family not found' });
    return;
  }
  const userIds = Array.isArray(req.body?.userIds) ? req.body.userIds.map(String).filter(Boolean) : [];
  const now = nowIso();
  const stmt = db.prepare(
    `INSERT INTO family_invites (id, family_id, family_name, family_photo_url, inviter_id, inviter_name, invitee_id, status, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', ?)`
  );
  for (const uid of userIds) {
    const invId = makeId('finv');
    stmt.run(invId, familyId, fam.name, fam.photo_url, me.id, prof?.display_name || me.email, uid, now);
    createNotificationRecord({ userId: uid, actorId: me.id, type: 'family_invite', title: 'Family invite', message: `invited you to join ${fam.name}`, referenceId: familyId });
  }
  res.json({ ok: true, invited: userIds.length });
});

androidFamilyCompatRouter.post('/family/invites/:inviteId/respond', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const prof = getProfileById(me.id);
  const inviteId = String(req.params.inviteId || '').trim();
  const accept = Boolean(req.body?.accept);
  const inv = db
    .prepare('SELECT * FROM family_invites WHERE id = ? AND invitee_id = ?')
    .get(inviteId, me.id) as { family_id: string } | undefined;
  if (!inv) {
    res.status(404).json({ ok: false, error: 'Invite not found' });
    return;
  }
  const now = nowIso();
  db.prepare('UPDATE family_invites SET status = ?, responded_at = ? WHERE id = ?').run(
    accept ? 'accepted' : 'declined',
    now,
    inviteId
  );
  if (accept) {
    db.prepare(
      `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
       VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)`
    ).run(inv.family_id, me.id, prof?.display_name || me.email, prof?.username || 'user', prof?.avatar_url || null, now, now);
    const cnt = (db.prepare("SELECT COUNT(*) AS c FROM family_members WHERE family_id = ? AND status = 'active'").get(inv.family_id) as { c: number }).c;
    db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(cnt, now, inv.family_id);
  }
  res.json({ ok: true, accepted: accept });
});

androidFamilyCompatRouter.post('/family/join', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const prof = getProfileById(me.id);
  const code = String(req.body?.code || req.body?.inviteCode || '').trim().toUpperCase();
  const fam = db.prepare('SELECT * FROM families WHERE UPPER(invite_code) = ?').get(code) as
    | { id: string; join_approval_required: number; invite_link_enabled: number; member_count: number; max_members: number }
    | undefined;
  if (!fam || !fam.invite_link_enabled) {
    res.status(404).json({ ok: false, error: 'Invalid or disabled invite code' });
    return;
  }
  const now = nowIso();
  if (fam.join_approval_required) {
    db.prepare(
      `INSERT OR REPLACE INTO family_requests (family_id, user_id, display_name, username, avatar_url, status, invite_code, created_at)
       VALUES (?, ?, ?, ?, ?, 'pending', ?, ?)`
    ).run(fam.id, me.id, prof?.display_name || me.email, prof?.username || 'user', prof?.avatar_url || null, code, now);
    res.json({ ok: true, status: 'pending', familyId: fam.id });
    return;
  }
  db.prepare(
    `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
     VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)`
  ).run(fam.id, me.id, prof?.display_name || me.email, prof?.username || 'user', prof?.avatar_url || null, now, now);
  const cnt = (db.prepare("SELECT COUNT(*) AS c FROM family_members WHERE family_id = ? AND status = 'active'").get(fam.id) as { c: number }).c;
  db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(cnt, now, fam.id);
  res.json({ ok: true, status: 'joined', familyId: fam.id });
});

androidFamilyCompatRouter.post('/family/:familyId/requests/:userId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const userId = String(req.params.userId || '').trim();
  const approve = Boolean(req.body?.approve);
  const now = nowIso();
  db.prepare('UPDATE family_requests SET status = ?, reviewed_at = ?, reviewed_by = ? WHERE family_id = ? AND user_id = ?').run(
    approve ? 'approved' : 'declined',
    now,
    me,
    familyId,
    userId
  );
  if (approve) {
    const prof = getProfileById(userId);
    db.prepare(
      `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
       VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)`
    ).run(familyId, userId, prof?.display_name || 'Member', prof?.username || 'user', prof?.avatar_url || null, now, now);
    const cnt = (db.prepare("SELECT COUNT(*) AS c FROM family_members WHERE family_id = ? AND status = 'active'").get(familyId) as { c: number }).c;
    db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(cnt, now, familyId);
  }
  res.json({ ok: true, approved: approve });
});

androidFamilyCompatRouter.post('/family/:familyId/requests/bulk', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const approve = Boolean(req.body?.approve);
  const pending = db
    .prepare("SELECT user_id FROM family_requests WHERE family_id = ? AND status = 'pending'")
    .all(familyId) as Array<{ user_id: string }>;
  const now = nowIso();
  for (const r of pending) {
    db.prepare('UPDATE family_requests SET status = ?, reviewed_at = ?, reviewed_by = ? WHERE family_id = ? AND user_id = ?').run(
      approve ? 'approved' : 'declined',
      now,
      me,
      familyId,
      r.user_id
    );
    if (approve) {
      const prof = getProfileById(r.user_id);
      db.prepare(
        `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
         VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)`
      ).run(familyId, r.user_id, prof?.display_name || 'Member', prof?.username || 'user', prof?.avatar_url || null, now, now);
    }
  }
  const cnt = (db.prepare("SELECT COUNT(*) AS c FROM family_members WHERE family_id = ? AND status = 'active'").get(familyId) as { c: number }).c;
  db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(cnt, now, familyId);
  res.json({ ok: true, processed: pending.length });
});

androidFamilyCompatRouter.patch('/family/:familyId/members/:userId/role', requireAuth, (req: AuthedRequest, res) => {
  const role = String(req.body?.role || 'member').trim();
  db.prepare('UPDATE family_members SET role = ?, updated_at = ? WHERE family_id = ? AND user_id = ?').run(
    role,
    nowIso(),
    String(req.params.familyId),
    String(req.params.userId)
  );
  res.json({ ok: true, role });
});

androidFamilyCompatRouter.patch('/family/:familyId/members/:userId/relation', requireAuth, (req: AuthedRequest, res) => {
  const tag = String(req.body?.relationTag || '').trim().slice(0, 40);
  db.prepare('UPDATE family_members SET relation_tag = ?, updated_at = ? WHERE family_id = ? AND user_id = ?').run(
    tag,
    nowIso(),
    String(req.params.familyId),
    String(req.params.userId)
  );
  res.json({ ok: true, relationTag: tag });
});

androidFamilyCompatRouter.delete('/family/:familyId/members/:userId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const userId = String(req.params.userId || '').trim();
  const now = nowIso();
  db.prepare("UPDATE family_members SET status = 'removed', removed_at = ?, removed_by = ?, updated_at = ? WHERE family_id = ? AND user_id = ?").run(
    now,
    me,
    now,
    familyId,
    userId
  );
  const cnt = (db.prepare("SELECT COUNT(*) AS c FROM family_members WHERE family_id = ? AND status = 'active'").get(familyId) as { c: number }).c;
  db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(cnt, now, familyId);
  res.json({ ok: true });
});

androidFamilyCompatRouter.post('/family/:familyId/members/:userId/allow-rejoin', requireAuth, (req: AuthedRequest, res) => {
  db.prepare("DELETE FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'removed'").run(
    String(req.params.familyId),
    String(req.params.userId)
  );
  res.json({ ok: true });
});

androidFamilyCompatRouter.post('/family/:familyId/transfer-ownership', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const newOwnerId = String(req.body?.newOwnerId || '').trim();
  const now = nowIso();
  db.prepare('UPDATE families SET owner_id = ?, updated_at = ? WHERE id = ? AND owner_id = ?').run(newOwnerId, now, familyId, me);
  db.prepare("UPDATE family_members SET role = 'admin', updated_at = ? WHERE family_id = ? AND user_id = ?").run(now, familyId, me);
  db.prepare("UPDATE family_members SET role = 'owner', updated_at = ? WHERE family_id = ? AND user_id = ?").run(now, familyId, newOwnerId);
  res.json({ ok: true });
});

androidFamilyCompatRouter.post('/family/:familyId/leave', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const now = nowIso();
  db.prepare('DELETE FROM family_members WHERE family_id = ? AND user_id = ?').run(familyId, me);
  const cnt = (db.prepare("SELECT COUNT(*) AS c FROM family_members WHERE family_id = ? AND status = 'active'").get(familyId) as { c: number }).c;
  db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(cnt, now, familyId);
  res.json({ ok: true });
});

androidFamilyCompatRouter.patch('/family/:familyId/mute', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const seconds = Number(req.body?.seconds || 0);
  if (seconds < 0) {
    db.prepare('UPDATE family_members SET is_muted_always = 1, muted_until = NULL WHERE family_id = ? AND user_id = ?').run(familyId, me);
  } else if (seconds > 0) {
    const until = new Date(Date.now() + seconds * 1000).toISOString();
    db.prepare('UPDATE family_members SET is_muted_always = 0, muted_until = ? WHERE family_id = ? AND user_id = ?').run(until, familyId, me);
  } else {
    db.prepare('UPDATE family_members SET is_muted_always = 0, muted_until = NULL WHERE family_id = ? AND user_id = ?').run(familyId, me);
  }
  res.json({ ok: true });
});

androidFamilyCompatRouter.post('/family/:familyId/invite-link/reset', requireAuth, (req: AuthedRequest, res) => {
  const code = makeInviteCode();
  db.prepare('UPDATE families SET invite_code = ?, updated_at = ? WHERE id = ?').run(code, nowIso(), String(req.params.familyId));
  res.json({ ok: true, inviteCode: code });
});

androidFamilyCompatRouter.patch('/family/:familyId/invite-link', requireAuth, (req: AuthedRequest, res) => {
  const enabled = req.body?.enabled ? 1 : 0;
  db.prepare('UPDATE families SET invite_link_enabled = ?, updated_at = ? WHERE id = ?').run(enabled, nowIso(), String(req.params.familyId));
  res.json({ ok: true, enabled: Boolean(enabled) });
});

androidFamilyCompatRouter.post('/family/:familyId/messages', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!;
  const prof = getProfileById(me.id);
  const familyId = String(req.params.familyId || '').trim();
  const msgId = String(req.body?.id || makeId('fmsg'));
  const type = String(req.body?.type || 'text').trim();
  const content = String(req.body?.content || req.body?.text || '').trim();
  const mediaUrl = req.body?.mediaUrl ? String(req.body.mediaUrl) : null;
  const mediaType = req.body?.mediaType ? String(req.body.mediaType) : null;
  const now = nowIso();
  db.prepare(
    `INSERT OR REPLACE INTO family_messages
     (id, family_id, sender_id, sender_name, sender_username, sender_avatar, type, content, media_url, media_type, reactions_json, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, '{}', ?, ?)`
  ).run(msgId, familyId, me.id, prof?.display_name || me.email, prof?.username || 'user', prof?.avatar_url || null, type, content, mediaUrl, mediaType, now, now);
  db.prepare(
    'UPDATE families SET last_message_id = ?, last_message_text = ?, last_message_sender_id = ?, last_message_sender_name = ?, last_message_at = ?, updated_at = ? WHERE id = ?'
  ).run(msgId, content.slice(0, 120), me.id, prof?.display_name || me.email, now, now, familyId);
  res.status(201).json({ ok: true, message: db.prepare('SELECT * FROM family_messages WHERE id = ?').get(msgId) });
});

androidFamilyCompatRouter.post('/family/:familyId/messages/:messageId/react', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const msgId = String(req.params.messageId || '').trim();
  const emoji = String(req.body?.emoji || '').trim();
  const row = db.prepare('SELECT reactions_json FROM family_messages WHERE id = ?').get(msgId) as { reactions_json?: string } | undefined;
  if (!row) {
    res.status(404).json({ ok: false, error: 'Message not found' });
    return;
  }
  const reactions = safeJsonParse<Record<string, string[]>>(row.reactions_json, {});
  const list = Array.isArray(reactions[emoji]) ? [...reactions[emoji]] : [];
  const idx = list.indexOf(me);
  if (idx >= 0) list.splice(idx, 1);
  else if (emoji) list.push(me);
  if (list.length > 0) reactions[emoji] = list;
  else delete reactions[emoji];
  db.prepare('UPDATE family_messages SET reactions_json = ?, updated_at = ? WHERE id = ?').run(JSON.stringify(reactions), nowIso(), msgId);
  res.json({ ok: true, reactions });
});

androidFamilyCompatRouter.post('/family/:familyId/messages/:messageId/pin', requireAuth, (req: AuthedRequest, res) => {
  const pin = req.body?.pin ? 1 : 0;
  db.prepare('UPDATE family_messages SET is_pinned = ?, updated_at = ? WHERE id = ?').run(pin, nowIso(), String(req.params.messageId));
  res.json({ ok: true, pinned: Boolean(pin) });
});

androidFamilyCompatRouter.delete('/family/:familyId/messages/:messageId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('UPDATE family_messages SET is_deleted = 1, deleted_by = ?, updated_at = ? WHERE id = ?').run(
    me,
    nowIso(),
    String(req.params.messageId)
  );
  res.json({ ok: true });
});

androidFamilyCompatRouter.post('/family/:familyId/messages/:messageId/read', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('UPDATE family_members SET last_read_at = ? WHERE family_id = ? AND user_id = ?').run(
    nowIso(),
    String(req.params.familyId),
    me
  );
  res.json({ ok: true });
});

androidFamilyCompatRouter.post('/family/:familyId/report', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId || '').trim();
  const category = String(req.body?.category || 'other').trim();
  const details = String(req.body?.details || req.body?.reason || '').trim();
  const now = nowIso();
  const id = makeId('urpt');
  db.prepare(
    `INSERT INTO user_reports (id, reporter_id, reported_user_id, category, details, source, conversation_id, status, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, 'family', ?, 'pending', ?, ?)`
  ).run(id, me, familyId, category, details, familyId, now, now);
  res.status(201).json({ ok: true, id });
});
