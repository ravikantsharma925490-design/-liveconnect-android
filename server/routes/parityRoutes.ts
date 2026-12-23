import { Router } from 'express';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import {
  db,
  findMatchedBannedWords,
  formatProfile,
  generateId,
  getProfileById,
  getProfileByUsername,
  UPLOADS_DIR,
  upsertProfile,
  type DbProfileRow
} from '../db';
import {
  deleteFromB2,
  deleteFromCloudinary,
  isB2Configured,
  isCloudinaryConfigured,
  MEDIA_CATEGORY_LIMITS,
  normalizeMediaCategory,
  signCloudinaryUpload,
  uploadBufferToB2,
  uploadBufferToCloudinary,
  validateMimeForCategory
} from '../mediaStorage';
import { buildUserBundle, cleanUsername, createNotificationRecord, nowIso, requireAuth, type AuthedRequest } from '../middleware';

export const parityRouter = Router();

// Lightweight signaling table for 1-to-1 WebRTC calls
db.exec(`
  CREATE TABLE IF NOT EXISTS call_signals (
    id TEXT PRIMARY KEY,
    call_id TEXT NOT NULL,
    sender_id TEXT NOT NULL,
    signal_type TEXT NOT NULL,
    payload_json TEXT NOT NULL,
    created_at TEXT NOT NULL
  );
  CREATE INDEX IF NOT EXISTS idx_call_signals_call ON call_signals(call_id, created_at);
`);

function hashPhone(phone: string): string {
  const secret = process.env.PHONE_HASH_SECRET || 'liveconnect-phone-salt-v1';
  return crypto.createHmac('sha256', secret).update(phone.replace(/\s+/g, '').trim()).digest('hex');
}

// ---------- ONBOARDING COMPLETION ----------

parityRouter.post('/auth/onboarding/complete', requireAuth, (req: AuthedRequest, res) => {
  const user = req.authUser!;
  const displayName = String(req.body?.displayName || '').trim().slice(0, 80);
  const username = cleanUsername(String(req.body?.username || ''));
  const bio = String(req.body?.bio || '').trim().slice(0, 300);
  const country = String(req.body?.country || 'India').trim().slice(0, 64);
  const gender = String(req.body?.gender || 'Prefer not to say').trim().slice(0, 32);
  const avatarUrl = req.body?.avatarUrl ? String(req.body.avatarUrl).trim() : null;
  const cloudinaryPublicId = req.body?.cloudinaryPublicId ? String(req.body.cloudinaryPublicId).trim() : undefined;
  const age = Number(req.body?.age || 0);
  const phoneNumber = String(req.body?.phoneNumber || '').replace(/\s+/g, '').trim();

  if (!displayName || username.length < 3 || !Number.isFinite(age) || age < 18 || age > 120 || phoneNumber.length < 7) {
    res.status(400).json({ error: 'Display name, @username, valid private phone (7-15 digits), and age 18+ are required' });
    return;
  }

  const matched = findMatchedBannedWords(`${displayName} ${username} ${bio}`).filter((m) => m.action === 'block');
  if (matched.length > 0) {
    res.status(400).json({ error: 'Your profile contains restricted wording. Please update it before saving.' });
    return;
  }

  const taken = getProfileByUsername(username);
  if (taken && taken.id !== user.id) {
    res.status(409).json({ error: 'That @username is already taken' });
    return;
  }

  const phoneHash = hashPhone(phoneNumber);
  const phoneConflict = db
    .prepare('SELECT id FROM profiles WHERE (phone_number = ? OR phone_hash = ?) AND id != ? LIMIT 1')
    .get(phoneNumber, phoneHash, user.id) as { id: string } | undefined;
  if (phoneConflict) {
    res.status(409).json({ error: 'This phone number is already associated with another account' });
    return;
  }

  let meta: Record<string, any> = {};
  try {
    meta = user.user_metadata ? JSON.parse(user.user_metadata) : {};
  } catch {}
  meta.age_confirmed = true;
  meta.onboarding_completed = true;

  db.prepare('UPDATE users SET phone = ?, user_metadata = ?, updated_at = ? WHERE id = ?').run(
    phoneNumber,
    JSON.stringify(meta),
    nowIso(),
    user.id
  );

  upsertProfile({
    id: user.id,
    username,
    display_name: displayName,
    bio: bio || 'Hey there! I am using LiveConnect.',
    country,
    gender,
    avatar_url: avatarUrl,
    ...(cloudinaryPublicId !== undefined ? { cloudinary_public_id: cloudinaryPublicId || null } : {}),
    phone_number: phoneNumber,
    phone_hash: phoneHash,
    age,
    is_online: true
  });

  const refreshedUser = db.prepare('SELECT * FROM users WHERE id = ?').get(user.id) as any;
  res.json({ ok: true, ...buildUserBundle(refreshedUser) });
});

// ---------- CLOUD MEDIA SIGNING, UPLOAD (CLOUDINARY + B2), & DELETE ----------

