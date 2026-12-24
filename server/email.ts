import crypto from 'node:crypto';
import dns from 'node:dns';
import nodemailer, { type Transporter } from 'nodemailer';
import type { Request } from 'express';
import { db, getDeterministicProjectSecret } from './db';

export interface SmtpConfig {
  label: 'primary' | 'backup';
  host: string;
  port: number;
  user: string;
  pass: string;
  from: string;
}

export interface DailyOtpUsage {
  date: string;
  count: number;
  exhausted: boolean;
}

export interface VerificationStatusPayload {
  mode: 'otp' | 'verification_link';
  smtpConfigured: boolean;
  backupSmtpConfigured: boolean;
  limitReached: boolean;
  dailyUsed: number;
  dailyLimit: number;
  remaining: number;
  linkModeToken?: string;
}

export type OtpPurpose = 'signup' | 'stepup' | 'login_2fa' | 'reset';

const OTP_DAILY_SETTING_KEY = 'smtp_otp_daily_usage';
const OTP_COOLDOWN_MS = 60 * 1000;
const OTP_HOURLY_LIMIT = 10;
const OTP_MAX_ATTEMPTS = 5;
const OTP_TTL_MINUTES = 10;

export const OTP_CONSTANTS = {
  cooldownMs: OTP_COOLDOWN_MS,
  hourlyLimit: OTP_HOURLY_LIMIT,
  maxAttempts: OTP_MAX_ATTEMPTS,
  ttlMinutes: OTP_TTL_MINUTES
};

function todayUtcKey(): string {
  return new Date().toISOString().slice(0, 10);
}

function getOtpHmacSecret(): string {
  const configured = (process.env.OTP_HMAC_SECRET || '').trim();
  if (configured.length >= 16) {
    return crypto.createHmac('sha256', configured).update('liveconnect-otp-hmac-key').digest('hex');
  }
  return getDeterministicProjectSecret('liveconnect-otp-hmac-key');
}

