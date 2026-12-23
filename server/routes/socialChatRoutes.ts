import { Router } from 'express';
import {
  db,
  findMatchedBannedWords,
  formatProfile,
  generateId,
  getProfileById,
  getProfileByUsername,
  updateProfileBubbleStyle,
  upsertProfile,
  type DbProfileRow
} from '../db';
import {
  cleanUsername,
  createNotificationRecord,
  nowIso,
  requireAuth,
  type AuthedRequest
} from '../middleware';
import {
  deleteBlockMirror,
  deleteFollowMirror,
  deleteFollowRequestMirror,
  extractCallerFirebaseToken,
  mirrorBlock,
  mirrorFollow,
  mirrorFollowRequest
} from '../firestoreBridge';

export const socialChatRouter = Router();

function areMutuallyFollowing(a: string, b: string): boolean {
  if (a === b) return true;
  const f1 = db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(a, b);
  const f2 = db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(b, a);
  return Boolean(f1 && f2);
}

function isBlockedBetween(a: string, b: string): boolean {
  const row = db
    .prepare(
      'SELECT 1 FROM blocked_users WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?) LIMIT 1'
    )
    .get(a, b, b, a);
  return Boolean(row);
}

// ---------- PROFILES & SOCIAL ----------

socialChatRouter.get('/profiles/me', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const row = db.prepare('SELECT * FROM profiles WHERE id = ?').get(me) as DbProfileRow | undefined;
  const followersCount = Number(
    (db.prepare('SELECT COUNT(*) as cnt FROM follows WHERE following_id = ?').get(me) as { cnt: number })?.cnt || 0
  );
  const followingCount = Number(
    (db.prepare('SELECT COUNT(*) as cnt FROM follows WHERE follower_id = ?').get(me) as { cnt: number })?.cnt || 0
  );
  res.json({
    ok: true,
    profile: row ? { ...formatProfile(row), findFriendsEnabled: Boolean(row.find_friends_enabled), useMyLocation: Boolean(row.use_my_location), city: row.city || null } : null,
    followersCount,
    followingCount
  });
});

socialChatRouter.patch('/profiles/me', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const current = db.prepare('SELECT * FROM profiles WHERE id = ?').get(me) as DbProfileRow | undefined;
  if (!current) {
    res.status(404).json({ error: 'Profile not found' });
    return;
  }

  const nextUsername = req.body?.username ? cleanUsername(String(req.body.username)) : current.username;
  if (nextUsername.length < 3) {
    res.status(400).json({ error: 'Username must be at least 3 characters' });
    return;
  }
  if (nextUsername !== current.username) {
    const taken = getProfileByUsername(nextUsername);
    if (taken && taken.id !== me) {
      res.status(409).json({ error: 'That @username is already taken' });
      return;
    }
  }

  if (req.body?.bubbleStyle) {
    try {
      updateProfileBubbleStyle(me, String(req.body.bubbleStyle));
    } catch {
      res.status(400).json({ error: 'Invalid chat bubble style id' });
      return;
    }
  }

  const updated = upsertProfile({
    id: me,
    username: nextUsername,
    display_name: req.body?.displayName !== undefined ? String(req.body.displayName).trim().slice(0, 80) : current.display_name,
    bio: req.body?.bio !== undefined ? String(req.body.bio).trim().slice(0, 300) : current.bio,
    country: req.body?.country !== undefined ? String(req.body.country).trim().slice(0, 64) : current.country,
    gender: req.body?.gender !== undefined ? String(req.body.gender).trim().slice(0, 32) : current.gender,
    avatar_url: req.body?.avatarUrl !== undefined ? (req.body.avatarUrl ? String(req.body.avatarUrl) : null) : current.avatar_url,
    is_private: req.body?.isPrivate !== undefined ? Boolean(req.body.isPrivate) : Boolean(current.is_private),
    find_friends_enabled:
      req.body?.findFriendsEnabled !== undefined ? Boolean(req.body.findFriendsEnabled) : Boolean(current.find_friends_enabled),
    use_my_location: req.body?.useMyLocation !== undefined ? Boolean(req.body.useMyLocation) : Boolean(current.use_my_location),
    city: req.body?.city !== undefined ? String(req.body.city).trim().slice(0, 64) : current.city,
    bubble_style: req.body?.bubbleStyle ? String(req.body.bubbleStyle) : current.bubble_style
  });

  res.json({ ok: true, profile: updated });
});