function handleMediaSign(req: AuthedRequest, res: any) {
  const category = normalizeMediaCategory(
    req.body?.category ?? req.query?.category ?? req.body?.mediaType ?? req.query?.mediaType,
    String(req.body?.mimeType ?? req.query?.mimeType ?? '')
  );
  const meta = MEDIA_CATEGORY_LIMITS[category];
  const declaredSize = Number(req.body?.fileSize ?? req.query?.fileSize ?? 0);
  if (Number.isFinite(declaredSize) && declaredSize > meta.maxBytes) {
    res.status(413).json({
      error: `${category.replace(/_/g, ' ')} exceeds the ${meta.label} limit`
    });
    return;
  }
  if (!isCloudinaryConfigured()) {
    res.json({
      ok: false,
      provider: isB2Configured() ? 'b2' : 'unavailable',
      maxBytes: meta.maxBytes,
      maxLabel: meta.label
    });
    return;
  }
  const signed = signCloudinaryUpload(category);
  res.json({
    ok: true,
    provider: 'cloudinary',
    category,
    ...signed
  });
}

parityRouter.get('/media/sign', requireAuth, handleMediaSign);
parityRouter.post('/media/sign', requireAuth, handleMediaSign);

parityRouter.post('/media/upload', requireAuth, async (req: AuthedRequest, res) => {
  try {
    let buf: Buffer;
    let mimeType: string;
    let fileName: string;
    let rawCategory: unknown;

    if (Buffer.isBuffer(req.body)) {
      buf = req.body;
      mimeType = String(req.headers['content-type'] || 'application/octet-stream').split(';')[0].trim().slice(0, 120);
      fileName = decodeURIComponent(String(req.headers['x-file-name'] || 'upload.bin')).slice(0, 120);
      rawCategory = req.headers['x-media-category'] || req.query?.category;
    } else {
      const dataBase64 = String(req.body?.dataBase64 || req.body?.data || '').trim();
      mimeType = String(req.body?.mimeType || 'application/octet-stream').trim().slice(0, 120);
      fileName = String(req.body?.fileName || 'upload.bin').trim().slice(0, 120);
      rawCategory = req.body?.category ?? req.body?.mediaType;
      if (!dataBase64) {
        res.status(400).json({ error: 'No media data supplied' });
        return;
      }
      const cleanB64 = dataBase64.includes(',') ? dataBase64.split(',').pop() || '' : dataBase64;
      buf = Buffer.from(cleanB64, 'base64');
    }

    const category = normalizeMediaCategory(rawCategory, mimeType);
    const limitMeta = MEDIA_CATEGORY_LIMITS[category];

    if (!buf.length) {
      res.status(400).json({ error: 'Uploaded media file is empty' });
      return;
    }
    if (!validateMimeForCategory(category, mimeType)) {
      res.status(400).json({ error: `Unsupported MIME type "${mimeType}" for ${category}` });
      return;
    }
    if (buf.length > limitMeta.maxBytes) {
      res.status(413).json({
        error: `${category.replace(/_/g, ' ')} must be under ${limitMeta.label} (${Math.ceil(buf.length / (1024 * 1024))} MB supplied)`
      });
      return;
    }

    const id = `med_${generateId().replace(/-/g, '').slice(0, 16)}`;
    let url = '';
    let cloudinaryPublicId: string | null = null;
    let b2FileId: string | null = null;
    let b2FileName: string | null = null;
    let filePath = '';
    let storageProvider = 'none';

    if (isCloudinaryConfigured()) {
      try {
        const cloudRes = await uploadBufferToCloudinary({ buffer: buf, mimeType, fileName, category });
        url = cloudRes.url;
        cloudinaryPublicId = cloudRes.publicId;
        storageProvider = 'cloudinary';
      } catch (err) {
        if (!isB2Configured()) {
          throw err;
        }
      }
    }

    if (!url && isB2Configured()) {
      const b2Res = await uploadBufferToB2({ buffer: buf, mimeType, fileName, category });
      url = b2Res.url;
      b2FileId = b2Res.fileId;
      b2FileName = b2Res.fileName;
      storageProvider = 'backblaze_b2';
    }

    if (!url) {
      if (process.env.NODE_ENV === 'production') {
        res.status(503).json({
          error: 'Cloud media storage (Cloudinary or Backblaze B2) is required in production so uploads persist across redeploys.'
        });
        return;
      }
      const ext =
        path.extname(fileName) ||
        (mimeType.includes('png') ? '.png' : mimeType.includes('jpeg') ? '.jpg' : mimeType.includes('webm') ? '.webm' : '.bin');
      filePath = path.join(UPLOADS_DIR, `${id}${ext.replace(/[^a-zA-Z0-9.]/g, '')}`);
      fs.writeFileSync(filePath, buf);
      url = `/api/media/${id}`;
      storageProvider = 'local_dev_fallback';
    }

    db.prepare(
      `INSERT INTO media_files (id, mime_type, file_name, size, file_path, cloudinary_public_id, b2_file_id, b2_file_name, remote_url, category, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
    ).run(id, mimeType, fileName, buf.length, filePath, cloudinaryPublicId, b2FileId, b2FileName, url, category, nowIso());

    res.status(201).json({
      ok: true,
      id,
      url,
      category,
      provider: storageProvider,
      cloudinary_public_id: cloudinaryPublicId,
      b2_file_id: b2FileId,
      b2_file_name: b2FileName,
      mimeType,
      size: buf.length
    });
  } catch (err) {
    res.status(500).json({
      error: err instanceof Error ? err.message : 'Media upload failed'
    });
  }
});

parityRouter.post('/media/delete', requireAuth, async (req: AuthedRequest, res) => {
  const mediaId = String(req.body?.id || req.body?.mediaId || '').trim();
  const publicId = String(req.body?.publicId || req.body?.cloudinary_public_id || '').trim();
  const b2FileId = String(req.body?.b2FileId || req.body?.b2_file_id || '').trim();
  const b2FileName = String(req.body?.b2FileName || req.body?.b2_file_name || '').trim();
  const resourceType = String(req.body?.resourceType || 'image').trim();

  let dbRow: { id: string; file_path: string; cloudinary_public_id: string | null; b2_file_id: string | null; b2_file_name: string | null; category: string | null } | undefined;
  if (mediaId) {
    dbRow = db.prepare('SELECT id, file_path, cloudinary_public_id, b2_file_id, b2_file_name, category FROM media_files WHERE id = ?').get(mediaId) as typeof dbRow;
  } else if (publicId) {
    dbRow = db.prepare('SELECT id, file_path, cloudinary_public_id, b2_file_id, b2_file_name, category FROM media_files WHERE cloudinary_public_id = ?').get(publicId) as typeof dbRow;
  }

  const resolvedPublicId = publicId || dbRow?.cloudinary_public_id || '';
  const resolvedB2Id = b2FileId || dbRow?.b2_file_id || '';
  const resolvedB2Name = b2FileName || dbRow?.b2_file_name || '';

  if (resolvedPublicId) {
    await deleteFromCloudinary(resolvedPublicId, resourceType).catch(() => {});
  }
  if (resolvedB2Id && resolvedB2Name) {
    await deleteFromB2(resolvedB2Id, resolvedB2Name).catch(() => {});
  }
  if (dbRow?.file_path && fs.existsSync(dbRow.file_path)) {
    const resolvedFile = path.resolve(dbRow.file_path);
    if (resolvedFile.startsWith(path.resolve(UPLOADS_DIR) + path.sep)) {
      fs.unlinkSync(resolvedFile);
    }
  }
  if (dbRow?.id) {
    db.prepare('DELETE FROM media_files WHERE id = ?').run(dbRow.id);
  }

  res.json({ ok: true, deleted: true });
});

parityRouter.get('/media/:id', (req, res) => {
  const row = db
    .prepare('SELECT mime_type, file_path, remote_url FROM media_files WHERE id = ?')
    .get(String(req.params.id)) as
    | { mime_type: string; file_path: string; remote_url: string | null }
    | undefined;
  if (!row) {
    res.status(404).end();
    return;
  }
  if (row.remote_url && /^https?:\/\//i.test(row.remote_url)) {
    res.redirect(302, row.remote_url);
    return;
  }
  if (!row.file_path || !fs.existsSync(row.file_path)) {
    res.status(404).end();
    return;
  }
  res.type(row.mime_type).sendFile(path.resolve(row.file_path));
});

// ---------- WEBRTC STUN / TURN ICE CREDENTIALS ----------

parityRouter.get('/webrtc/turn', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const ttlSeconds = 12 * 60 * 60;
  const iceServers: Array<{ urls: string | string[]; username?: string; credential?: string }> = [
    { urls: 'stun:stun.l.google.com:19302' },
    { urls: 'stun:stun1.l.google.com:19302' },
    { urls: 'stun:stun.cloudflare.com:3478' }
  ];

  const turnUrls = (process.env.TURN_URLS || process.env.TURN_URL || '')
    .split(',')
    .map((u) => u.trim())
    .filter(Boolean);

  if (turnUrls.length > 0) {
    const sharedSecret = (process.env.TURN_SHARED_SECRET || '').trim();
    const staticUser = (process.env.TURN_USERNAME || '').trim();
    const staticCred = (process.env.TURN_CREDENTIAL || process.env.TURN_PASSWORD || '').trim();

    if (sharedSecret) {
      const expiresUnix = Math.floor(Date.now() / 1000) + ttlSeconds;
      const username = `${expiresUnix}:${me}`;
      const credential = crypto.createHmac('sha1', sharedSecret).update(username).digest('base64');
      iceServers.push({ urls: turnUrls, username, credential });
    } else if (staticUser && staticCred) {
      iceServers.push({ urls: turnUrls, username: staticUser, credential: staticCred });
    } else {
      iceServers.push({ urls: turnUrls });
    }
  }

  res.json({
    ok: true,
    ttlSeconds,
    turnConfigured: turnUrls.length > 0,
    iceServers
  });
});

// ---------- GROUP CHATS, SETTINGS, PINNING, CLEAR ----------

parityRouter.post('/chats/group', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const name = String(req.body?.name || '').trim().slice(0, 80);
  const memberIdsRaw: string[] = Array.isArray(req.body?.memberIds) ? req.body.memberIds.map(String) : [];
  const memberIds: string[] = Array.from(new Set<string>(memberIdsRaw.filter((id: string) => id && id !== me)));

  if (name.length < 2) {
    res.status(400).json({ error: 'Group name must be at least 2 characters' });
    return;
  }

  const convId = `grp_${generateId().replace(/-/g, '').slice(0, 16)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO conversations (id, type, name, owner_id, created_at, updated_at) VALUES (?, 'group', ?, ?, ?, ?)`
  ).run(convId, name, me, now, now);

  db.prepare(`INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'admin', ?)`).run(
    convId,
    me,
    now
  );
  const insertMember = db.prepare(
    `INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)`
  );
  for (const uid of memberIds.slice(0, 50)) {
    if (getProfileById(uid)) insertMember.run(convId, uid, now);
  }

  res.status(201).json({ ok: true, conversationId: convId });
});

parityRouter.get('/chats/:convId/info', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const conv = db.prepare('SELECT * FROM conversations WHERE id = ?').get(convId) as Record<string, any> | undefined;
  const myRow = db
    .prepare('SELECT * FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me) as Record<string, any> | undefined;
  if (!conv || !myRow) {
    res.status(403).json({ error: 'Conversation not accessible' });
    return;
  }
  const members = db
    .prepare(
      `SELECT p.id, p.username, p.display_name, p.avatar_url, p.is_online, p.is_verified, cm.role
       FROM conversation_members cm JOIN profiles p ON p.id = cm.user_id
       WHERE cm.conversation_id = ? ORDER BY cm.role DESC, p.display_name ASC`
    )
    .all(convId);
  const pinnedMessage = conv.pinned_message_id
    ? db.prepare('SELECT id, content, sender_id, created_at FROM messages WHERE id = ?').get(conv.pinned_message_id)
    : null;

  res.json({
    ok: true,
    info: {
      id: conv.id,
      type: conv.type,
      name: conv.name,
      ownerId: conv.owner_id,
      disappearingSeconds: Number(conv.disappearing_seconds || 0),
      pinnedMessageId: conv.pinned_message_id || null,
      pinnedMessage,
      myRole: myRow.role || 'member',
      isMutedAlways: Boolean(myRow.is_muted_always),
      mutedUntil: myRow.muted_until || null,
      members
    }
  });
});

parityRouter.patch('/chats/:convId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const myRow = db
    .prepare('SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me) as { role: string } | undefined;
  if (!myRow) {
    res.status(403).json({ error: 'Not a member' });
    return;
  }
  const now = nowIso();
  if (req.body?.name !== undefined) {
    const newName = String(req.body.name).trim().slice(0, 80);
    if (newName.length >= 2) {
      db.prepare('UPDATE conversations SET name = ?, updated_at = ? WHERE id = ?').run(newName, now, convId);
    }
  }
  if (req.body?.disappearingSeconds !== undefined) {
    const sec = Math.max(0, Number(req.body.disappearingSeconds) || 0);
    db.prepare('UPDATE conversations SET disappearing_seconds = ?, updated_at = ? WHERE id = ?').run(sec, now, convId);
  }
  if (req.body?.muteMinutes !== undefined) {
    const mins = Number(req.body.muteMinutes);
    if (mins < 0) {
      db.prepare('UPDATE conversation_members SET is_muted_always = 1, muted_until = NULL WHERE conversation_id = ? AND user_id = ?').run(
        convId,
        me
      );
    } else if (mins === 0) {
      db.prepare('UPDATE conversation_members SET is_muted_always = 0, muted_until = NULL WHERE conversation_id = ? AND user_id = ?').run(
        convId,
        me
      );
    } else {
      const until = new Date(Date.now() + mins * 60_000).toISOString();
      db.prepare('UPDATE conversation_members SET is_muted_always = 0, muted_until = ? WHERE conversation_id = ? AND user_id = ?').run(
        until,
        convId,
        me
      );
    }
  }
  res.json({ ok: true });
});

parityRouter.post('/chats/:convId/members', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const userId = String(req.body?.userId || '').trim();
  const action = String(req.body?.action || 'add').trim();
  const myRow = db
    .prepare('SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me) as { role: string } | undefined;
  if (!myRow || myRow.role !== 'admin') {
    res.status(403).json({ error: 'Only group admins can manage members' });
    return;
  }
  if (action === 'promote' || action === 'demote') {
    db.prepare('UPDATE conversation_members SET role = ? WHERE conversation_id = ? AND user_id = ?').run(
      action === 'promote' ? 'admin' : 'member',
      convId,
      userId
    );
  } else if (getProfileById(userId)) {
    db.prepare(`INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)`).run(
      convId,
      userId,
      nowIso()
    );
  }
  res.json({ ok: true });
});

parityRouter.delete('/chats/:convId/members/:userId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const targetId = String(req.params.userId);
  const myRow = db
    .prepare('SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?')
    .get(convId, me) as { role: string } | undefined;
  if (!myRow || (targetId !== me && myRow.role !== 'admin')) {
    res.status(403).json({ error: 'Not permitted to remove member' });
    return;
  }
  db.prepare('DELETE FROM conversation_members WHERE conversation_id = ? AND user_id = ?').run(convId, targetId);
  res.json({ ok: true });
});

parityRouter.post('/chats/:convId/pin/:msgId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const convId = String(req.params.convId);
  const msgId = String(req.params.msgId);
  const member = db.prepare('SELECT 1 FROM conversation_members WHERE conversation_id = ? AND user_id = ?').get(convId, me);
  if (!member) {
    res.status(403).json({ error: 'Not authorized' });
    return;
  }
  db.prepare('UPDATE conversations SET pinned_message_id = ?, updated_at = ? WHERE id = ?').run(
    msgId === 'none' ? null : msgId,
    nowIso(),
    convId
  );
  res.json({ ok: true });
});

parityRouter.post('/chats/:convId/clear', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('UPDATE conversation_members SET cleared_at = ? WHERE conversation_id = ? AND user_id = ?').run(
    nowIso(),
    String(req.params.convId),
    me
  );
  res.json({ ok: true });
});

// ---------- WEBRTC SIGNALING & INCOMING CALLS ----------

parityRouter.get('/calls/incoming', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const cutoff = new Date(Date.now() - 90_000).toISOString();
  const rows = db
    .prepare(
      `SELECT c.*, p.display_name as caller_display_name, p.username as caller_username, p.avatar_url as caller_avatar_url
       FROM calls c
       LEFT JOIN profiles p ON p.id = c.caller_id
       WHERE c.callee_id = ? AND c.status IN ('calling', 'ringing') AND c.created_at >= ?
       ORDER BY c.created_at DESC LIMIT 3`
    )
    .all(me, cutoff);
  res.json({ ok: true, incoming: rows });
});

parityRouter.post('/calls/:callId/signal', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const callId = String(req.params.callId);
  const signalType = String(req.body?.signalType || '').trim();
  const payload = req.body?.payload ?? {};
  const call = db.prepare('SELECT caller_id, callee_id FROM calls WHERE id = ?').get(callId) as
    | { caller_id: string; callee_id: string }
    | undefined;
  if (!call || (call.caller_id !== me && call.callee_id !== me)) {
    res.status(404).json({ error: 'Call not found' });
    return;
  }
  const id = `sig_${generateId().replace(/-/g, '').slice(0, 14)}`;
  db.prepare(
    `INSERT INTO call_signals (id, call_id, sender_id, signal_type, payload_json, created_at) VALUES (?, ?, ?, ?, ?, ?)`
  ).run(id, callId, me, signalType, JSON.stringify(payload), nowIso());
  res.status(201).json({ ok: true, id });
});

parityRouter.get('/calls/:callId/signals', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const callId = String(req.params.callId);
  const since = String(req.query.since || '');
  const rows = db
    .prepare(
      `SELECT * FROM call_signals
       WHERE call_id = ? AND sender_id != ? AND (? = '' OR created_at > ?)
       ORDER BY created_at ASC LIMIT 100`
    )
    .all(callId, me, since, since) as Array<Record<string, any>>;
  const signals = rows.map((r) => {
    let payload: unknown = {};
    try {
      payload = JSON.parse(r.payload_json);
    } catch {}
    return { id: r.id, signalType: r.signal_type, payload, createdAt: r.created_at };
  });
  res.json({ ok: true, signals });
});

// ---------- DISCOVERY (CONTACTS MATCH, NEARBY GPS/CITY, DISMISS SUGGESTION) ----------

parityRouter.post('/friends/contacts-match', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const phones: string[] = Array.isArray(req.body?.phones) ? req.body.phones.slice(0, 200).map(String) : [];
  if (phones.length === 0) {
    res.json({ ok: true, matches: [] });
    return;
  }
  const hashes: string[] = Array.from(
    new Set<string>(phones.filter((p: string) => p.replace(/\D/g, '').length >= 6).map(hashPhone))
  );
  if (hashes.length === 0) {
    res.json({ ok: true, matches: [] });
    return;
  }
  const placeholders = hashes.map(() => '?').join(',');
  const rows = db
    .prepare(`SELECT * FROM profiles WHERE id != ? AND phone_hash IN (${placeholders}) LIMIT 50`)
    .all(me, ...hashes) as unknown as DbProfileRow[];

  const matches = rows.map((r) => {
    const isFollowing = Boolean(db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(me, r.id));
    const followsYou = Boolean(db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(r.id, me));
    return { ...formatProfile(r)!, isFollowing, followsYou, isMutual: isFollowing && followsYou };
  });
  res.json({ ok: true, matches });
});

parityRouter.post('/friends/nearby', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const city = String(req.body?.city || '').trim().slice(0, 64);
  const myProf = db.prepare('SELECT * FROM profiles WHERE id = ?').get(me) as DbProfileRow | undefined;
  const searchCity = city || myProf?.city || '';
  if (city && myProf?.use_my_location) {
    db.prepare("UPDATE profiles SET city = ?, location_source = 'browser', updated_at = ? WHERE id = ?").run(
      city,
      nowIso(),
      me
    );
  }
  const rows = searchCity
    ? (db
        .prepare(
          `SELECT * FROM profiles
           WHERE id != ? AND find_friends_enabled = 1 AND use_my_location = 1
             AND (LOWER(city) = LOWER(?) OR LOWER(country) = LOWER(?))
           ORDER BY is_online DESC LIMIT 30`
        )
        .all(me, searchCity, myProf?.country || '') as unknown as DbProfileRow[])
    : (db
        .prepare(
          `SELECT * FROM profiles
           WHERE id != ? AND find_friends_enabled = 1 AND use_my_location = 1
             AND LOWER(COALESCE(country,'')) = LOWER(?)
           ORDER BY is_online DESC LIMIT 25`
        )
        .all(me, myProf?.country || 'India') as unknown as DbProfileRow[]);

  const users = rows.map((r) => {
    const isFollowing = Boolean(db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(me, r.id));
    const followsYou = Boolean(db.prepare('SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?').get(r.id, me));
    return { ...formatProfile(r)!, city: r.city || null, isFollowing, followsYou, isMutual: isFollowing && followsYou };
  });
  res.json({ ok: true, city: searchCity || null, users });
});

parityRouter.post('/users/:id/dismiss-suggestion', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('INSERT OR IGNORE INTO dismissed_suggestions (user_id, target_id, created_at) VALUES (?, ?, ?)').run(
    req.authUser!.id,
    String(req.params.id),
    nowIso()
  );
  res.json({ ok: true });
});

// ---------- FAMILY PARITY: POLLS, INVITES, SETTINGS, ROLES, CLEAR, TOMBSTONE, ANONYMOUS REPORT ----------

parityRouter.post('/families/:familyId/invite', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const userIds: string[] = Array.isArray(req.body?.userIds)
    ? Array.from(new Set<string>(req.body.userIds.map(String)))
    : [];
  if (userIds.length === 0 || userIds.length > 10) {
    res.status(400).json({ error: 'Select 1 to 10 friends per batch' });
    return;
  }

  const family = db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) as Record<string, any> | undefined;
  const myMember = db
    .prepare("SELECT * FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me);
  if (!family || !myMember) {
    res.status(403).json({ error: 'Not an active Family member' });
    return;
  }

  const dayKey = nowIso().slice(0, 10);
  const limitRow = db
    .prepare('SELECT invite_count FROM family_invite_daily_limits WHERE user_id = ? AND day_key = ?')
    .get(me, dayKey) as { invite_count: number } | undefined;
  const usedToday = Number(limitRow?.invite_count || 0);
  if (usedToday + userIds.length > 50) {
    res.status(429).json({ error: 'Daily limit of 50 Family invitations reached' });
    return;
  }

  const meProf = getProfileById(me);
  const now = nowIso();
  const stmt = db.prepare(
    `INSERT INTO family_invites (id, family_id, family_name, family_photo_url, inviter_id, inviter_name, invitee_id, status, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', ?)`
  );
  let sentCount = 0;
  for (const uid of userIds) {
    const alreadyMember = db
      .prepare("SELECT 1 FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
      .get(familyId, uid);
    if (alreadyMember) continue;
    stmt.run(
      `finv_${generateId().replace(/-/g, '').slice(0, 12)}`,
      familyId,
      family.name,
      family.photo_url || null,
      me,
      meProf?.display_name || 'Member',
      uid,
      now
    );
    createNotificationRecord({
      userId: uid,
      actorId: me,
      type: 'family_invite',
      title: `Invited to ${family.name}`,
      message: `${meProf?.display_name || 'Someone'} invited you to join ${family.name}.`,
      referenceId: familyId
    });
    sentCount++;
  }

  db.prepare(
    `INSERT INTO family_invite_daily_limits (user_id, day_key, invite_count) VALUES (?, ?, ?)
     ON CONFLICT(user_id, day_key) DO UPDATE SET invite_count = invite_count + excluded.invite_count`
  ).run(me, dayKey, sentCount);

  res.json({ ok: true, sentCount });
});

parityRouter.post('/families/invites/:inviteId/respond', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const inviteId = String(req.params.inviteId);
  const action = req.body?.action === 'accept' ? 'accepted' : 'declined';
  const inv = db
    .prepare("SELECT * FROM family_invites WHERE id = ? AND invitee_id = ? AND status = 'pending'")
    .get(inviteId, me) as Record<string, any> | undefined;
  if (!inv) {
    res.status(404).json({ error: 'Invite not found' });
    return;
  }
  const now = nowIso();
  db.prepare('UPDATE family_invites SET status = ?, responded_at = ? WHERE id = ?').run(action, now, inviteId);
  if (action === 'accepted') {
    const meProf = getProfileById(me);
    db.prepare(
      `INSERT OR REPLACE INTO family_members (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
       VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)`
    ).run(inv.family_id, me, meProf?.display_name || 'Member', meProf?.username || '', meProf?.avatar_url || null, now, now);
    const cnt = db
      .prepare("SELECT COUNT(*) as cnt FROM family_members WHERE family_id = ? AND status = 'active'")
      .get(inv.family_id) as { cnt: number };
    db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(
      Number(cnt?.cnt || 1),
      now,
      inv.family_id
    );
  }
  res.json({ ok: true, status: action, familyId: inv.family_id });
});

