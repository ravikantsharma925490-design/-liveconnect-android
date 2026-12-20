package com.example.moderation

import com.example.data.model.AdminConstants
import com.example.data.model.EmailNotificationPreview
import com.example.data.model.NotificationType
import java.time.Instant
import java.time.temporal.ChronoUnit

data class StrikeOutcome(
    val actionType: String,
    val statusApplied: String,
    val strikeNumber: Int,
    val durationDays: Int?,
    val banUntil: String?,
    val restrictedUntil: String?,
    val scheduledDeletionAt: String?,
    val notificationType: NotificationType,
    val badge: String,
    val severity: String
)

/**
 * Instagram-style strike ladder & branded HTML email generator (mirrors server moderationService.ts).
 */
object ModerationService {

    fun computeOutcome(
        requestedAction: String,
        currentStrikes: Int,
        ruleBroken: String,
        customDurationDays: Int? = null
    ): StrikeOutcome {
        val now = Instant.now()
        val isZeroTolerance = ruleBroken in AdminConstants.SERIOUS_VIOLATION_RULES
        val effectiveAction = when {
            requestedAction == "restore" -> "restore"
            isZeroTolerance -> "permanent_ban"
            requestedAction == "auto_strike" -> when (currentStrikes + 1) {
                1 -> "warn"
                2 -> "restrict"
                3 -> "suspend"
                else -> "permanent_ban"
            }
            else -> requestedAction
        }

        return when (effectiveAction) {
            "restore" -> StrikeOutcome(
                actionType = "restore",
                statusApplied = "active",
                strikeNumber = currentStrikes,
                durationDays = null,
                banUntil = null,
                restrictedUntil = null,
                scheduledDeletionAt = null,
                notificationType = NotificationType.ACCOUNT_RESTORED,
                badge = "Account Restored",
                severity = "info"
            )
            "warn" -> StrikeOutcome(
                actionType = "warn",
                statusApplied = "active",
                strikeNumber = maxOf(1, currentStrikes + 1),
                durationDays = null,
                banUntil = null,
                restrictedUntil = null,
                scheduledDeletionAt = null,
                notificationType = NotificationType.ACCOUNT_WARNING,
                badge = "Strike 1 · Warning",
                severity = "low"
            )
            "restrict" -> {
                val days = (customDurationDays ?: 3).coerceIn(1, 30)
                val until = now.plus(days.toLong(), ChronoUnit.DAYS).toString()
                StrikeOutcome(
                    actionType = "restrict",
                    statusApplied = "restricted",
                    strikeNumber = maxOf(2, currentStrikes + 1),
                    durationDays = days,
                    banUntil = null,
                    restrictedUntil = until,
                    scheduledDeletionAt = null,
                    notificationType = NotificationType.ACCOUNT_RESTRICTED,
                    badge = "Strike 2 · Restricted",
                    severity = "medium"
                )
            }
            "suspend" -> {
                val days = (customDurationDays ?: 7).coerceIn(1, 90)
                val until = now.plus(days.toLong(), ChronoUnit.DAYS).toString()
                StrikeOutcome(
                    actionType = "suspend",
                    statusApplied = "suspended",
                    strikeNumber = maxOf(3, currentStrikes + 1),
                    durationDays = days,
                    banUntil = until,
                    restrictedUntil = null,
                    scheduledDeletionAt = null,
                    notificationType = NotificationType.ACCOUNT_SUSPENDED,
                    badge = "Strike 3 · Temporary Suspension",
                    severity = "high"
                )
            }
            else -> {
                val delAt = now.plus(AdminConstants.PERMANENT_BAN_DELETE_DAYS, ChronoUnit.DAYS).toString()
                StrikeOutcome(
                    actionType = if (requestedAction == "ban") "ban" else "permanent_ban",
                    statusApplied = "disabled",
                    strikeNumber = maxOf(4, currentStrikes + 1),
                    durationDays = null,
                    banUntil = null,
                    restrictedUntil = null,
                    scheduledDeletionAt = delAt,
                    notificationType = NotificationType.ACCOUNT_DISABLED,
                    badge = "Permanent Ban · Disabled",
                    severity = "critical"
                )
            }
        }
    }

