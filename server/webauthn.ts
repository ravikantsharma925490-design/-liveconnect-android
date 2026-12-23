import type { Request } from 'express';

export function resolveWebAuthnContext(req: Request): {
  rpName: string;
  rpID: string;
  expectedOrigin: string[];
} {
  const hostHeader = String(req.get('x-forwarded-host') || req.get('host') || 'localhost:3000')
    .split(',')[0]
    .trim();
  const hostname = hostHeader.split(':')[0] || 'localhost';
  const rpID = (process.env.WEBAUTHN_RP_ID || hostname).trim();

  const origins = new Set<string>();
  const appUrl = (process.env.APP_URL || '').trim().replace(/\/+$/, '');
  if (appUrl && /^https?:\/\//i.test(appUrl)) {
    origins.add(appUrl);
  }

  const reqOrigin = String(req.get('origin') || '').trim().replace(/\/+$/, '');
  if (reqOrigin) {
    try {
      const parsed = new URL(reqOrigin);
      const isLocal = parsed.hostname === 'localhost' || parsed.hostname === '127.0.0.1';
      if (parsed.hostname === rpID || parsed.hostname.endsWith(`.${rpID}`) || isLocal) {
        origins.add(parsed.origin);
      }
    } catch {}
  }

  origins.add(`https://${hostHeader}`);
  if (hostname !== hostHeader) {
    origins.add(`https://${hostname}`);
  }
  if (hostname === 'localhost' || hostname === '127.0.0.1') {
    origins.add(`http://${hostHeader}`);
  }

  const extra = (process.env.WEBAUTHN_EXPECTED_ORIGINS || '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);
  for (const item of extra) {
    origins.add(item);
  }

  return {
    rpName: 'LiveConnect',
    rpID,
    expectedOrigin: Array.from(origins)
  };
}