parityRouter.patch('/families/:familyId/settings', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const myMember = db
    .prepare("SELECT role FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as { role: string } | undefined;
  if (!myMember || (myMember.role !== 'owner' && myMember.role !== 'admin')) {
    res.status(403).json({ error: 'Only Family admins can change settings' });
    return;
  }
  const now = nowIso();
  if (req.body?.onlyAdminsCanSend !== undefined) {
    db.prepare('UPDATE families SET only_admins_can_send = ?, updated_at = ? WHERE id = ?').run(
      req.body.onlyAdminsCanSend ? 1 : 0,
      now,
      familyId
    );
  }
  if (req.body?.joinApprovalRequired !== undefined) {
    db.prepare('UPDATE families SET join_approval_required = ?, updated_at = ? WHERE id = ?').run(
      req.body.joinApprovalRequired ? 1 : 0,
      now,
      familyId
    );
  }
  if (req.body?.regenerateInviteCode) {
    const nextCode = `LC-${crypto.randomBytes(3).toString('hex').toUpperCase()}`;
    db.prepare('UPDATE families SET invite_code = ?, updated_at = ? WHERE id = ?').run(nextCode, now, familyId);
  }
  res.json({ ok: true, family: db.prepare('SELECT * FROM families WHERE id = ?').get(familyId) });
});

