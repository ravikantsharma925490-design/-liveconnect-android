package com.example.data.model

import androidx.compose.runtime.Immutable

object AdminConstants {
    // Exact super admin email matching firestore.rules line 60
    const val SUPER_ADMIN_EMAIL = "ravikantsharma92547@gmail.com"
    const val PIN_LENGTH = 6
    const val PIN_MAX_ATTEMPTS = 5
    const val PIN_LOCK_DURATION_MINUTES = 15L
    const val ADMIN_IDLE_TIMEOUT_MINUTES = 15L
    const val PERMANENT_BAN_DELETE_DAYS = 30L
    const val OFFICIAL_CHAT_ID = "liveconnect_official"

    val RULE_LABELS: Map<String, String> = linkedMapOf(
        "harassment_bullying" to "Harassment or Bullying",
        "spam_unsolicited" to "Spam & Unsolicited Messaging",
        "impersonation" to "Impersonation or Fake Identity",
        "hate_speech" to "Hate Speech or Discrimination",
        "nudity_explicit" to "Nudity or Explicit Content",
        "harmful_misinformation" to "Harmful Misinformation",
        "community_guidelines" to "Community Guidelines Violation",
        "child_safety" to "Child Sexual Exploitation or Abuse",
        "terrorism_extremism" to "Terrorism & Violent Extremism",
        "financial_scam" to "Financial Scam or Fraud",
        "credible_threats" to "Credible Threats of Violence"
    )

    val SERIOUS_VIOLATION_RULES: Set<String> = setOf(
        "child_safety",
        "terrorism_extremism",
        "financial_scam",
        "credible_threats"
    )

    val REPORT_STATUSES = listOf("pending", "under_review", "resolved", "dismissed")
    val TICKET_STATUSES = listOf("open", "answered", "closed")
    val TICKET_CATEGORIES = listOf("general", "account", "bug", "safety", "appeal_help", "billing")
    val ACCOUNT_STATUSES = listOf("active", "restricted", "suspended", "disabled", "deactivated")
    val MODERATION_ACTIONS = listOf("warn", "restrict", "suspend", "ban", "permanent_ban", "restore", "auto_strike")
}

enum class AdminRole(val wire: String, val label: String) {
    SUPER_ADMIN("super_admin", "Super Admin"),
    MODERATOR("moderator", "Moderator"),
    SUPPORT("support", "Support"),
    NONE("none", "User");

    companion object {
        fun fromWire(value: String?): AdminRole =
            entries.firstOrNull { it.wire == value } ?: NONE
    }
}

/**
 * Exact 12 Admin Panel tabs in exact required order with role permissions.
 */
enum class AdminTab(
    val label: String,
    val allowedRoles: Set<AdminRole>
) {
    DASHBOARD("Dashboard", setOf(AdminRole.SUPER_ADMIN)),
    USERS("Users", setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR, AdminRole.SUPPORT)),
    REPORTS("Reports", setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)),
    FAMILIES("Families", setOf(AdminRole.SUPER_ADMIN)),
    BAN_APPEALS("Ban Appeals", setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)),
    SUPPORT_TICKETS("Support Tickets", setOf(AdminRole.SUPER_ADMIN, AdminRole.SUPPORT)),
    VERIFICATION_REQUESTS("Verification Requests", setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)),
    OFFICIAL_CHAT("Official Chat", setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)),
    BANNED_WORDS("Banned Words", setOf(AdminRole.SUPER_ADMIN)),
    ADMIN_ROLES("Admin Roles", setOf(AdminRole.SUPER_ADMIN)),
    ACTIVITY_LOGS("Activity Logs", setOf(AdminRole.SUPER_ADMIN)),
    SETTINGS_PIN("Settings & PIN", setOf(AdminRole.SUPER_ADMIN));

    fun isVisibleFor(role: AdminRole): Boolean = role in allowedRoles

    companion object {
        fun tabsFor(role: AdminRole): List<AdminTab> = entries.filter { it.isVisibleFor(role) }
    }
}

@Immutable
data class AdminDashboardStats(
    val totalUsers: Int = 0,
    val newUsersToday: Int = 0,
    val onlineNow: Int = 0,
    val activeAccounts: Int = 0,
    val restrictedAccounts: Int = 0,
    val suspendedAccounts: Int = 0,
    val disabledAccounts: Int = 0,
    val totalMessages: Int = 0,
    val callsToday: Int = 0,
    val totalFamilies: Int = 0,
    val openReports: Int = 0,
    val pendingAppeals: Int = 0,
    val pendingVerifications: Int = 0,
    val openTickets: Int = 0,
    val signupsSeries: List<Pair<String, Int>> = emptyList(),
    val activitySeries: List<Pair<String, Int>> = emptyList()
)

@Immutable
data class AdminUserSummary(
    val id: String,
    val email: String,
    val username: String,
    val displayName: String,
    val country: String = "",
    val status: String = "active",
    val adminRole: String = "none",
    val strikeCount: Int = 0,
    val isVerified: Boolean = false,
    val isOnline: Boolean = false,
    val banReason: String? = null,
    val banUntil: String? = null,
    val scheduledDeletionAt: String? = null,
    val createdAt: String = ""
)

@Immutable
data class AdminWarningRecord(
    val id: String,
    val reason: String,
    val ruleBroken: String,
    val adminId: String,
    val createdAt: String
)

@Immutable
data class AdminBanRecord(
    val id: String,
    val actionType: String,
    val statusApplied: String,
    val reason: String,
    val ruleBroken: String,
    val strikeNumber: Int,
    val durationDays: Int?,
    val banUntil: String?,
    val isActive: Boolean,
    val createdAt: String
)