socialChatRouter.post('/presence/heartbeat', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const isOnline = req.body?.isOnline !== false ? 1 : 0;
  const now = nowIso();
  db.prepare('UPDATE profiles SET is_online = ?, last_seen = ?, updated_at = ? WHERE id = ?').run(
    isOnline,
    now,
    now,
    me
  );
  res.json({ ok: true, isOnline: Boolean(isOnline), lastSeen: now });
});

socialChatRouter.get('/users/search', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const q = String(req.query.q || '').trim().toLowerCase();
  const rows = q
    ? (db
        .prepare(
          `SELECT * FROM profiles WHERE id != ? AND (LOWER(username) LIKE ? OR LOWER(display_name) LIKE ?) ORDER BY is_online DESC, display_name ASC LIMIT 30`
        )
        .all(me, `%${q}%`, `%${q}%`) as unknown as DbProfileRow[])
    : (db
        .prepare('SELECT * FROM profiles WHERE id != ? ORDER BY is_online DESC, updated_at DESC LIMIT 25')
        .all(me) as unknown as DbProfileRow[]);

  const items = rows
    .filter((r) => !isBlockedBetween(me, r.id))
    .map((r) => {
      const formatted = formatProfile(r)!;
      const isFollowing = Boolean(
        db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(me, r.id)
      );
      const followsYou = Boolean(
        db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(r.id, me)
      );
      const reqPending = Boolean(
        db
          .prepare("SELECT 1 FROM follow_requests WHERE requester_id = ? AND target_id = ? AND status = 'pending'")
          .get(me, r.id)
      );
      return { ...formatted, isFollowing, followsYou, isMutual: isFollowing && followsYou, requestPending: reqPending };
    });

  res.json({ ok: true, users: items });
});