parityRouter.post('/families/:familyId/members/:targetId/action', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const targetId = String(req.params.targetId);
  const action = String(req.body?.action || '').trim();
  const relationTag = req.body?.relationTag !== undefined ? String(req.body.relationTag).trim().slice(0, 32) : null;

  const myMember = db
    .prepare("SELECT role FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as { role: string } | undefined;
  if (!myMember) {
    res.status(403).json({ error: 'Not a member' });
    return;
  }
  const now = nowIso();
  if (action === 'set_relation' && (targetId === me || myMember.role === 'owner' || myMember.role === 'admin')) {
    db.prepare('UPDATE family_members SET relation_tag = ?, updated_at = ? WHERE family_id = ? AND user_id = ?').run(
      relationTag,
      now,
      familyId,
      targetId
    );
  } else if ((action === 'promote' || action === 'demote') && myMember.role === 'owner') {
    db.prepare('UPDATE family_members SET role = ?, updated_at = ? WHERE family_id = ? AND user_id = ?').run(
      action === 'promote' ? 'admin' : 'member',
      now,
      familyId,
      targetId
    );
  } else if (action === 'remove' && (myMember.role === 'owner' || myMember.role === 'admin')) {
    db.prepare("UPDATE family_members SET status = 'removed', removed_at = ?, updated_at = ? WHERE family_id = ? AND user_id = ?").run(
      now,
      now,
      familyId,
      targetId
    );
    const cnt = db
      .prepare("SELECT COUNT(*) as cnt FROM family_members WHERE family_id = ? AND status = 'active'")
      .get(familyId) as { cnt: number };
    db.prepare('UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?').run(
      Number(cnt?.cnt || 1),
      now,
      familyId
    );
  } else {
    res.status(403).json({ error: 'Action not permitted' });
    return;
  }
  res.json({ ok: true });
});

