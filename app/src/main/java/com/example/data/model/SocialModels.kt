package com.example.data.model

import androidx.compose.runtime.Immutable

/**
 * Follow relationship state from the perspective of the currently signed-in user.
 */
enum class FollowRelationState {
    None,
    Following,
    Requested,
    FollowBack,
    Mutual,
    BlockedByMe,
    BlockedByOther;

    val isFollowingOrMutual: Boolean
        get() = this == Following || this == Mutual

    val isBlocked: Boolean
        get() = this == BlockedByMe || this == BlockedByOther
}

/**
 * Reusable gate for Parts 4 and 5: messaging and calling are allowed ONLY
 * when both users follow each other (mutual follow) and neither has blocked the other.
 */
fun canChatOrCall(
    currentUserId: String?,
    targetUserId: String?,
    relation: FollowRelationState
): Boolean {
    if (currentUserId.isNullOrBlank() || targetUserId.isNullOrBlank()) return false
    if (currentUserId == targetUserId) return false
    return relation == FollowRelationState.Mutual
}

fun canChatOrCall(
    iFollowTarget: Boolean,
    targetFollowsMe: Boolean,
    isBlockedEitherWay: Boolean,
    isSelf: Boolean = false
): Boolean {
    if (isSelf || isBlockedEitherWay) return false
    return iFollowTarget && targetFollowsMe
}

@Immutable
data class SocialUserCard(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val bio: String = "",
    val country: String? = null,
    val region: String? = null,
    val city: String? = null,
    val gender: String? = null,
    val isVerified: Boolean = false,
    val isPrivate: Boolean = false,
    val findFriendsEnabled: Boolean = true,
    val isOnline: Boolean = false,
    val lastSeen: String = "",
    val createdAt: String = "",
    val followersCount: Int = 0,
    val followingCount: Int = 0,
    val relation: FollowRelationState = FollowRelationState.None,
    val isRecentlyJoined: Boolean = false,
    val mutualConnectionsCount: Int = 0,
    val sameLocationBoost: Boolean = false
)

@Immutable
data class FollowRequestItem(
    val requesterId: String,
    val targetId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false,
    val isOnline: Boolean = false,
    val createdAt: String = ""
)

@Immutable
data class BlockedUserItem(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false,
    val blockedAt: String = ""
)

@Immutable
data class ContactMatchItem(
    val id: String,
    val contactName: String,
    val phoneHash: String,
    val matchedUser: SocialUserCard? = null
) {
    val isOnApp: Boolean get() = matchedUser != null
}

@Immutable
data class FollowCounts(
    val followers: Int = 0,
    val following: Int = 0,
    val pendingIncomingRequests: Int = 0
)

@Immutable
data class VerificationRequestItem(
    val id: String,
    val userId: String,
    val fullName: String,
    val category: String,
    val reason: String,
    val link: String? = null,
    val status: String = "pending", // pending | approved | rejected
    val rejectionReason: String? = null,
    val reviewedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = ""
)

/**
 * Exact categories allowed by firestore.rules `isValidUserReport`.
 */
enum class ReportCategory(val key: String, val label: String) {
    SPAM("spam", "Spam"),
    HARASSMENT("harassment", "Harassment"),
    HATE_SPEECH("hate_speech", "Hate speech"),
    NUDITY_SEXUAL("nudity_sexual", "Nudity or sexual content"),
    IMPERSONATION("impersonation", "Impersonation"),
    SCAM_FRAUD("scam_fraud", "Scam or fraud"),
    VIOLENCE_THREATS("violence_threats", "Violence or threats"),
    PRIVACY_VIOLATION("privacy_violation", "Privacy violation"),
    ABUSIVE_CALLS("abusive_calls", "Abusive calls"),
    UNDERAGE("underage", "Underage account (18+)"),
    CHILD_SAFETY("child_safety", "Child safety concern"),
    OTHER("other", "Other")
}

val VERIFICATION_CATEGORIES = listOf(
    "Public Figure",
    "Content Creator",
    "Brand / Organization",
    "Journalist / Media",
    "Community Leader",
    "Artist / Musician",
    "Other"
)

const val MUTUAL_FOLLOW_LOCK_MESSAGE = "Mutual follow required to call & chat"
