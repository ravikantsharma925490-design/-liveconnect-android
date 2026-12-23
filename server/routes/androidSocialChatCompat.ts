import { Router } from 'express';
import { db, generateId, getProfileById } from '../db';
import { createNotificationRecord, nowIso, requireAuth, type AuthedRequest } from '../middleware';

export const androidSocialChatCompatRouter = Router();

function makeId(prefix: string): string {
  return `${prefix}_${generateId()}`;
}

function safeJsonParse<T>(raw: string | null | undefined, fallback: T): T {
  if (!raw) return fallback;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

// ---------- SOCIAL COMPAT ----------

androidSocialChatCompatRouter.get('/users/:userId/profile', requireAuth, (req: AuthedRequest, res) => {
  const targetId = String(req.params.userId || '').trim();
  const me = req.authUser!.id;
  const profile = getProfileById(targetId);
  if (!profile) {
    res.status(404).json({ ok: false, error: 'User not found' });
    return;
  }
  const followers = (db.prepare('SELECT COUNT(*) AS c FROM follows WHERE following_id = ?').get(targetId) as { c: number }).c;
  const following = (db.prepare('SELECT COUNT(*) AS c FROM follows WHERE follower_id = ?').get(targetId) as { c: number }).c;
  const isFollowing = Boolean(db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(me, targetId));
  res.json({ ok: true, profile: { ...profile, followersCount: followers, followingCount: following, isFollowing } });
});

androidSocialChatCompatRouter.post('/follows/:targetId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.targetId || '').trim();
  if (!targetId || targetId === me) {
    res.status(400).json({ ok: false, error: 'Invalid target user' });
    return;
  }
  const target = getProfileById(targetId);
  if (!target) {
    res.status(404).json({ ok: false, error: 'User not found' });
    return;
  }
  const now = nowIso();
  if (target.is_private) {
    db.prepare(
      "INSERT OR REPLACE INTO follow_requests (requester_id, target_id, status, created_at) VALUES (?, ?, 'pending', ?)"
    ).run(me, targetId, now);
    createNotificationRecord({ userId: targetId, actorId: me, type: 'follow_request', title: 'Follow request', message: 'sent you a follow request', referenceId: me });
    res.json({ ok: true, status: 'requested' });
    return;
  }
  db.prepare('INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)').run(me, targetId, now);
  createNotificationRecord({ userId: targetId, actorId: me, type: 'follow', title: 'New follower', message: 'started following you', referenceId: me });
  res.json({ ok: true, status: 'following' });
});

androidSocialChatCompatRouter.delete('/follows/:targetId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.targetId || '').trim();
  db.prepare('DELETE FROM follows WHERE follower_id = ? AND following_id = ?').run(me, targetId);
  db.prepare('DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?').run(me, targetId);
  res.json({ ok: true, status: 'none' });
});

androidSocialChatCompatRouter.get('/follows/requests', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT fr.requester_id, fr.created_at, p.username, p.display_name, p.avatar_url, p.is_verified
       FROM follow_requests fr
       JOIN profiles p ON p.id = fr.requester_id
       WHERE fr.target_id = ? AND fr.status = 'pending'
       ORDER BY fr.created_at DESC`
    )
    .all(me);
  res.json({ ok: true, requests: rows });
});

androidSocialChatCompatRouter.post('/follows/requests/:requesterId/accept', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const requesterId = String(req.params.requesterId || '').trim();
  const now = nowIso();
  db.prepare("DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?").run(requesterId, me);
  db.prepare('INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)').run(requesterId, me, now);
  createNotificationRecord({ userId: requesterId, actorId: me, type: 'follow_accepted', title: 'Follow request accepted', message: 'accepted your follow request', referenceId: me });
  res.json({ ok: true, status: 'accepted' });
});

androidSocialChatCompatRouter.post('/follows/requests/:requesterId/decline', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const requesterId = String(req.params.requesterId || '').trim();
  db.prepare('DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?').run(requesterId, me);
  res.json({ ok: true, status: 'declined' });
});

androidSocialChatCompatRouter.delete('/follows/requests/:targetId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.targetId || '').trim();
  db.prepare('DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?').run(me, targetId);
  res.json({ ok: true, status: 'cancelled' });
});

androidSocialChatCompatRouter.get('/friends/suggestions', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT id, username, display_name, avatar_url, bio, country, is_verified, is_private, is_online
       FROM profiles
       WHERE id != ?
         AND COALESCE(find_friends_enabled, 1) = 1
         AND id NOT IN (SELECT following_id FROM follows WHERE follower_id = ?)
         AND id NOT IN (SELECT blocked_id FROM blocked_users WHERE blocker_id = ?)
         AND id NOT IN (SELECT target_id FROM dismissed_suggestions WHERE user_id = ?)
       ORDER BY updated_at DESC LIMIT 25`
    )
    .all(me, me, me, me);
  res.json({ ok: true, suggestions: rows });
});