parityRouter.post('/families/:familyId/polls', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const question = String(req.body?.question || '').trim().slice(0, 200);
  const optionsRaw = Array.isArray(req.body?.options) ? req.body.options.map((o: unknown) => String(o).trim()).filter(Boolean) : [];
  if (question.length < 3 || optionsRaw.length < 2) {
    res.status(400).json({ error: 'Poll question and at least 2 options are required' });
    return;
  }
  const member = db
    .prepare("SELECT role FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as { role: string } | undefined;
  if (!member) {
    res.status(403).json({ error: 'Not an active member' });
    return;
  }

  const pollPayload = {
    question,
    options: optionsRaw.slice(0, 6).map((text: string, idx: number) => ({
      id: `opt_${idx + 1}`,
      text,
      votes: [] as string[]
    }))
  };
  const msgId = `fmsg_${generateId().replace(/-/g, '').slice(0, 14)}`;
  const now = nowIso();
  const meProf = getProfileById(me);

  db.prepare(
    `INSERT INTO family_messages (id, family_id, sender_id, sender_name, sender_username, sender_avatar, sender_role, type, content, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, 'poll', ?, ?, ?)`
  ).run(
    msgId,
    familyId,
    me,
    meProf?.display_name || 'Member',
    meProf?.username || '',
    meProf?.avatar_url || null,
    member.role,
    JSON.stringify(pollPayload),
    now,
    now
  );
  res.status(201).json({ ok: true, id: msgId });
});

