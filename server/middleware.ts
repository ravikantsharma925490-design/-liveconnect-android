import type { NextFunction, Request, Response } from 'express';
import {
  db,
  formatAuthUser,
  getProfileById,
  getUserBySessionToken,
  resolveEffectiveAdminRole,
  SUPER_ADMIN_EMAIL,
  updateSessionLastActive,
  verifySignedSessionToken,
  type AdminPanelRole,
  type DbUserRow
} from './db';

export interface AuthedRequest extends Request {
  authUser?: DbUserRow;
  authToken?: string;
  adminRole?: AdminPanelRole;
}

export function nowIso(): string {
  return new Date().toISOString();
}

export function cleanUsername(input: string): string {
  return input
    .toLowerCase()
    .replace(/[^a-z0-9_]/g, '')
    .slice(0, 30);
}

export function extractBearerToken(req: Request): string {
  const header = String(req.headers.authorization || '').trim();
  if (header.toLowerCase().startsWith('bearer ')) {
    return header.slice(7).trim();
  }
  return '';
}

export function resolveSessionFromRequest(req: Request): { user: DbUserRow; token: string; renewedToken?: string | null } | null {
  const token = extractBearerToken(req);
  if (!token) return null;
  const result = getUserBySessionToken(token, {
    userAgent: String(req.headers['user-agent'] || ''),
    ip: req.ip || ''
  });
  if (!result || !result.userRow) return null;
  updateSessionLastActive(result.session.access_token);
  return {
    user: result.userRow,
    token: result.session.access_token,
    renewedToken: result.renewedToken || null
  };
}

export function requireAuth(req: AuthedRequest, res: Response, next: NextFunction): void {
  const resolved = resolveSessionFromRequest(req);
  if (!resolved) {
    const token = extractBearerToken(req);
    if (token) {
      const parsed = verifySignedSessionToken(token, { allowExpired: true });
      if (parsed?.uid) {
        const uRow = db
          .prepare('SELECT force_logout_after FROM users WHERE id = ? LIMIT 1')
          .get(parsed.uid) as { force_logout_after?: string | null } | undefined;
        if (uRow?.force_logout_after) {
          const cutoffMs = Date.parse(uRow.force_logout_after);
          if (Number.isFinite(cutoffMs) && parsed.iat * 1000 < cutoffMs - 2000) {
            res.status(401).json({
              error: 'Session terminated by administrator. Please sign in again.',
              code: 'FORCE_LOGOUT',
              forceLogout: true
            });
            return;
          }
        }
      }
    }
    res.status(401).json({ error: 'Authentication required' });
    return;
  }
  if (resolved.renewedToken) {
    res.setHeader('X-Session-Renewed', resolved.renewedToken);
  }
  req.authUser = resolved.user;
  req.authToken = resolved.token;
  req.adminRole = resolveEffectiveAdminRole(resolved.user);
  next();
}

export function optionalAuth(req: AuthedRequest, res: Response, next: NextFunction): void {
  const resolved = resolveSessionFromRequest(req);
  if (resolved) {
    if (resolved.renewedToken) {
      res.setHeader('X-Session-Renewed', resolved.renewedToken);
    }
    req.authUser = resolved.user;
    req.authToken = resolved.token;
    req.adminRole = resolveEffectiveAdminRole(resolved.user);
  }
  next();
}

export function requireStaff(req: AuthedRequest, res: Response, next: NextFunction): void {
  const resolved = resolveSessionFromRequest(req);
  if (!resolved) {
    res.status(404).json({ error: 'Not found' });
    return;
  }
  const role = resolveEffectiveAdminRole(resolved.user);
  if (role === 'none') {
    res.status(404).json({ error: 'Not found' });
    return;
  }
  if (resolved.renewedToken) {
    res.setHeader('X-Session-Renewed', resolved.renewedToken);
  }
  req.authUser = resolved.user;
  req.authToken = resolved.token;
  req.adminRole = role;
  next();
}

export function isStaffRole(user: DbUserRow): AdminPanelRole {
  if (user.email?.toLowerCase() === SUPER_ADMIN_EMAIL.toLowerCase()) {
    return 'super_admin';
  }
  return resolveEffectiveAdminRole(user);
}

export function buildUserBundle(user: DbUserRow) {
  const profile = getProfileById(user.id);
  let meta: Record<string, any> = {};
  try {
    meta = user.user_metadata ? JSON.parse(user.user_metadata) : {};
  } catch {}
  const needsOnboarding = !profile || (!meta.onboarding_completed && !user.phone && meta.provider !== 'email');
  return {
    user: formatAuthUser(user),
    profile: profile || null,
    adminRole: isStaffRole(user),
    needsOnboarding
  };
}

export function createNotificationRecord(params: {
  userId: string;
  actorId?: string | null;
  type: string;
  title: string;
  message: string;
  referenceId?: string | null;
}) {
  const id = `ntf_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
  let actorJson: string | null = null;
  if (params.actorId) {
    const actor = getProfileById(params.actorId);
    if (actor) {
      actorJson = JSON.stringify({
        id: actor.id,
        displayName: actor.display_name,
        username: actor.username,
        avatarUrl: actor.avatar_url || null
      });
    }
  }
  db.prepare(
    `INSERT INTO notifications (id, user_id, actor_id, type, title, message, reference_id, actor_json, is_read, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?)`
  ).run(
    id,
    params.userId,
    params.actorId || 'system',
    params.type,
    params.title,
    params.message,
    params.referenceId || null,
    actorJson,
    nowIso()
  );
  return id;
}