androidSocialChatCompatRouter.post('/friends/suggestions/:targetId/dismiss', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.targetId || '').trim();
  db.prepare(
    'INSERT OR REPLACE INTO dismissed_suggestions (user_id, target_id, created_at) VALUES (?, ?, ?)'
  ).run(me, targetId, nowIso());
  res.json({ ok: true });
});

androidSocialChatCompatRouter.get('/verification-requests/status', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const row = db
    .prepare('SELECT * FROM verification_requests WHERE user_id = ? ORDER BY created_at DESC LIMIT 1')
    .get(me);
  res.json({ ok: true, request: row || null });
});

// ---------- CALLS, NOTIFICATIONS & PRESENCE COMPAT ----------

androidSocialChatCompatRouter.post('/calls/start', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const callId = String(req.body?.callId || makeId('call')).trim();
  const calleeId = String(req.body?.calleeId || '').trim();
  const callType = req.body?.callType === 'video' ? 'video' : 'audio';
  const roomName = String(req.body?.roomName || `room_${callId}`).trim();
  if (!calleeId || calleeId === me) {
    res.status(400).json({ ok: false, error: 'Valid calleeId is required' });
    return;
  }
  const now = nowIso();
  db.prepare(
    `INSERT OR REPLACE INTO calls (id, caller_id, callee_id, call_type, status, room_name, started_at, created_at, updated_at)
     VALUES (?, ?, ?, ?, 'ringing', ?, ?, ?, ?)`
  ).run(callId, me, calleeId, callType, roomName, now, now, now);
  createNotificationRecord({ userId: calleeId, actorId: me, type: 'call', title: `Incoming ${callType} call`, message: 'is calling you', referenceId: callId });
  res.status(201).json({ ok: true, call: db.prepare('SELECT * FROM calls WHERE id = ?').get(callId) });
});

androidSocialChatCompatRouter.patch('/calls/:callId/status', requireAuth, (req: AuthedRequest, res) => {
  const callId = String(req.params.callId || '').trim();
  const status = String(req.body?.status || '').trim();
  const now = nowIso();
  const answeredAt = status === 'accepted' || status === 'active' ? now : null;
  const endedAt = ['ended', 'declined', 'missed', 'cancelled'].includes(status) ? now : null;
  db.prepare(
    `UPDATE calls
     SET status = ?,
         answered_at = COALESCE(?, answered_at),
         ended_at = COALESCE(?, ended_at),
         updated_at = ?
     WHERE id = ?`
  ).run(status, answeredAt, endedAt, now, callId);
  res.json({ ok: true, status });
});

androidSocialChatCompatRouter.post('/calls/:callId/ice', requireAuth, (req: AuthedRequest, res) => {
  // ICE signaling is primarily synced via Firestore; acknowledge cleanly so REST mirror never 404s.
  res.json({ ok: true, callId: req.params.callId });
});