parityRouter.post('/families/:familyId/messages/:msgId/vote', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const msgId = String(req.params.msgId);
  const optionId = String(req.body?.optionId || '').trim();
  const row = db.prepare('SELECT * FROM family_messages WHERE id = ?').get(msgId) as Record<string, any> | undefined;
  if (!row || row.type !== 'poll') {
    res.status(404).json({ error: 'Poll not found' });
    return;
  }
  const poll = JSON.parse(row.content) as {
    question: string;
    options: Array<{ id: string; text: string; votes: string[] }>;
  };
  poll.options = poll.options.map((opt) => {
    const cleaned = opt.votes.filter((uid) => uid !== me);
    return {
      ...opt,
      votes: opt.id === optionId ? [...cleaned, me] : cleaned
    };
  });
  db.prepare('UPDATE family_messages SET content = ?, updated_at = ? WHERE id = ?').run(
    JSON.stringify(poll),
    nowIso(),
    msgId
  );
  res.json({ ok: true, poll });
});

parityRouter.post('/families/:familyId/messages/:msgId/pin', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const msgId = String(req.params.msgId);
  const myMember = db
    .prepare("SELECT role FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as { role: string } | undefined;
  if (!myMember || (myMember.role !== 'owner' && myMember.role !== 'admin')) {
    res.status(403).json({ error: 'Only Family admins can pin messages' });
    return;
  }
  const msg = db.prepare('SELECT is_pinned FROM family_messages WHERE id = ? AND family_id = ?').get(msgId, familyId) as
    | { is_pinned: number }
    | undefined;
  if (!msg) {
    res.status(404).json({ error: 'Message not found' });
    return;
  }
  const nextPinned = msg.is_pinned ? 0 : 1;
  db.prepare('UPDATE family_messages SET is_pinned = ?, updated_at = ? WHERE id = ?').run(nextPinned, nowIso(), msgId);
  res.json({ ok: true, isPinned: Boolean(nextPinned) });
});

