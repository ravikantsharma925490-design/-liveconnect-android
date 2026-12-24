import type { NextFunction, Request, Response } from 'express';
import {
  cacheSessionFirebaseToken,
  restoreCredentialsFromFirestoreIfMissing,
  restoreTwoStepFromFirestoreIfMissing
} from './securityVault';
import {
  extractCallerFirebaseToken,
  restoreUserAndProfileFromFirestore,
  verifyFirebaseIdTokenClaims
} from './firestoreBridge';
import {
  db,
  ensureFirebaseUserRowSynced,
  formatAuthUser,
  getProfileById,
  getUserBySessionToken,
  isSessionTokenRevoked,
  resolveEffectiveAdminRole,
  restoreFirebaseSessionRow,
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

function setRefreshedTokenHeaders(res: Response, token: string): void {
  res.setHeader('X-Refreshed-Session-Token', token);
  res.setHeader('X-Session-Renewed', token);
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
  if (resolved) {
    if (resolved.renewedToken) {
      setRefreshedTokenHeaders(res, resolved.renewedToken);
    }
    const fbTok = extractCallerFirebaseToken(req);
    if (fbTok) cacheSessionFirebaseToken(resolved.user.id, fbTok);
    req.authUser = resolved.user;
    req.authToken = resolved.token;
    req.adminRole = resolveEffectiveAdminRole(resolved.user);
    next();
    return;
  }

  const bearerTok = extractBearerToken(req);
  const headerFbTok = extractCallerFirebaseToken(req);
  const candidateFbTok =
    headerFbTok || (bearerTok && !bearerTok.startsWith('lcs1.') && !bearerTok.startsWith('lc_') ? bearerTok : null);

  if (candidateFbTok) {
    void (async () => {
      const fbClaims = await verifyFirebaseIdTokenClaims(candidateFbTok);
      if (fbClaims) {
        const syncedUser = ensureFirebaseUserRowSynced(fbClaims);
        if (syncedUser) {
          cacheSessionFirebaseToken(syncedUser.id, candidateFbTok);
          await restoreUserAndProfileFromFirestore(syncedUser.id, candidateFbTok);
          const sessionRestored = restoreFirebaseSessionRow(
            bearerTok && (bearerTok.startsWith('lcs1.') || bearerTok.startsWith('lc_')) ? bearerTok : '',
            syncedUser.id,
            {
              userAgent: String(req.headers['user-agent'] || ''),
              ip: req.ip || ''
            },
            null,
            undefined,
            fbClaims.authTimeMs
          );
          if (sessionRestored.revoked) {
            res.status(401).json({
              error: 'Session has been logged out or revoked. Please sign in again.',
              code: 'FORCE_LOGOUT',
              forceLogout: true
            });
            return;
          }
          await Promise.all([
            restoreTwoStepFromFirestoreIfMissing(syncedUser.id, candidateFbTok),
            restoreCredentialsFromFirestoreIfMissing(syncedUser.id, candidateFbTok)
          ]);
          if (sessionRestored.replaced || (sessionRestored.token && sessionRestored.token !== bearerTok)) {
            setRefreshedTokenHeaders(res, sessionRestored.token);
          }
          req.authUser = syncedUser;
          req.authToken = sessionRestored.token;
          req.adminRole = resolveEffectiveAdminRole(syncedUser);
          next();
          return;
        }
      }

      if (bearerTok && bearerTok.startsWith('lcs1.')) {
        const parsed = verifySignedSessionToken(bearerTok, { allowExpired: true });
        if (parsed?.uid && isSessionTokenRevoked(bearerTok, parsed.uid, parsed.iat * 1000)) {
          res.status(401).json({
            error: 'Session terminated or logged out. Please sign in again.',
            code: 'FORCE_LOGOUT',
            forceLogout: true
          });
          return;
        }
      }
      res.status(401).json({ error: 'Authentication required' });
    })().catch(() => {
      if (!res.headersSent) {
        res.status(401).json({ error: 'Authentication required' });
      }
    });
    return;
  }

  if (bearerTok && bearerTok.startsWith('lcs1.')) {
    const parsed = verifySignedSessionToken(bearerTok, { allowExpired: true });
    if (parsed?.uid && isSessionTokenRevoked(bearerTok, parsed.uid, parsed.iat * 1000)) {
      res.status(401).json({
        error: 'Session terminated or logged out. Please sign in again.',
        code: 'FORCE_LOGOUT',
        forceLogout: true
      });
      return;
    }
  }
  res.status(401).json({ error: 'Authentication required' });
}

export function optionalAuth(req: AuthedRequest, res: Response, next: NextFunction): void {
  const resolved = resolveSessionFromRequest(req);
  if (resolved) {
    if (resolved.renewedToken) {
      setRefreshedTokenHeaders(res, resolved.renewedToken);
    }
    const fbTok = extractCallerFirebaseToken(req);
    if (fbTok) cacheSessionFirebaseToken(resolved.user.id, fbTok);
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
    setRefreshedTokenHeaders(res, resolved.renewedToken);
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
