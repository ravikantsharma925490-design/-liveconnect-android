package com.example.data.model

import androidx.compose.runtime.Immutable

object FamilyConstants {
    const val FAMILY_MAX_MEMBERS = 5000
    const val FAMILY_MAX_INVITE_BATCH = 10
    const val FAMILY_MAX_DAILY_INVITES = 50
    const val FAMILY_MAX_PINNED_MESSAGES = 3
    const val FAMILY_LARGE_THRESHOLD = 50
    const val FAMILY_MEMBERS_PAGE_SIZE = 30
    const val FAMILY_MESSAGES_PAGE_SIZE = 50

    val FAMILY_RELATION_PRESETS = listOf(
        "Papa", "Maa", "Bhai", "Behen",
        "Dada", "Dadi", "Nana", "Nani",
        "Chacha", "Chachi", "Mama", "Mami",
        "Beta", "Beti", "Pati", "Patni", "Other"
    )

    val FAMILY_QUICK_REACTIONS = listOf("❤️", "👍", "😂", "🙏", "🔥", "🎉", "😮", "😢")

    val FAMILY_MUTE_OPTIONS = listOf(
        MuteDuration.ONE_HOUR,
        MuteDuration.EIGHT_HOURS,
        MuteDuration.ONE_WEEK,
        MuteDuration.ALWAYS,
        MuteDuration.OFF
    )

    const val INVITE_BASE_URL = "https://live-connect-qh01.onrender.com/?joinFamily="
}

@Immutable
data class FamilyReportOption(
    val key: String,
    val label: String,
    val description: String
)

val FAMILY_REPORT_OPTIONS = listOf(
    FamilyReportOption("spam", "Spam", "Unsolicited promotions, links, or repeated junk messages."),
    FamilyReportOption("abuse_harassment", "Abuse / Harassment", "Bullying, insults, intimidation, or targeted harassment."),
    FamilyReportOption("hate_speech", "Hate Speech", "Slurs, discrimination, or attacks on protected groups."),
    FamilyReportOption("inappropriate_photo", "Inappropriate Photo", "Explicit, graphic, or unsafe family photo or media."),
    FamilyReportOption("impersonation", "Impersonation", "Pretending to be another person, family, or official account."),
    FamilyReportOption("scam", "Scam", "Fraud, phishing links, fake giveaways, or money requests."),
    FamilyReportOption("violence_threats", "Violence or Threats", "Threats of physical harm, self-harm, or violent content."),
    FamilyReportOption("child_safety", "Child Safety", "Any content endangering or exploiting minors."),
    FamilyReportOption("underage", "Underage", "Account appears to belong to someone under 18."),
    FamilyReportOption("privacy_violation", "Privacy Violation", "Sharing private numbers, addresses, or personal data."),
    FamilyReportOption("other", "Other", "Another safety concern not listed above.")
)

fun extractFamilyInviteCode(raw: String): String? {
    val clean = raw.trim()
    if (clean.isEmpty()) return null
    Regex("[?&]joinFamily=([A-Za-z0-9_-]{4,64})").find(clean)?.groupValues?.getOrNull(1)?.let { return it }
    Regex("liveconnect://joinFamily/([A-Za-z0-9_-]{4,64})", RegexOption.IGNORE_CASE)
        .find(clean)?.groupValues?.getOrNull(1)?.let { return it }
    if (Regex("^[A-Za-z0-9_-]{4,64}$").matches(clean)) return clean
    return null
}

@Immutable
data class FamilySummary(
    val id: String,
    val name: String,
    val photoUrl: String? = null,
    val ownerId: String,
    val memberCount: Int = 1,
    val maxMembers: Int = FamilyConstants.FAMILY_MAX_MEMBERS,
    val joinApprovalRequired: Boolean = true,
    val onlyAdminsCanSend: Boolean = false,
    val inviteCode: String = "",
    val inviteLinkEnabled: Boolean = true,
    val pinnedMessageIds: List<String> = emptyList(),
    val lastMessageText: String = "",
    val lastMessageSenderName: String = "",
    val lastMessageAt: String = "",
    val unreadCount: Int = 0,
    val pendingRequestCount: Int = 0,
    val myRole: String = "member", // owner | admin | member
    val myStatus: String = "active", // active | pending | removed | left
    val myRelationTag: String? = null,
    val isMutedAlways: Boolean = false,
    val mutedUntil: String? = null,
    val isSuspended: Boolean = false,
    val suspendedReason: String = "",
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val isOwner: Boolean get() = myRole == "owner"
    val isAdminOrOwner: Boolean get() = myRole == "owner" || myRole == "admin"
    val isPending: Boolean get() = myStatus == "pending"
    val isMuted: Boolean
        get() {
            if (isMutedAlways) return true
            val u = mutedUntil ?: return false
            return runCatching {
                java.time.Instant.parse(u).isAfter(java.time.Instant.now())
            }.getOrDefault(false)
        }
    val inviteLink: String
        get() = if (inviteCode.isNotBlank()) "${FamilyConstants.INVITE_BASE_URL}$inviteCode" else ""
}

@Immutable
data class FamilyMember(
    val familyId: String,
    val userId: String,
    val role: String, // owner | admin | member
    val status: String, // active | pending | removed | left
    val relationTag: String? = null,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false,
    val isOnline: Boolean = false,
    val joinedAt: String = "",
    val removedAt: String? = null
)

@Immutable
data class FamilyJoinRequest(
    val familyId: String,
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val status: String,
    val inviteCode: String? = null,
    val createdAt: String = ""
)

@Immutable
data class FamilyInviteItem(
    val id: String,
    val familyId: String,
    val familyName: String,
    val familyPhotoUrl: String? = null,
    val inviterId: String,
    val inviterName: String,
    val inviteeId: String,
    val status: String,
    val createdAt: String = ""
)

@Immutable
data class FamilyMessage(
    val id: String,
    val familyId: String,
    val senderId: String,
    val senderName: String,
    val senderUsername: String = "",
    val senderAvatar: String? = null,
    val senderRole: String = "member",
    val senderRelationTag: String? = null,
    val senderIsVerified: Boolean = false,
    val type: String = "text", // text | image | voice | sticker | system | safe_checkin
    val content: String,
    val mediaUrl: String? = null,
    val mediaType: String? = null,
    val replyToMessageId: String? = null,
    val replyPreviewText: String? = null,
    val replySenderName: String? = null,
    val mentions: List<String> = emptyList(),
    val reactions: Map<String, List<String>> = emptyMap(),
    val isPinned: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedByRole: String? = null,
    val safeCheckInAt: String? = null,
    val bubbleStyle: String = "default",
    val seenCount: Int = 0,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val isSystem: Boolean get() = type == "system"
    val isSafeCheckIn: Boolean get() = type == "safe_checkin"
}
