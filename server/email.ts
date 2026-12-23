import nodemailer from 'nodemailer';
import type { Request } from 'express';
import { db } from './db';

export function isSmtpConfigured(): boolean {
  return Boolean(
    process.env.SMTP_HOST?.trim() &&
      process.env.SMTP_USER?.trim() &&
      process.env.SMTP_PASS?.trim()
  );
}

export function getDailyOtpLimit(): number {
  const parsed = Number(process.env.SMTP_DAILY_OTP_LIMIT || 250);
  return Number.isFinite(parsed) && parsed > 0 ? Math.floor(parsed) : 250;
}

function todayUtcKey(): string {
  return new Date().toISOString().slice(0, 10);
}

export function getDailyEmailSentCount(): number {
  const row = db
    .prepare('SELECT count FROM email_daily_quota WHERE date_key = ?')
    .get(todayUtcKey()) as { count: number } | undefined;
  return Number(row?.count || 0);
}

export function isDailyOtpQuotaExceeded(): boolean {
  return getDailyEmailSentCount() >= getDailyOtpLimit();
}

function incrementDailyQuota(): void {
  db.prepare(
    `INSERT INTO email_daily_quota (date_key, count)
     VALUES (?, 1)
     ON CONFLICT(date_key) DO UPDATE SET count = count + 1`
  ).run(todayUtcKey());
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
  | { ok: true; messageId: string }
  | { ok: false; reason: 'smtp_unconfigured' | 'quota_exceeded' | 'send_failed'; error?: string }
> {
  if (!isSmtpConfigured()) {
    return { ok: false, reason: 'smtp_unconfigured' };
  }
  if (params.countsTowardOtpQuota && isDailyOtpQuotaExceeded()) {
    return { ok: false, reason: 'quota_exceeded' };
  }

  const host = process.env.SMTP_HOST!.trim();
  const port = Number(process.env.SMTP_PORT || 587);
  const user = process.env.SMTP_USER!.trim();
  const pass = process.env.SMTP_PASS!.trim();
  const from = (process.env.SMTP_FROM || user || 'no-reply@liveconnect.app').trim();

  try {
    const transporter = nodemailer.createTransport({
      host,
      port: Number.isFinite(port) && port > 0 ? port : 587,
      secure: port === 465,
      auth: { user, pass },
      disableFileAccess: true,
      disableUrlAccess: true
    });
    const info = await transporter.sendMail({
      from,
      to: params.to,
      subject: params.subject,
      text: params.text,
      html: params.html
    });
    if (params.countsTowardOtpQuota) {
      incrementDailyQuota();
    }
    return { ok: true, messageId: String(info.messageId || '') };
  } catch (err) {
    return {
      ok: false,
      reason: 'send_failed',
      error: err instanceof Error ? err.message : 'SMTP delivery error'
    };
  }
}

export function buildOtpEmailHtml(otpCode: string, expiresMinutes: number, verifyUrl?: string): string {
  const safeCode = escapeHtml(otpCode);
  const safeUrl = verifyUrl ? escapeHtml(verifyUrl) : undefined;
  return `
    <div style="font-family:Inter,Arial,sans-serif;background:#03050c;color:#e2e8f0;padding:24px;border-radius:12px;max-width:480px;margin:0 auto;">
      <h2 style="margin:0 0 12px;color:#ffffff;">LiveConnect Verification Code</h2>
      <p style="font-size:14px;line-height:1.5;color:#cbd5e1;">Use this 6-digit verification code to complete your LiveConnect registration:</p>
      <div style="margin:20px 0;padding:16px;background:#0f172a;border:1px solid #1e293b;border-radius:10px;text-align:center;font-size:28px;font-weight:700;letter-spacing:8px;color:#60a5fa;">
        ${safeCode}
      </div>
      ${
        safeUrl
          ? `<p style="font-size:13px;color:#94a3b8;">Or click directly: <a href="${safeUrl}" style="color:#60a5fa;">Verify Email Address</a></p>`
          : ''
      }
      <p style="font-size:12px;color:#94a3b8;margin-top:16px;">This code expires in ${expiresMinutes} minutes. If you did not request this, ignore this email.</p>
    </div>
  `;
}

export function buildPasswordResetEmailHtml(otpCode: string, resetUrl: string, expiresMinutes: number): string {
  const safeCode = escapeHtml(otpCode);
  const safeUrl = escapeHtml(resetUrl);
  return `
    <div style="font-family:Inter,Arial,sans-serif;background:#03050c;color:#e2e8f0;padding:24px;border-radius:12px;max-width:480px;margin:0 auto;">
      <h2 style="margin:0 0 12px;color:#ffffff;">Reset Your LiveConnect Password</h2>
      <p style="font-size:14px;line-height:1.5;color:#cbd5e1;">Use the 6-digit reset code below or click the reset link to set a new password:</p>
      <div style="margin:18px 0;padding:14px;background:#0f172a;border:1px solid #1e293b;border-radius:10px;text-align:center;font-size:26px;font-weight:700;letter-spacing:7px;color:#60a5fa;">
        ${safeCode}
      </div>
      <div style="margin:18px 0;text-align:center;">
        <a href="${safeUrl}" style="display:inline-block;padding:12px 22px;background:#2563eb;color:#ffffff;text-decoration:none;font-weight:600;border-radius:10px;">
          Reset Password
        </a>
      </div>
      <p style="font-size:12px;color:#94a3b8;">This code and link expire in ${expiresMinutes} minutes. If you did not ask to reset your password, you can safely ignore this message.</p>
    </div>
  `;
}