androidSocialChatCompatRouter.delete('/calls', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare('SELECT id FROM calls WHERE caller_id = ? OR callee_id = ?')
    .all(me, me) as Array<{ id: string }>;
  const now = nowIso();
  const stmt = db.prepare('INSERT OR REPLACE INTO deleted_calls (user_id, call_id, deleted_at) VALUES (?, ?, ?)');
  for (const r of rows) stmt.run(me, r.id, now);
  res.json({ ok: true, cleared: rows.length });
});

androidSocialChatCompatRouter.patch('/notifications/:notificationId/read', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?').run(String(req.params.notificationId), me);
  res.json({ ok: true });
});

androidSocialChatCompatRouter.patch('/notifications/settings', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const soundEnabled = req.body?.messageSounds === false ? 0 : 1;
  const callsEnabled = req.body?.callRingtones === false ? 0 : 1;
  const pushEnabled = req.body?.pushAlerts === false ? 0 : 1;
  db.prepare(
    `INSERT INTO notification_preferences (user_id, messages, calls, follows, families, announcements, sound_enabled, updated_at)
     VALUES (?, ?, ?, 1, 1, 1, ?, ?)
     ON CONFLICT(user_id) DO UPDATE SET
       messages = excluded.messages,
       calls = excluded.calls,
       sound_enabled = excluded.sound_enabled,
       updated_at = excluded.updated_at`
  ).run(me, pushEnabled, callsEnabled, soundEnabled, nowIso());
  res.json({ ok: true });
});

androidSocialChatCompatRouter.post('/presence/offline', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const now = nowIso();
  db.prepare('UPDATE profiles SET is_online = 0, last_seen = ?, updated_at = ? WHERE id = ?').run(now, now, me);
  res.json({ ok: true, isOnline: false, lastSeen: now });
});

// ---------- CONVERSATIONS COMPAT (/api/conversations/*) ----------