    fun ruleLabel(ruleKey: String): String =
        AdminConstants.RULE_LABELS[ruleKey] ?: ruleKey.replace('_', ' ').replaceFirstChar { it.uppercase() }

    fun buildModerationEmail(
        toEmail: String,
        displayName: String,
        outcome: StrikeOutcome,
        ruleKey: String,
        reason: String
    ): EmailNotificationPreview {
        val ruleText = ruleLabel(ruleKey)
        val endLine = outcome.banUntil?.let { "Ends on: ${it.take(10)}" }
            ?: outcome.restrictedUntil?.let { "Restriction ends on: ${it.take(10)}" }
            ?: outcome.scheduledDeletionAt?.let { "Scheduled deletion (unless appealed): ${it.take(10)}" }
            ?: "No active expiration date."
        val color = when (outcome.severity) {
            "critical" -> "#DC2626"
            "high" -> "#EA580C"
            "medium" -> "#D97706"
            "info" -> "#10B981"
            else -> "#2563EB"
        }
        val subject = "LiveConnect Notice: ${outcome.badge}"
        val html = """
            <!doctype html>
            <html>
            <body style="font-family:Arial,sans-serif;background:#0A0F1E;color:#F1F5F9;padding:24px;">
              <div style="max-width:560px;margin:0 auto;background:#111827;border:1px solid #1F2937;border-radius:16px;padding:24px;">
                <h2 style="margin:0 0 12px;color:#22D3EE;">LiveConnect Safety Team</h2>
                <span style="display:inline-block;background:$color;color:#fff;padding:6px 12px;border-radius:999px;font-weight:bold;font-size:13px;">${escapeHtml(outcome.badge)}</span>
                <p style="margin-top:16px;">Hi ${escapeHtml(displayName)},</p>
                <p><strong>Rule broken:</strong> ${escapeHtml(ruleText)}</p>
                <p><strong>Reason:</strong> ${escapeHtml(reason)}</p>
                <p><strong>Timeline:</strong> ${escapeHtml(endLine)}</p>
                <p style="color:#94A3B8;font-size:13px;">If you believe this decision was a mistake, open LiveConnect and use <strong>Appeal / Request Review</strong> on the Account Status or Banned screen. Only one pending appeal is allowed at a time.</p>
              </div>
            </body>
            </html>
        """.trimIndent()
        return EmailNotificationPreview(
            toEmail = toEmail,
            subject = subject,
            badge = outcome.badge,
            htmlBody = html
        )
    }

    fun buildAppealEmail(
        toEmail: String,
        displayName: String,
        approved: Boolean,
        adminNote: String
    ): EmailNotificationPreview {
        val badge = if (approved) "Appeal Approved · Account Restored" else "Appeal Rejected"
        val color = if (approved) "#10B981" else "#DC2626"
        val subject = "LiveConnect Appeal Update: $badge"
        val html = """
            <!doctype html>
            <html>
            <body style="font-family:Arial,sans-serif;background:#0A0F1E;color:#F1F5F9;padding:24px;">
              <div style="max-width:560px;margin:0 auto;background:#111827;border:1px solid #1F2937;border-radius:16px;padding:24px;">
                <h2 style="margin:0 0 12px;color:#22D3EE;">LiveConnect Appeals</h2>
                <span style="display:inline-block;background:$color;color:#fff;padding:6px 12px;border-radius:999px;font-weight:bold;font-size:13px;">${escapeHtml(badge)}</span>
                <p style="margin-top:16px;">Hi ${escapeHtml(displayName)},</p>
                <p>${if (approved) "Your account has been restored and your strike count decreased by 1." else "Your appeal was reviewed and could not be approved at this time."}</p>
                ${if (adminNote.isNotBlank()) "<p><strong>Admin note:</strong> ${escapeHtml(adminNote)}</p>" else ""}
              </div>
            </body>
            </html>
        """.trimIndent()
        return EmailNotificationPreview(toEmail, subject, badge, html)
    }

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}