@Immutable
data class AdminUserDetail(
    val user: AdminUserSummary,
    val followersCount: Int = 0,
    val followingCount: Int = 0,
    val familiesCount: Int = 0,
    val deviceCount: Int = 0,
    val reportsAgainstCount: Int = 0,
    val warnings: List<AdminWarningRecord> = emptyList(),
    val bans: List<AdminBanRecord> = emptyList(),
    val devices: List<String> = emptyList(),
    val familyNames: List<String> = emptyList()
)

@Immutable
data class AdminReportItem(
    val id: String,
    val reporterId: String,
    val reportedUserId: String,
    val reportedUsername: String,
    val reportedDisplayName: String,
    val category: String,
    val details: String,
    val source: String,
    val targetType: String,
    val conversationId: String? = null,
    val familyId: String? = null,
    val familyName: String? = null,
    val reportedMessageId: String? = null,
    val reportedMessageContent: String? = null,
    val reportedMessageMediaUrl: String? = null,
    val status: String,
    val adminId: String? = null,
    val adminNote: String? = null,
    val createdAt: String
)

@Immutable
data class AdminFamilyItem(
    val id: String,
    val name: String,
    val ownerId: String,
    val memberCount: Int,
    val isSuspended: Boolean,
    val suspendedReason: String,
    val reportsCount: Int,
    val joinApprovalRequired: Boolean,
    val onlyAdminsCanSend: Boolean,
    val createdAt: String
)

@Immutable
data class AdminAppealItem(
    val id: String,
    val userId: String,
    val userDisplayName: String,
    val userEmail: String,
    val banId: String?,
    val originalReason: String,
    val originalRule: String,
    val reason: String,
    val status: String,
    val adminNote: String?,
    val decisionDueAt: String,
    val createdAt: String
)

@Immutable
data class SupportTicketReply(
    val id: String,
    val ticketId: String,
    val senderId: String,
    val senderRole: String,
    val senderName: String,
    val message: String,
    val createdAt: String
)

@Immutable
data class SupportTicketItem(
    val id: String,
    val userId: String,
    val userEmail: String,
    val username: String,
    val displayName: String,
    val category: String,
    val subject: String,
    val message: String,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val replies: List<SupportTicketReply> = emptyList()
)

@Immutable
data class AdminVerificationItem(
    val id: String,
    val userId: String,
    val username: String,
    val fullName: String,
    val reason: String,
    val link: String?,
    val status: String,
    val rejectionReason: String?,
    val createdAt: String
)

@Immutable
data class OfficialMessageItem(
    val id: String,
    val text: String,
    val imageUrl: String? = null,
    val senderId: String,
    val senderRole: String,
    val isDeleted: Boolean = false,
    val createdAt: String,
    val updatedAt: String,
    val senderEmail: String = "",
    val deliveredCount: Int = 0
)

@Immutable
data class AnnouncementItem(
    val id: String,
    val title: String,
    val message: String,
    val createdAt: String,
    val createdBy: String = "",
    val createdByEmail: String = ""
)

@Immutable
data class OfficialSocialHandle(
    val platform: String,
    val label: String,
    val handle: String,
    val url: String
)

fun defaultOfficialSocialHandles(): List<OfficialSocialHandle> = listOf(
    OfficialSocialHandle("instagram", "Instagram", "@liveconnectapp", "https://instagram.com/liveconnectapp"),
    OfficialSocialHandle("youtube", "YouTube", "@LiveConnectOfficial", "https://youtube.com/@LiveConnectOfficial"),
    OfficialSocialHandle("twitter", "X (Twitter)", "@liveconnect", "https://x.com/liveconnect"),
    OfficialSocialHandle("telegram", "Telegram", "t.me/liveconnect", "https://t.me/liveconnect"),
    OfficialSocialHandle("website", "Website", "liveconnect.app", "https://liveconnect.app")
)

@Immutable
data class BannedWordItem(
    val id: String,
    val word: String,
    val matchMode: String, // substring | exact
    val action: String, // block | flag
    val createdAt: String
)

@Immutable
data class BannedIdentifierItem(
    val id: String,
    val identifierType: String, // email | phone_hash | device_id
    val identifierValue: String,
    val userId: String,
    val createdAt: String
)

@Immutable
data class AdminRoleItem(
    val userId: String,
    val email: String,
    val username: String,
    val displayName: String,
    val adminRole: String
)

@Immutable
data class AuditLogItem(
    val id: String,
    val adminId: String,
    val targetUserId: String,
    val action: String,
    val reason: String,
    val detailsJson: String?,
    val createdAt: String
)

@Immutable
data class AccountModerationStatus(
    val status: String = "active",
    val strikeCount: Int = 0,
    val ruleBroken: String? = null,
    val banReason: String? = null,
    val banUntil: String? = null,
    val restrictedUntil: String? = null,
    val scheduledDeletionAt: String? = null,
    val warnings: List<AdminWarningRecord> = emptyList(),
    val latestAppeal: AdminAppealItem? = null
) {
    val isBlockedAtLogin: Boolean get() = status == "suspended" || status == "disabled"
    val isRestricted: Boolean get() = status == "restricted"
    val canAppeal: Boolean get() = (status == "restricted" || status == "suspended" || status == "disabled") && latestAppeal?.status != "pending"
}

@Immutable
data class EmailNotificationPreview(
    val toEmail: String,
    val subject: String,
    val badge: String,
    val htmlBody: String
)