socialChatRouter.get('/users/suggestions', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT * FROM profiles
       WHERE id != ?
         AND find_friends_enabled = 1
         AND id NOT IN (SELECT following_id FROM follows WHERE follower_id = ?)
         AND id NOT IN (SELECT target_id FROM dismissed_suggestions WHERE user_id = ?)
       ORDER BY is_online DESC, updated_at DESC LIMIT 20`
    )
    .all(me, me, me) as unknown as DbProfileRow[];

  const users = rows
    .filter((r) => !isBlockedBetween(me, r.id))
    .map((r) => {
      const followsYou = Boolean(
        db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(r.id, me)
      );
      const reqPending = Boolean(
        db
          .prepare("SELECT 1 FROM follow_requests WHERE requester_id = ? AND target_id = ? AND status = 'pending'")
          .get(me, r.id)
      );
      return { ...formatProfile(r)!, isFollowing: false, followsYou, isMutual: false, requestPending: reqPending };
    });

  res.json({ ok: true, users });
});

socialChatRouter.get('/users/:id', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.id);
  const profile = getProfileById(targetId);
  if (!profile) {
    res.status(404).json({ error: 'User not found' });
    return;
  }
  const followersCount = Number(
    (db.prepare('SELECT COUNT(*) as cnt FROM follows WHERE following_id = ?').get(targetId) as { cnt: number })?.cnt || 0
  );
  const followingCount = Number(
    (db.prepare('SELECT COUNT(*) as cnt FROM follows WHERE follower_id = ?').get(targetId) as { cnt: number })?.cnt || 0
  );
  const isFollowing = Boolean(
    db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(me, targetId)
  );
  const followsYou = Boolean(
    db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(targetId, me)
  );
  const requestPending = Boolean(
    db
      .prepare("SELECT 1 FROM follow_requests WHERE requester_id = ? AND target_id = ? AND status = 'pending'")
      .get(me, targetId)
  );
  const blockedByMe = Boolean(
    db.prepare('SELECT 1 FROM blocked_users WHERE blocker_id = ? AND blocked_id = ?').get(me, targetId)
  );
  res.json({
    ok: true,
    profile: { ...profile, followersCount, followingCount, isFollowing, followsYou, isMutual: isFollowing && followsYou, requestPending, blockedByMe }
  });
});

socialChatRouter.post('/users/:id/follow', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.id);
  if (me === targetId) {
    res.status(400).json({ error: 'Cannot follow yourself' });
    return;
  }
  const target = getProfileById(targetId);
  if (!target) {
    res.status(404).json({ error: 'User not found' });
    return;
  }
  if (isBlockedBetween(me, targetId)) {
    res.status(403).json({ error: 'Cannot follow a blocked user' });
    return;
  }

  const myProfile = getProfileById(me);
  const now = nowIso();
  if (target.is_private) {
    db.prepare(
      `INSERT OR REPLACE INTO follow_requests (requester_id, target_id, status, created_at) VALUES (?, ?, 'pending', ?)`
    ).run(me, targetId, now);
    mirrorFollowRequest(me, targetId, now, extractCallerFirebaseToken(req));
    createNotificationRecord({
      userId: targetId,
      actorId: me,
      type: 'follow_request',
      title: 'New Follow Request',
      message: `${myProfile?.display_name || 'Someone'} requested to follow you.`,
      referenceId: me
    });
    res.json({ ok: true, status: 'requested' });
    return;
  }

  db.prepare('INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)').run(
    me,
    targetId,
    now
  );
  mirrorFollow(me, targetId, now, extractCallerFirebaseToken(req));
  const mutual = areMutuallyFollowing(me, targetId);
  createNotificationRecord({
    userId: targetId,
    actorId: me,
    type: mutual ? 'follow_back' : 'follow',
    title: mutual ? 'Mutual Follow' : 'New Follower',
    message: mutual
      ? `${myProfile?.display_name || 'Someone'} followed you back. You can now chat & call!`
      : `${myProfile?.display_name || 'Someone'} started following you.`,
    referenceId: me
  });
  res.json({ ok: true, status: 'following', isMutual: mutual });
});

socialChatRouter.delete('/users/:id/follow', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.id);
  db.prepare('DELETE FROM follows WHERE follower_id = ? AND following_id = ?').run(me, targetId);
  db.prepare('DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?').run(me, targetId);
  const fbTok = extractCallerFirebaseToken(req);
  deleteFollowMirror(me, targetId, fbTok);
  deleteFollowRequestMirror(me, targetId, fbTok);
  res.json({ ok: true, status: 'none' });
});

socialChatRouter.get('/follow-requests', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT fr.*, p.display_name, p.username, p.avatar_url, p.is_verified
       FROM follow_requests fr
       JOIN profiles p ON p.id = fr.requester_id
       WHERE fr.target_id = ? AND fr.status = 'pending'
       ORDER BY fr.created_at DESC`
    )
    .all(me) as Array<Record<string, unknown>>;
  res.json({ ok: true, requests: rows });
});

socialChatRouter.post('/follow-requests/:requesterId/accept', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const requesterId = String(req.params.requesterId);
  const now = nowIso();
  db.prepare('DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?').run(requesterId, me);
  db.prepare('INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)').run(
    requesterId,
    me,
    now
  );
  const fbTok = extractCallerFirebaseToken(req);
  deleteFollowRequestMirror(requesterId, me, fbTok);
  mirrorFollow(requesterId, me, now, fbTok);
  const meProf = getProfileById(me);
  createNotificationRecord({
    userId: requesterId,
    actorId: me,
    type: 'follow_request_accepted',
    title: 'Follow Request Accepted',
    message: `${meProf?.display_name || 'Someone'} accepted your follow request.`,
    referenceId: me
  });
  res.json({ ok: true });
});

socialChatRouter.post('/follow-requests/:requesterId/reject', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const requesterId = String(req.params.requesterId);
  db.prepare('DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?').run(requesterId, me);
  deleteFollowRequestMirror(requesterId, me, extractCallerFirebaseToken(req));
  res.json({ ok: true });
});