androidSocialChatCompatRouter.get('/conversations', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT c.*, cm.is_pinned, cm.muted_until, cm.is_muted_always, cm.theme_id, cm.cleared_at
       FROM conversations c
       JOIN conversation_members cm ON cm.conversation_id = c.id
       WHERE cm.user_id = ?
         AND c.id NOT IN (SELECT conversation_id FROM deleted_conversations WHERE user_id = ?)
       ORDER BY COALESCE(cm.is_pinned, 0) DESC, c.updated_at DESC`
    )
    .all(me, me);
  res.json({ ok: true, conversations: rows });
});

androidSocialChatCompatRouter.post('/conversations/direct', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetUserId = String(req.body?.targetUserId || '').trim();
  if (!targetUserId || targetUserId === me) {
    res.status(400).json({ ok: false, error: 'Valid targetUserId required' });
    return;
  }
  const existing = db
    .prepare(
      `SELECT c.id FROM conversations c
       JOIN conversation_members m1 ON m1.conversation_id = c.id AND m1.user_id = ?
       JOIN conversation_members m2 ON m2.conversation_id = c.id AND m2.user_id = ?
       WHERE c.type = 'direct' LIMIT 1`
    )
    .get(me, targetUserId) as { id: string } | undefined;

  if (existing) {
    db.prepare('DELETE FROM deleted_conversations WHERE user_id = ? AND conversation_id = ?').run(me, existing.id);
    res.json({ ok: true, conversation: db.prepare('SELECT * FROM conversations WHERE id = ?').get(existing.id) });
    return;
  }
  const convId = makeId('conv');
  const now = nowIso();
  db.prepare(
    "INSERT INTO conversations (id, type, owner_id, created_at, updated_at) VALUES (?, 'direct', ?, ?, ?)"
  ).run(convId, me, now, now);
  db.prepare("INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)").run(convId, me, now);
  db.prepare("INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)").run(convId, targetUserId, now);
  res.status(201).json({ ok: true, conversation: db.prepare('SELECT * FROM conversations WHERE id = ?').get(convId) });
});

androidSocialChatCompatRouter.post('/conversations/group', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const name = String(req.body?.name || 'New Group').trim().slice(0, 80);
  const memberIds = Array.isArray(req.body?.memberIds) ? req.body.memberIds.map(String).filter(Boolean) : [];
  const convId = makeId('conv');
  const now = nowIso();
  db.prepare(
    "INSERT INTO conversations (id, type, name, owner_id, created_at, updated_at) VALUES (?, 'group', ?, ?, ?, ?)"
  ).run(convId, name, me, now, now);
  db.prepare("INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'admin', ?)").run(convId, me, now);
  for (const uid of memberIds) {
    if (uid !== me) {
      db.prepare("INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)").run(convId, uid, now);
    }
  }
  res.status(201).json({ ok: true, conversation: db.prepare('SELECT * FROM conversations WHERE id = ?').get(convId) });
});

androidSocialChatCompatRouter.get('/conversations/:conversationId/messages', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  const member = db
    .prepare('SELECT cleared_at FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me) as { cleared_at?: string | null } | undefined;
  if (!member) {
    res.status(403).json({ ok: false, error: 'Not a member of this conversation' });
    return;
  }
  const rows = member.cleared_at
    ? db
        .prepare(
          `SELECT * FROM messages WHERE conversation_id = ? AND created_at > ?
           AND id NOT IN (SELECT message_id FROM deleted_messages)
           ORDER BY created_at ASC LIMIT 200`
        )
        .all(convId, member.cleared_at)
    : db
        .prepare(
          `SELECT * FROM messages WHERE conversation_id = ?
           AND id NOT IN (SELECT message_id FROM deleted_messages)
           ORDER BY created_at ASC LIMIT 200`
        )
        .all(convId);
  res.json({ ok: true, messages: rows });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/messages', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  const member = db
    .prepare('SELECT 1 FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me);
  if (!member) {
    res.status(403).json({ ok: false, error: 'Not a member' });
    return;
  }
  const msgId = String(req.body?.id || makeId('msg'));
  const content = String(req.body?.content || req.body?.text || '').trim();
  const replyTo = req.body?.replyToMessageId || req.body?.reply_to_message_id || null;
  const mediaType = req.body?.mediaType || req.body?.media_type || null;
  const now = nowIso();
  db.prepare(
    `INSERT OR REPLACE INTO messages
     (id, conversation_id, sender_id, content, reply_to_message_id, reactions_json, mentions_json, media_type, is_read, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, '[]', '[]', ?, 0, ?, ?)`
  ).run(msgId, convId, me, content, replyTo, mediaType, now, now);
  db.prepare('UPDATE conversations SET updated_at = ? WHERE id = ?').run(now, convId);
  res.status(201).json({ ok: true, message: db.prepare('SELECT * FROM messages WHERE id = ?').get(msgId) });
});

androidSocialChatCompatRouter.delete('/conversations/:conversationId/messages/:messageId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const msgId = String(req.params.messageId || '').trim();
  const scope = String(req.query.scope || 'me');
  const row = db.prepare('SELECT sender_id FROM messages WHERE id = ?').get(msgId) as { sender_id: string } | undefined;
  if (!row) {
    res.status(404).json({ ok: false, error: 'Message not found' });
    return;
  }
  if (scope === 'everyone' && row.sender_id === me) {
    db.prepare('DELETE FROM messages WHERE id = ?').run(msgId);
  } else {
    db.prepare('INSERT OR REPLACE INTO deleted_messages (message_id, deleted_at) VALUES (?, ?)').run(msgId, nowIso());
  }
  res.json({ ok: true });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/messages/:messageId/react', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const msgId = String(req.params.messageId || '').trim();
  const emoji = String(req.body?.emoji || '').trim();
  const row = db.prepare('SELECT reactions_json FROM messages WHERE id = ?').get(msgId) as { reactions_json?: string } | undefined;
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
  db.prepare('UPDATE messages SET reactions_json = ?, updated_at = ? WHERE id = ?').run(JSON.stringify(reactions), nowIso(), msgId);
  res.json({ ok: true, reactions });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/pin-message', requireAuth, (req: AuthedRequest, res) => {
  const convId = String(req.params.conversationId || '').trim();
  const messageId = req.body?.messageId ? String(req.body.messageId) : null;
  db.prepare('UPDATE conversations SET pinned_message_id = ?, updated_at = ? WHERE id = ?').run(messageId, nowIso(), convId);
  res.json({ ok: true, pinnedMessageId: messageId });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/pin', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  const pinned = req.body?.pinned ? 1 : 0;
  db.prepare('UPDATE conversation_members SET is_pinned = ?, pinned_at = ? WHERE conversation_id = ? AND user_id = ?').run(
    pinned,
    pinned ? nowIso() : null,
    convId,
    me
  );
  res.json({ ok: true, pinned: Boolean(pinned) });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/mute', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  const seconds = req.body?.seconds;
  if (seconds === -1) {
    db.prepare('UPDATE conversation_members SET is_muted_always = 1, muted_until = NULL WHERE conversation_id = ? AND user_id = ?').run(convId, me);
  } else if (Number(seconds) > 0) {
    const until = new Date(Date.now() + Number(seconds) * 1000).toISOString();
    db.prepare('UPDATE conversation_members SET is_muted_always = 0, muted_until = ? WHERE conversation_id = ? AND user_id = ?').run(until, convId, me);
  } else {
    db.prepare('UPDATE conversation_members SET is_muted_always = 0, muted_until = NULL WHERE conversation_id = ? AND user_id = ?').run(convId, me);
  }
  res.json({ ok: true });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/read', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  db.prepare('UPDATE messages SET is_read = 1 WHERE conversation_id = ? AND sender_id != ?').run(convId, me);
  res.json({ ok: true });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/typing', requireAuth, (_req, res) => {
  res.json({ ok: true });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/clear', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  db.prepare('UPDATE conversation_members SET cleared_at = ? WHERE conversation_id = ? AND user_id = ?').run(nowIso(), convId, me);
  res.json({ ok: true });
});

androidSocialChatCompatRouter.delete('/conversations/:conversationId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  db.prepare('INSERT OR REPLACE INTO deleted_conversations (user_id, conversation_id, deleted_at) VALUES (?, ?, ?)').run(me, convId, nowIso());
  res.json({ ok: true });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/disappearing', requireAuth, (req: AuthedRequest, res) => {
  const convId = String(req.params.conversationId || '').trim();
  const seconds = Math.max(0, Number(req.body?.seconds || 0));
  db.prepare('UPDATE conversations SET disappearing_seconds = ?, updated_at = ? WHERE id = ?').run(seconds, nowIso(), convId);
  res.json({ ok: true, disappearingSeconds: seconds });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/theme', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.conversationId || '').trim();
  const themeId = String(req.body?.themeId || 'default').trim().slice(0, 40);
  db.prepare('UPDATE conversation_members SET theme_id = ? WHERE conversation_id = ? AND user_id = ?').run(themeId, convId, me);
  res.json({ ok: true, themeId });
});

androidSocialChatCompatRouter.post('/conversations/:conversationId/group', requireAuth, (req: AuthedRequest, res) => {
  const convId = String(req.params.conversationId || '').trim();
  const name = req.body?.name ? String(req.body.name).trim().slice(0, 80) : null;
  const desc = req.body?.description ? String(req.body.description).trim().slice(0, 300) : null;
  if (name) db.prepare('UPDATE conversations SET name = ?, updated_at = ? WHERE id = ?').run(name, nowIso(), convId);
  if (desc !== null) db.prepare('UPDATE conversations SET description = ?, updated_at = ? WHERE id = ?').run(desc, nowIso(), convId);
  res.json({ ok: true, conversation: db.prepare('SELECT * FROM conversations WHERE id = ?').get(convId) });
});