parityRouter.post('/families/:familyId/clear', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  db.prepare('UPDATE family_members SET cleared_at = ?, updated_at = ? WHERE family_id = ? AND user_id = ?').run(
    nowIso(),
    nowIso(),
    String(req.params.familyId),
    me
  );
  res.json({ ok: true });
});

parityRouter.delete('/families/:familyId/messages/:msgId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const msgId = String(req.params.msgId);
  const msg = db.prepare('SELECT sender_id FROM family_messages WHERE id = ? AND family_id = ?').get(msgId, familyId) as
    | { sender_id: string }
    | undefined;
  const myMember = db
    .prepare("SELECT role FROM family_members WHERE family_id = ? AND user_id = ? AND status = 'active'")
    .get(familyId, me) as { role: string } | undefined;
  if (!msg || !myMember || (msg.sender_id !== me && myMember.role !== 'owner' && myMember.role !== 'admin')) {
    res.status(403).json({ error: 'Cannot remove this message' });
    return;
  }
  const tombstone = `Message removed by ${myMember.role}`;
  db.prepare(
    'UPDATE family_messages SET is_deleted = 1, deleted_by = ?, deleted_by_role = ?, content = ?, updated_at = ? WHERE id = ?'
  ).run(me, myMember.role, tombstone, nowIso(), msgId);
  res.json({ ok: true });
});