function safeEqual(a: string, b: string): boolean {
  const bufA = Buffer.from(a, 'utf8');
  const bufB = Buffer.from(b, 'utf8');
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

export function hashOtpCode(code: string, email: string, purpose: string): string {
  const cleanEmail = email.trim().toLowerCase();
  const cleanCode = String(code || '').replace(/\s+/g, '');
  const digest = crypto
    .createHmac('sha256', getOtpHmacSecret())
    .update(`${purpose}|${cleanEmail}|${cleanCode}`)
    .digest('hex');
  return `hmac$${digest}`;
}

export function verifyOtpHash(code: string, storedValue: string, email: string, purpose: string): boolean {
  const cleanCode = String(code || '').replace(/\s+/g, '');
  if (!cleanCode || !storedValue) return false;
  if (storedValue.startsWith('hmac$')) {
    const expected = hashOtpCode(cleanCode, email, purpose);
    return safeEqual(expected, storedValue);
  }
  // Backward compatibility for any in-flight legacy plain row before expiration
  return safeEqual(cleanCode, storedValue);
}

function signTokenPayload(payload: Record<string, unknown>, scope: string): string {
  const encoded = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
  const sig = crypto
    .createHmac('sha256', getOtpHmacSecret())
    .update(`${scope}.${encoded}`)
    .digest('base64url');
  return `${encoded}.${sig}`;
}

function verifySignedTokenPayload<T extends Record<string, unknown>>(
  token: string,
  scope: string
): T | null {
  const parts = String(token || '').trim().split('.');
  if (parts.length !== 2) return null;
  const [encoded, sig] = parts;
  if (!encoded || !sig) return null;
  const expectedSig = crypto
    .createHmac('sha256', getOtpHmacSecret())
    .update(`${scope}.${encoded}`)
    .digest('base64url');
  if (!safeEqual(sig, expectedSig)) return null;
  try {
    const parsed = JSON.parse(Buffer.from(encoded, 'base64url').toString('utf8')) as T;
    const exp = Number(parsed?.exp || 0);
    if (!exp || Date.now() > exp) return null;
    return parsed;
  } catch {
    return null;
  }
}

export function issueLinkModeToken(email?: string, purpose: OtpPurpose = 'signup'): string {
  return signTokenPayload(
    {
      email: (email || '').trim().toLowerCase(),
      purpose,
      mode: 'verification_link',
      exp: Date.now() + 30 * 60 * 1000
    },
    'link_mode'
  );
}

export function verifyLinkModeToken(token: string, email?: string, purpose?: OtpPurpose): boolean {
  const parsed = verifySignedTokenPayload<{
    email?: string;
    purpose?: string;
    mode?: string;
    exp: number;
  }>(token, 'link_mode');
  if (!parsed || parsed.mode !== 'verification_link') return false;
  if (purpose && parsed.purpose && parsed.purpose !== purpose) return false;
  if (email && parsed.email && parsed.email !== email.trim().toLowerCase()) return false;
  return true;
}

export function issueVerifiedOtpToken(email: string, purpose: OtpPurpose = 'signup'): string {
  return signTokenPayload(
    {
      email: email.trim().toLowerCase(),
      purpose,
      verified: true,
      exp: Date.now() + 30 * 60 * 1000
    },
    'otp_verified'
  );
}

export function verifyOtpProofToken(token: string, email: string, purpose: OtpPurpose = 'signup'): boolean {
  const parsed = verifySignedTokenPayload<{
    email?: string;
    purpose?: string;
    verified?: boolean;
    exp: number;
  }>(token, 'otp_verified');
  if (!parsed || !parsed.verified) return false;
  if (parsed.purpose !== purpose) return false;
  return parsed.email === email.trim().toLowerCase();
}

// ---------- RATE LIMITING (60s COOLDOWN + 10 / HOUR PER EMAIL) ----------

function getRateLimitKey(email: string, purpose: string): string {
  const hash = crypto
    .createHash('sha256')
    .update(`${purpose}|${email.trim().toLowerCase()}`)
    .digest('hex')
    .slice(0, 20);
  return `otp_rl_${hash}`;
}

function readRateLimitTimestamps(key: string): number[] {
  const row = db
    .prepare('SELECT value FROM app_settings WHERE key = ? LIMIT 1')
    .get(key) as { value?: string } | undefined;
  if (!row?.value) return [];
  try {
    const parsed = JSON.parse(row.value);
    if (!Array.isArray(parsed)) return [];
    const oneHourAgo = Date.now() - 60 * 60 * 1000;
    return parsed.map(Number).filter((ts) => Number.isFinite(ts) && ts >= oneHourAgo);
  } catch {
    return [];
  }
}

export function checkOtpRateLimit(
  email: string,
  purpose: string
): { allowed: true } | { allowed: false; retryAfterSeconds: number; reason: 'cooldown' | 'hourly_limit'; error: string } {
  const key = getRateLimitKey(email, purpose);
  const now = Date.now();
  const timestamps = readRateLimitTimestamps(key);

  if (timestamps.length > 0) {
    const lastSent = Math.max(...timestamps);
    const elapsed = now - lastSent;
    if (elapsed < OTP_COOLDOWN_MS) {
      const wait = Math.max(1, Math.ceil((OTP_COOLDOWN_MS - elapsed) / 1000));
      return {
        allowed: false,
        retryAfterSeconds: wait,
        reason: 'cooldown',
        error: `Please wait ${wait}s before requesting another verification code.`
      };
    }
  }

  if (timestamps.length >= OTP_HOURLY_LIMIT) {
    const oldest = Math.min(...timestamps);
    const wait = Math.max(1, Math.ceil((60 * 60 * 1000 - (now - oldest)) / 1000));
    return {
      allowed: false,
      retryAfterSeconds: wait,
      reason: 'hourly_limit',
      error: 'Too many OTP requests for this email (max 10/hour). Please try again later or use the verification link.'
    };
  }

  return { allowed: true };
}

export function recordOtpSendEvent(email: string, purpose: string): void {
  const key = getRateLimitKey(email, purpose);
  const timestamps = readRateLimitTimestamps(key);
  timestamps.push(Date.now());
  db.prepare(
    `INSERT INTO app_settings (key, value, updated_by, updated_at)
     VALUES (?, ?, 'system', ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`
  ).run(key, JSON.stringify(timestamps.slice(-20)), new Date().toISOString());
}

// ---------- DUAL SMTP TRANSPORTERS (IPv4 FORCED FOR RENDER) ----------

function readSmtpConfig(prefix: 'SMTP' | 'SMTP_2'): SmtpConfig | null {
  const host = (process.env[`${prefix}_HOST`] || '').trim();
  const user = (process.env[`${prefix}_USER`] || '').trim();
  const pass = (process.env[`${prefix}_PASS`] || '').trim();
  if (!host || !user || !pass) return null;
  const portRaw = Number(process.env[`${prefix}_PORT`] || 2525);
  const port = Number.isFinite(portRaw) && portRaw > 0 ? Math.floor(portRaw) : 2525;
  const from = (process.env[`${prefix}_FROM`] || user || 'no-reply@liveconnect.app').trim();
  return {
    label: prefix === 'SMTP' ? 'primary' : 'backup',
    host,
    port,
    user,
    pass,
    from
  };
}

export function isSmtpConfigured(): boolean {
  return Boolean(readSmtpConfig('SMTP') || readSmtpConfig('SMTP_2'));
}

export function isBackupSmtpConfigured(): boolean {
  return Boolean(readSmtpConfig('SMTP_2'));
}

/**
 * Creates a strict Nodemailer SMTP transporter that forces IPv4 DNS lookup
 * (preventing ENETUNREACH on Render) and supports ports 2525, 587, and 465.
 */
export function createStandardTransporter(config?: SmtpConfig): Transporter {
  const resolved = config || readSmtpConfig('SMTP') || readSmtpConfig('SMTP_2');
  if (!resolved) {
    throw new Error('SMTP is not configured');
  }
  const isImplicitTls = resolved.port === 465;

  return nodemailer.createTransport({
    host: resolved.host,
    port: resolved.port,
    secure: isImplicitTls,
    requireTLS: !isImplicitTls,
    auth: {
      user: resolved.user,
      pass: resolved.pass
    },
    connectionTimeout: 12_000,
    greetingTimeout: 10_000,
    socketTimeout: 15_000,
    // Force IPv4 DNS resolution to avoid IPv6 ENETUNREACH issues on Render
    lookup: (hostname: string, options: unknown, callback: (...args: any[]) => void) => {
      const opts = typeof options === 'object' && options !== null ? (options as dns.LookupOptions) : {};
      dns.lookup(hostname, { ...opts, family: 4 }, callback as any);
    },
    disableFileAccess: true,
    disableUrlAccess: true
  } as any);
}

// ---------- DAILY QUOTA TRACKING (app_settings + user_otps) ----------

export function getDailyOtpLimit(): number {
  const parsed = Number(process.env.SMTP_DAILY_OTP_LIMIT || 250);
  return Number.isFinite(parsed) && parsed > 0 ? Math.floor(parsed) : 250;
}

function readDailyUsageSetting(): DailyOtpUsage {
  const today = todayUtcKey();
  const row = db
    .prepare('SELECT value FROM app_settings WHERE key = ? LIMIT 1')
    .get(OTP_DAILY_SETTING_KEY) as { value?: string } | undefined;
  if (row?.value) {
    try {
      const parsed = JSON.parse(row.value) as Partial<DailyOtpUsage>;
      if (parsed.date === today) {
        return {
          date: today,
          count: Math.max(0, Math.floor(Number(parsed.count || 0))),
          exhausted: Boolean(parsed.exhausted)
        };
      }
    } catch {}
  }
  return { date: today, count: 0, exhausted: false };
}

function writeDailyUsageSetting(usage: DailyOtpUsage): void {
  db.prepare(
    `INSERT INTO app_settings (key, value, updated_by, updated_at)
     VALUES (?, ?, 'system', ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`
  ).run(OTP_DAILY_SETTING_KEY, JSON.stringify(usage), new Date().toISOString());
}

function countTodayOtpRows(): number {
  const todayPrefix = `${todayUtcKey()}%`;
  try {
    const row = db
      .prepare('SELECT COUNT(*) AS cnt FROM user_otps WHERE created_at LIKE ?')
      .get(todayPrefix) as { cnt?: number } | undefined;
    return Math.max(0, Number(row?.cnt || 0));
  } catch {
    return 0;
  }
}

export function getDailyEmailSentCount(): number {
  const setting = readDailyUsageSetting();
  const otpTableCount = countTodayOtpRows();
  return Math.max(setting.count, otpTableCount);
}

export function isDailyQuotaMarkedExhausted(): boolean {
  return readDailyUsageSetting().exhausted;
}

export function markDailyOtpQuotaExhausted(): void {
  const current = readDailyUsageSetting();
  const next: DailyOtpUsage = {
    date: todayUtcKey(),
    count: Math.max(current.count, countTodayOtpRows(), getDailyOtpLimit()),
    exhausted: true
  };
  writeDailyUsageSetting(next);
}

function incrementDailyQuota(): void {
  const current = readDailyUsageSetting();
  const nextCount = Math.max(current.count, countTodayOtpRows()) + 1;
  const limit = getDailyOtpLimit();
  writeDailyUsageSetting({
    date: todayUtcKey(),
    count: nextCount,
    exhausted: current.exhausted || nextCount >= limit
  });
}

export function isDailyOtpQuotaExceeded(): boolean {
  const current = readDailyUsageSetting();
  if (current.exhausted) return true;
  return Math.max(current.count, countTodayOtpRows()) >= getDailyOtpLimit();
}

export function isProviderQuotaError(err: unknown): boolean {
  const msg = String((err as { message?: string; response?: string })?.response || '') +
    ' ' +
    String((err as { message?: string })?.message || '');
  const code = String((err as { responseCode?: number | string })?.responseCode || '');
  const hasQuotaCode = /\b(450|452|550|554)\b/.test(code) || /\b(450|452|550|554)\b/.test(msg);
  const hasQuotaPhrase = /(daily|quota|limit exceeded|sending limit|5\.4\.5|exceeded.*limit|too many.*emails)/i.test(msg);
  return hasQuotaCode && hasQuotaPhrase;
}

function isProviderAuthOrLimitError(err: unknown): boolean {
  if (isProviderQuotaError(err)) return true;
  const msg = String((err as { message?: string; response?: string })?.response || '') +
    ' ' +
    String((err as { message?: string })?.message || '');
  return /(EAUTH|535|534|Invalid login|authentication failed|quota|limit|rate|ENETUNREACH|ETIMEDOUT|ECONNREFUSED)/i.test(msg);
}

export function getVerificationStatus(emailForToken?: string, purpose: OtpPurpose = 'signup'): VerificationStatusPayload {
  const dailyLimit = getDailyOtpLimit();
  const dailyUsed = getDailyEmailSentCount();
  const smtpConfigured = isSmtpConfigured();
  const backupSmtpConfigured = isBackupSmtpConfigured();
  const limitReached = isDailyOtpQuotaExceeded();
  const remaining = limitReached ? 0 : Math.max(0, dailyLimit - dailyUsed);
  const mode: 'otp' | 'verification_link' =
    !smtpConfigured || limitReached ? 'verification_link' : 'otp';

  return {
    mode,
    smtpConfigured,
    backupSmtpConfigured,
    limitReached,
    dailyUsed,
    dailyLimit,
    remaining,
    ...(mode === 'verification_link' ? { linkModeToken: issueLinkModeToken(emailForToken, purpose) } : {})
  };
}

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function resolvePublicBaseUrl(req: Request): string {
  const configured = (process.env.APP_URL || '').trim().replace(/\/+$/, '');
  if (configured && /^https?:\/\//i.test(configured)) {
    return configured;
  }
  const protoHeader = String(req.get('x-forwarded-proto') || req.protocol || 'https').split(',')[0].trim();
  const proto = protoHeader === 'http' ? 'http' : 'https';
  const rawHost = String(req.get('x-forwarded-host') || req.get('host') || 'localhost:3000').split(',')[0].trim();
  const safeHost = /^[a-zA-Z0-9.-]+(:\d{1,5})?$/.test(rawHost) ? rawHost : 'localhost:3000';
  return `${proto}://${safeHost}`;
}

export async function sendTransactionalEmail(params: {
  to: string;
  subject: string;
  text: string;
  html: string;
  countsTowardOtpQuota?: boolean;
}): Promise<
  | { ok: true; messageId: string; provider: 'primary' | 'backup' }
  | { ok: false; reason: 'smtp_unconfigured' | 'quota_exceeded' | 'send_failed'; error?: string }
> {
  const primary = readSmtpConfig('SMTP');
  const backup = readSmtpConfig('SMTP_2');
  const configs = [primary, backup].filter((c): c is SmtpConfig => Boolean(c));

  if (configs.length === 0) {
    return { ok: false, reason: 'smtp_unconfigured' };
  }
  if (params.countsTowardOtpQuota && isDailyOtpQuotaExceeded()) {
    return { ok: false, reason: 'quota_exceeded' };
  }

  let sawQuotaError = false;
  let lastError = '';

  for (let i = 0; i < configs.length; i++) {
    const cfg = configs[i];
    try {
      const transporter = createStandardTransporter(cfg);
      const info = await transporter.sendMail({
        from: cfg.from,
        to: params.to,
        subject: params.subject,
        text: params.text,
        html: params.html
      });
      if (params.countsTowardOtpQuota) {
        incrementDailyQuota();
      }
      return { ok: true, messageId: String(info.messageId || ''), provider: cfg.label };
    } catch (err) {
      lastError = err instanceof Error ? err.message : 'SMTP delivery error';
      if (isProviderQuotaError(err)) {
        sawQuotaError = true;
      }
      const hasFallback = i < configs.length - 1;
      // Retry on backup SMTP automatically when primary hits quota, auth, or network failure
      if (hasFallback && isProviderAuthOrLimitError(err)) {
        continue;
      }
      break;
    }
  }

  if (sawQuotaError && params.countsTowardOtpQuota) {
    markDailyOtpQuotaExhausted();
    return { ok: false, reason: 'quota_exceeded', error: lastError };
  }
  return {
    ok: false,
    reason: sawQuotaError ? 'quota_exceeded' : 'send_failed',
    error: lastError || 'SMTP delivery error'
  };
}

// ---------- REAL HTML EMAIL TEMPLATES (ALL 4 FLOWS) ----------

function wrapEmailLayout(title: string, bodyHtml: string): string {
  return `
    <div style="font-family:Inter,system-ui,-apple-system,Arial,sans-serif;background:#f8fafc;padding:28px 16px;">
      <div style="max-width:480px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:16px;overflow:hidden;box-shadow:0 4px 16px rgba(15,23,42,0.06);">
        <div style="background:linear-gradient(135deg,#2563eb,#4f46e5);padding:20px 24px;color:#ffffff;">
          <div style="font-size:16px;font-weight:800;letter-spacing:-0.01em;">LiveConnect</div>
          <div style="font-size:12px;opacity:0.9;margin-top:2px;">${escapeHtml(title)}</div>
        </div>
        <div style="padding:24px;color:#0f172a;font-size:14px;line-height:1.55;">
          ${bodyHtml}
        </div>
        <div style="padding:14px 24px;background:#f8fafc;border-top:1px solid #e2e8f0;font-size:11px;color:#64748b;">
          If you did not request this email, you can safely ignore it. Never share your verification codes with anyone.
        </div>
      </div>
    </div>
  `;
}

function renderCodeBox(otpCode: string): string {
  const safeCode = escapeHtml(otpCode);
  return `<div style="margin:20px 0;padding:16px;background:#eff6ff;border:1px solid #bfdbfe;border-radius:12px;text-align:center;font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:30px;font-weight:800;letter-spacing:8px;color:#1d4ed8;">${safeCode}</div>`;
}

export function buildOtpEmailHtml(otpCode: string, expiresMinutes: number, verifyUrl?: string): string {
  const safeUrl = verifyUrl ? escapeHtml(verifyUrl) : undefined;
  return wrapEmailLayout(
    'Email Verification',
    `
      <p style="margin:0 0 8px;">Use this 6-digit verification code to verify your email address and finish creating your LiveConnect account:</p>
      ${renderCodeBox(otpCode)}
      ${
        safeUrl
          ? `<p style="margin:16px 0;text-align:center;"><a href="${safeUrl}" style="display:inline-block;padding:12px 22px;background:#2563eb;color:#ffffff;text-decoration:none;font-weight:700;border-radius:10px;font-size:13px;">Verify Email Address</a></p>`
          : ''
      }
      <p style="margin:12px 0 0;font-size:12px;color:#475569;">This code expires in <strong>${expiresMinutes} minutes</strong>.</p>
    `
  );
}

export function buildStepUpOtpEmailHtml(otpCode: string, expiresMinutes: number, actionLabel?: string): string {
  const safeAction = escapeHtml(actionLabel || 'sensitive account change');
  return wrapEmailLayout(
    'Security Identity Confirmation',
    `
      <p style="margin:0 0 8px;">We received a request to perform a <strong>${safeAction}</strong> on your LiveConnect account.</p>
      <p style="margin:0 0 8px;">Enter this 6-digit confirmation code to prove it&apos;s you:</p>
      ${renderCodeBox(otpCode)}
      <p style="margin:12px 0 0;font-size:12px;color:#475569;">This code expires in <strong>${expiresMinutes} minutes</strong>. Only 5 attempts are allowed.</p>
    `
  );
}

export function buildTwoStepOtpEmailHtml(otpCode: string, expiresMinutes: number): string {
  return wrapEmailLayout(
    'Two-Step Sign-In Verification',
    `
      <p style="margin:0 0 8px;">Enter this 6-digit verification code to complete signing in to your LiveConnect account:</p>
      ${renderCodeBox(otpCode)}
      <p style="margin:12px 0 0;font-size:12px;color:#475569;">This code expires in <strong>${expiresMinutes} minutes</strong>. If you did not try to sign in, change your password right away.</p>
    `
  );
}

export function buildVerificationLinkEmailHtml(
  title: string,
  description: string,
  buttonLabel: string,
  url: string,
  expiresMinutes: number
): string {
  const safeDesc = escapeHtml(description);
  const safeLabel = escapeHtml(buttonLabel);
  const safeUrl = escapeHtml(url);
  return wrapEmailLayout(
    title,
    `
      <p style="margin:0 0 16px;">${safeDesc}</p>
      <div style="margin:20px 0;text-align:center;">
        <a href="${safeUrl}" style="display:inline-block;padding:12px 24px;background:#2563eb;color:#ffffff;text-decoration:none;font-weight:700;border-radius:10px;font-size:14px;">${safeLabel}</a>
      </div>
      <p style="margin:12px 0 0;font-size:12px;color:#475569;">This link expires in <strong>${expiresMinutes} minutes</strong>.</p>
    `
  );
}

export function buildPasswordResetEmailHtml(otpCode: string, resetUrl: string, expiresMinutes: number): string {
  const safeUrl = escapeHtml(resetUrl);
  return wrapEmailLayout(
    'Password Reset Request',
    `
      <p style="margin:0 0 8px;">Use the 6-digit reset code below or click the reset button to choose a new LiveConnect password:</p>
      ${otpCode ? renderCodeBox(otpCode) : ''}
      <div style="margin:18px 0;text-align:center;">
        <a href="${safeUrl}" style="display:inline-block;padding:12px 24px;background:#2563eb;color:#ffffff;text-decoration:none;font-weight:700;border-radius:10px;font-size:13px;">Reset Password</a>
      </div>
      <p style="margin:12px 0 0;font-size:12px;color:#475569;">This code and link expire in <strong>${expiresMinutes} minutes</strong>.</p>
    `
  );
}