socialChatRouter.get('/blocks', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT p.id, p.username, p.display_name, p.avatar_url, bu.created_at as blocked_at
       FROM blocked_users bu JOIN profiles p ON p.id = bu.blocked_id
       WHERE bu.blocker_id = ? ORDER BY bu.created_at DESC`
    )
    .all(me);
  res.json({ ok: true, blockedUsers: rows });
});

socialChatRouter.post('/blocks/:targetId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.targetId);
  if (me === targetId) {
    res.status(400).json({ error: 'Cannot block yourself' });
    return;
  }
  const now = nowIso();
  db.prepare('INSERT OR IGNORE INTO blocked_users (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)').run(
    me,
    targetId,
    now
  );
  db.prepare('DELETE FROM follows WHERE (follower_id = ? AND following_id = ?) OR (follower_id = ? AND following_id = ?)').run(
    me,
    targetId,
    targetId,
    me
  );
  db.prepare(
    'DELETE FROM follow_requests WHERE (requester_id = ? AND target_id = ?) OR (requester_id = ? AND target_id = ?)'
  ).run(me, targetId, targetId, me);
  const fbTok = extractCallerFirebaseToken(req);
  mirrorBlock(me, targetId, now, fbTok);
  deleteFollowMirror(me, targetId, fbTok);
  deleteFollowMirror(targetId, me, fbTok);
  deleteFollowRequestMirror(me, targetId, fbTok);
  deleteFollowRequestMirror(targetId, me, fbTok);
  res.json({ ok: true });
});

socialChatRouter.delete('/blocks/:targetId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.targetId);
  db.prepare('DELETE FROM blocked_users WHERE blocker_id = ? AND blocked_id = ?').run(me, targetId);
  deleteBlockMirror(me, targetId, extractCallerFirebaseToken(req));
  res.json({ ok: true });
});

// ---------- CONVERSATIONS & MESSAGES ----------

socialChatRouter.get('/chats', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const rows = db
    .prepare(
      `SELECT c.*, cm.role as my_role
       FROM conversations c
       JOIN conversation_members cm ON cm.conversation_id = c.id AND cm.user_id = ?
       WHERE c.id NOT IN (SELECT conversation_id FROM deleted_conversations WHERE user_id = ?)
       ORDER BY c.updated_at DESC`
    )
    .all(me, me) as Array<Record<string, any>>;

  const chats = rows.map((c) => {
    const members = db
      .prepare(
        `SELECT p.id, p.username, p.display_name, p.avatar_url, p.is_online, p.last_seen, p.is_verified, cm.role
         FROM conversation_members cm
         JOIN profiles p ON p.id = cm.user_id
         WHERE cm.conversation_id = ?`
      )
      .all(c.id) as Array<Record<string, any>>;
    const other = c.type === 'direct' ? members.find((m) => m.id !== me) || null : null;
    const lastMsg = db
      .prepare(
        `SELECT m.* FROM messages m
         WHERE m.conversation_id = ? AND m.id NOT IN (SELECT message_id FROM deleted_messages)
         ORDER BY m.created_at DESC LIMIT 1`
      )
      .get(c.id) as Record<string, any> | undefined;
    const unreadRow = db
      .prepare(
        `SELECT COUNT(*) as cnt FROM messages m
         WHERE m.conversation_id = ? AND m.sender_id != ?
           AND m.id NOT IN (SELECT message_id FROM deleted_messages)
           AND m.id NOT IN (SELECT message_id FROM message_reads WHERE user_id = ?)`
      )
      .get(c.id, me, me) as { cnt: number };

    const themeRow = db
      .prepare("SELECT value FROM app_settings WHERE key = ? LIMIT 1")
      .get(`chat_theme:${c.id}`) as { value: string } | undefined;

    return {
      id: c.id,
      type: c.type,
      name: c.name || other?.display_name || 'Conversation',
      avatarUrl: c.avatar_url || other?.avatar_url || null,
      otherMember: other,
      members,
      disappearingSeconds: Number(c.disappearing_seconds || 0),
      pinnedMessageId: c.pinned_message_id || null,
      themeId: themeRow?.value || c.theme_id || 'default',
      unreadCount: Number(unreadRow?.cnt || 0),
      lastMessage: lastMsg
        ? {
            id: lastMsg.id,
            content: lastMsg.content,
            senderId: lastMsg.sender_id,
            createdAt: lastMsg.created_at
          }
        : null,
      updatedAt: c.updated_at
    };
  });

  res.json({ ok: true, chats });
});

socialChatRouter.post('/chats/direct', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.body?.targetUserId || '').trim();
  if (!targetId || targetId === me) {
    res.status(400).json({ error: 'Valid target user is required' });
    return;
  }
  if (isBlockedBetween(me, targetId)) {
    res.status(403).json({ error: 'Messaging is unavailable with a blocked user' });
    return;
  }
  if (!areMutuallyFollowing(me, targetId)) {
    res.status(403).json({ error: 'Mutual follow is required before starting a direct chat' });
    return;
  }

  const existing = db
    .prepare(
      `SELECT c.id FROM conversations c
       JOIN conversation_members m1 ON m1.conversation_id = c.id AND m1.user_id = ?
       JOIN conversation_members m2 ON m2.conversation_id = c.id AND m2.user_id = ?
       WHERE c.type = 'direct' LIMIT 1`
    )
    .get(me, targetId) as { id: string } | undefined;

  if (existing) {
    db.prepare('DELETE FROM deleted_conversations WHERE user_id = ? AND conversation_id = ?').run(me, existing.id);
    res.json({ ok: true, conversationId: existing.id });
    return;
  }

  const convId = `conv_${generateId().replace(/-/g, '').slice(0, 16)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO conversations (id, type, owner_id, created_at, updated_at) VALUES (?, 'direct', ?, ?, ?)`
  ).run(convId, me, now, now);
  db.prepare(`INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'admin', ?)`).run(
    convId,
    me,
    now
  );
  db.prepare(`INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)`).run(
    convId,
    targetId,
    now
  );

  res.status(201).json({ ok: true, conversationId: convId });
});

socialChatRouter.get('/chats/:convId/messages', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const member = db
    .prepare('SELECT cleared_at FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me) as { cleared_at?: string | null } | undefined;
  if (!member) {
    res.status(403).json({ error: 'Not a member of this conversation' });
    return;
  }

  const now = nowIso();
  const clearedAt = member.cleared_at || '';
  const rows = db
    .prepare(
      `SELECT m.*, p.display_name as sender_display_name, p.username as sender_username, p.avatar_url as sender_avatar_url, p.bubble_style as sender_bubble_style
       FROM messages m
       JOIN profiles p ON p.id = m.sender_id
       WHERE m.conversation_id = ?
         AND m.id NOT IN (SELECT message_id FROM deleted_messages)
         AND (? = '' OR m.created_at > ?)
         AND (m.expires_at IS NULL OR m.expires_at > ?)
       ORDER BY m.created_at ASC LIMIT 200`
    )
    .all(convId, clearedAt, clearedAt, now) as Array<Record<string, any>>;

  const messages = rows.map((r) => {
    let reactions: Record<string, string[]> = {};
    let mentions: string[] = [];
    try {
      reactions = r.reactions_json ? JSON.parse(r.reactions_json) : {};
    } catch {}
    try {
      mentions = r.mentions_json ? JSON.parse(r.mentions_json) : [];
    } catch {}
    return {
      id: r.id,
      conversationId: r.conversation_id,
      senderId: r.sender_id,
      senderDisplayName: r.sender_display_name,
      senderUsername: r.sender_username,
      senderAvatarUrl: r.sender_avatar_url,
      senderBubbleStyle: r.bubble_style || r.sender_bubble_style || 'default',
      content: r.content,
      replyToMessageId: r.reply_to_message_id || null,
      reactions,
      mentions,
      mediaUrl: r.b2_file_id || null,
      mediaType: r.media_type || null,
      expiresAt: r.expires_at || null,
      createdAt: r.created_at
    };
  });

  res.json({ ok: true, messages });
});

socialChatRouter.post('/chats/:convId/messages', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const content = String(req.body?.content || '').trim();
  const mediaUrl = req.body?.mediaUrl ? String(req.body.mediaUrl).trim() : null;
  const mediaType = req.body?.mediaType ? String(req.body.mediaType).trim() : null;
  const mentions = Array.isArray(req.body?.mentions) ? req.body.mentions.map(String) : [];
  const replyToMessageId = req.body?.replyToMessageId ? String(req.body.replyToMessageId) : null;

  if (!content && !mediaUrl) {
    res.status(400).json({ error: 'Message content or attachment cannot be empty' });
    return;
  }
  const member = db
    .prepare('SELECT 1 FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me);
  if (!member) {
    res.status(403).json({ error: 'Not a member of this conversation' });
    return;
  }

  if (content) {
    const matched = findMatchedBannedWords(content);
    if (matched.some((w) => w.action === 'block')) {
      res.status(400).json({ error: 'Message violates community guidelines and could not be sent.' });
      return;
    }
  }

  const conv = db
    .prepare('SELECT disappearing_seconds FROM conversations WHERE id = ?')
    .get(convId) as { disappearing_seconds?: number } | undefined;
  const disSec = Number(conv?.disappearing_seconds || 0);
  const expiresAt = disSec > 0 ? new Date(Date.now() + disSec * 1000).toISOString() : null;

  const msgId = `msg_${generateId().replace(/-/g, '').slice(0, 16)}`;
  const now = nowIso();
  const meProf = getProfileById(me);
  const finalContent = content || (mediaType === 'audio' ? 'Voice note' : mediaType === 'video' ? 'Video attachment' : 'Photo');

  db.prepare(
    `INSERT INTO messages (id, conversation_id, sender_id, content, reply_to_message_id, reactions_json, mentions_json, media_type, b2_file_id, expires_at, bubble_style, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, '{}', ?, ?, ?, ?, ?, ?, ?)`
  ).run(
    msgId,
    convId,
    me,
    finalContent,
    replyToMessageId,
    JSON.stringify(mentions),
    mediaType,
    mediaUrl,
    expiresAt,
    meProf?.bubble_style || 'default',
    now,
    now
  );
  db.prepare('UPDATE conversations SET updated_at = ? WHERE id = ?').run(now, convId);

  const others = db
    .prepare('SELECT user_id FROM conversation_members WHERE conversation_id = ? AND user_id != ?')
    .all(convId, me) as Array<{ user_id: string }>;
  for (const o of others) {
    createNotificationRecord({
      userId: o.user_id,
      actorId: me,
      type: 'message',
      title: `New message from ${meProf?.display_name || 'Friend'}`,
      message: finalContent.slice(0, 120),
      referenceId: convId
    });
  }

  res.status(201).json({
    ok: true,
    message: {
      id: msgId,
      conversationId: convId,
      senderId: me,
      senderDisplayName: meProf?.display_name || 'You',
      senderUsername: meProf?.username || '',
      senderAvatarUrl: meProf?.avatar_url || null,
      senderBubbleStyle: meProf?.bubble_style || 'default',
      content: finalContent,
      replyToMessageId,
      reactions: {},
      mentions,
      mediaUrl,
      mediaType,
      expiresAt,
      createdAt: now
    }
  });
});

socialChatRouter.post('/chats/:convId/read', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const now = nowIso();
  const unread = db
    .prepare('SELECT id FROM messages WHERE conversation_id = ? AND sender_id != ?')
    .all(convId, me) as Array<{ id: string }>;
  const stmt = db.prepare('INSERT OR IGNORE INTO message_reads (message_id, user_id, read_at) VALUES (?, ?, ?)');
  for (const m of unread) {
    stmt.run(m.id, me, now);
  }
  res.json({ ok: true });
});

socialChatRouter.patch('/chats/:convId/theme', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const themeId = String(req.body?.themeId || 'default');
  const member = db
    .prepare('SELECT 1 FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me);
  if (!member) {
    res.status(403).json({ error: 'Not authorized' });
    return;
  }
  db.prepare('INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)').run(
    `chat_theme:${convId}`,
    themeId,
    me,
    nowIso()
  );
  res.json({ ok: true, themeId });
});

socialChatRouter.post('/chats/:convId/messages/:msgId/react', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const msgId = String(req.params.msgId);
  const emoji = String(req.body?.emoji || '❤️').slice(0, 8);
  const row = db.prepare('SELECT reactions_json FROM messages WHERE id = ?').get(msgId) as
    | { reactions_json: string | null }
    | undefined;
  if (!row) {
    res.status(404).json({ error: 'Message not found' });
    return;
  }
  let reactions: Record<string, string[]> = {};
  try {
    reactions = row.reactions_json ? JSON.parse(row.reactions_json) : {};
  } catch {}
  const list = Array.isArray(reactions[emoji]) ? reactions[emoji] : [];
  if (list.includes(me)) {
    reactions[emoji] = list.filter((id) => id !== me);
    if (reactions[emoji].length === 0) delete reactions[emoji];
  } else {
    reactions[emoji] = [...list, me];
  }
  db.prepare('UPDATE messages SET reactions_json = ?, updated_at = ? WHERE id = ?').run(
    JSON.stringify(reactions),
    nowIso(),
    msgId
  );
  res.json({ ok: true, reactions });
});

socialChatRouter.delete('/chats/:convId/messages/:msgId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const msgId = String(req.params.msgId);
  const row = db.prepare('SELECT sender_id FROM messages WHERE id = ?').get(msgId) as { sender_id: string } | undefined;
  if (!row || row.sender_id !== me) {
    res.status(403).json({ error: 'Only the sender can delete this message' });
    return;
  }
  db.prepare('INSERT OR IGNORE INTO deleted_messages (message_id, deleted_at) VALUES (?, ?)').run(msgId, nowIso());
  res.json({ ok: true });
});

// ---------- OFFICIAL CHAT ----------

socialChatRouter.get('/official-chat', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const state = db
    .prepare('SELECT cleared_at, last_read_at FROM official_chat_user_state WHERE user_id = ?')
    .get(me) as { cleared_at: string | null; last_read_at: string | null } | undefined;

  const clearedAt = state?.cleared_at || '';
  const rows = db
    .prepare(
      `SELECT * FROM official_messages
       WHERE is_deleted = 0
         AND (? = '' OR created_at > ?)
         AND id NOT IN (SELECT message_id FROM official_chat_user_deleted WHERE user_id = ?)
       ORDER BY created_at ASC LIMIT 200`
    )
    .all(clearedAt, clearedAt, me) as Array<Record<string, any>>;

  const lastReadAt = state?.last_read_at || '';
  const unreadCount = rows.filter((m) => !lastReadAt || String(m.created_at) > lastReadAt).length;

  res.json({ ok: true, messages: rows, unreadCount, lastReadAt });
});

socialChatRouter.post('/official-chat/read', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const now = nowIso();
  const prev = db
    .prepare('SELECT cleared_at FROM official_chat_user_state WHERE user_id = ?')
    .get(me) as { cleared_at: string | null } | undefined;
  db.prepare(
    `INSERT OR REPLACE INTO official_chat_user_state (user_id, cleared_at, last_read_at, updated_at)
     VALUES (?, ?, ?, ?)`
  ).run(me, prev?.cleared_at || null, now, now);
  res.json({ ok: true, lastReadAt: now });
});

socialChatRouter.post('/official-chat/:msgId/hide', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('INSERT OR IGNORE INTO official_chat_user_deleted (user_id, message_id, deleted_at) VALUES (?, ?, ?)').run(
    me,
    String(req.params.msgId),
    nowIso()
  );
  res.json({ ok: true });
});

socialChatRouter.post('/official-chat/clear', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const now = nowIso();
  db.prepare(
    `INSERT OR REPLACE INTO official_chat_user_state (user_id, cleared_at, last_read_at, updated_at)
     VALUES (?, ?, ?, ?)`
  ).run(me, now, now, now);
  res.json({ ok: true, clearedAt: now });
});