parityRouter.post('/families/:familyId/messages/:msgId/report', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const familyId = String(req.params.familyId);
  const msgId = String(req.params.msgId);
  const category = String(req.body?.category || 'harassment').trim();
  const details = String(req.body?.details || '').trim().slice(0, 1000);
  const fam = db.prepare('SELECT name FROM families WHERE id = ?').get(familyId) as { name: string } | undefined;
  const msg = db.prepare('SELECT * FROM family_messages WHERE id = ?').get(msgId) as Record<string, any> | undefined;
  if (!fam || !msg) {
    res.status(404).json({ error: 'Family message not found' });
    return;
  }
  const id = `rpt_${generateId().replace(/-/g, '').slice(0, 14)}`;
  const now = nowIso();
  db.prepare(
    `INSERT INTO user_reports (id, reporter_id, reported_user_id, reported_username, reported_display_name, category, details, source, family_id, family_name, reported_message_id, reported_message_content, reported_message_media_url, target_type, status, created_at, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, 'family_chat', ?, ?, ?, ?, ?, 'family', 'pending', ?, ?)`
  ).run(
    id,
    me,
    msg.sender_id,
    msg.sender_username || null,
    msg.sender_name || null,
    category,
    details || 'Anonymous family message report',
    familyId,
    fam.name,
    msgId,
    msg.content,
    msg.media_url || null,
    now,
    now
  );
  res.status(201).json({ ok: true, id });
});

// ---------- ACTIVE SESSIONS & USER WARNINGS ----------

parityRouter.get('/security/sessions', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const currentTok = req.authToken || '';
  const rows = db
    .prepare(
      `SELECT token, device_name, platform, user_agent, ip, last_active_at, created_at, expires_at
       FROM sessions WHERE user_id = ? ORDER BY COALESCE(last_active_at, created_at) DESC LIMIT 20`
    )
    .all(me) as Array<Record<string, any>>;

  const sessions = rows.map((r) => ({
    id: crypto.createHash('sha256').update(r.token).digest('hex').slice(0, 16),
    deviceName: r.device_name || (String(r.user_agent || '').includes('Mobile') ? 'Mobile Browser' : 'Web Session'),
    platform: r.platform || 'web',
    ip: r.ip || null,
    lastActiveAt: r.last_active_at || r.created_at,
    createdAt: r.created_at,
    isCurrent: r.token === currentTok
  }));
  res.json({ ok: true, sessions });
});

parityRouter.delete('/security/sessions/:sessionId', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const targetId = String(req.params.sessionId);
  const rows = db.prepare('SELECT token FROM sessions WHERE user_id = ?').all(me) as Array<{ token: string }>;
  for (const r of rows) {
    const sid = crypto.createHash('sha256').update(r.token).digest('hex').slice(0, 16);
    if (sid === targetId) {
      db.prepare('DELETE FROM sessions WHERE token = ?').run(r.token);
      break;
    }
  }
  res.json({ ok: true });
});

parityRouter.post('/security/sessions/revoke-others', requireAuth, (req: AuthedRequest, res) => {
  const me = req.authUser!.id;
  const currentTok = req.authToken || '';
  db.prepare('DELETE FROM sessions WHERE user_id = ? AND token != ?').run(me, currentTok);
  res.json({ ok: true });
});

parityRouter.get('/warnings/me', requireAuth, (req: AuthedRequest, res) => {
  const rows = db
    .prepare('SELECT * FROM user_warnings WHERE user_id = ? AND acknowledged = 0 ORDER BY created_at DESC LIMIT 10')
    .all(req.authUser!.id);
  res.json({ ok: true, warnings: rows });
});

parityRouter.post('/warnings/:id/ack', requireAuth, (req: AuthedRequest, res) => {
  db.prepare('UPDATE user_warnings SET acknowledged = 1 WHERE id = ? AND user_id = ?').run(
    String(req.params.id),
    req.authUser!.id
  );
  res.json({ ok: true });
});
