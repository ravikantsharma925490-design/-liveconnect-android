package com.example.data.model

import androidx.compose.runtime.Immutable

enum class CallType(val wire: String, val label: String) {
    AUDIO("audio", "Audio Call"),
    VIDEO("video", "Video Call");

    companion object {
        fun fromWire(value: String?): CallType = if (value == "video") VIDEO else AUDIO
    }
}

/**
 * Exact 9 call statuses matching firestore.rules line 382.
 * Terminal states lock the call from further updates.
 */
enum class CallStatus(val wire: String, val isTerminal: Boolean) {
    CALLING("calling", false),
    RINGING("ringing", false),
    ACCEPTED("accepted", false),
    REJECTED("rejected", true),
    CONNECTED("connected", false),
    ENDED("ended", true),
    MISSED("missed", true),
    CANCELLED("cancelled", true),
    FAILED("failed", true);

    companion object {
        fun fromWire(value: String?): CallStatus =
            entries.firstOrNull { it.wire == value } ?: FAILED
    }
}

enum class NetworkQuality(val label: String) {
    GOOD("Good"),
    AVERAGE("Average"),
    POOR("Poor"),
    RECONNECTING("Reconnecting...")
}

enum class AudioRoute(val label: String) {
    EARPIECE("Earpiece"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth")
}

/**
 * Exact 27 notification types requested in Part 5 (26 in firestore.rules + security_alert stored locally/API).
 */
enum class NotificationType(val wire: String, val allowedInFirestore: Boolean = true) {
    FOLLOW("follow"),
    FOLLOW_BACK("follow_back"),
    FOLLOW_REQUEST("follow_request"),
    FOLLOW_REQUEST_ACCEPTED("follow_request_accepted"),
    MESSAGE("message"),
    CALL_AUDIO("call_audio"),
    CALL_VIDEO("call_video"),
    ACCOUNT_WARNING("account_warning"),
    ACCOUNT_RESTRICTED("account_restricted"),
    ACCOUNT_SUSPENDED("account_suspended"),
    ACCOUNT_DISABLED("account_disabled"),
    ACCOUNT_RESTORED("account_restored"),
    APPEAL_UPDATE("appeal_update"),
    FAMILY_INVITE("family_invite"),
    FAMILY_MESSAGE("family_message"),
    FAMILY_MENTION("family_mention"),
    FAMILY_JOIN_REQUEST("family_join_request"),
    FAMILY_JOIN_APPROVED("family_join_approved"),
    FAMILY_JOIN_REJECTED("family_join_rejected"),
    FAMILY_MESSAGE_REPORT("family_message_report"),
    FAMILY_DELETED("family_deleted"),
    ANNOUNCEMENT("announcement"),
    OFFICIAL_CHAT("official_chat"),
    SUPPORT_REPLY("support_reply"),
    VERIFICATION_APPROVED("verification_approved"),
    VERIFICATION_REJECTED("verification_rejected"),
    SECURITY_ALERT("security_alert", allowedInFirestore = false);

    companion object {
        fun fromWire(value: String?): NotificationType =
            entries.firstOrNull { it.wire == value } ?: ANNOUNCEMENT
    }
}

@Immutable
data class CallRecord(
    val id: String,
    val callerId: String,
    val calleeId: String,
    val peerUserId: String,
    val peerDisplayName: String,
    val peerUsername: String,
    val peerAvatarUrl: String? = null,
    val peerIsVerified: Boolean = false,
    val callType: CallType,
    val status: CallStatus,
    val isOutgoing: Boolean,
    val roomName: String = "",
    val startedAt: String = "",
    val answeredAt: String? = null,
    val endedAt: String? = null,
    val durationSec: Int = 0
) {
    val isMissed: Boolean get() = !isOutgoing && status == CallStatus.MISSED
}

@Immutable
data class ActiveCallSession(
    val callId: String,
    val roomName: String,
    val callerId: String,
    val calleeId: String,
    val peerUserId: String,
    val peerDisplayName: String,
    val peerUsername: String,
    val peerAvatarUrl: String? = null,
    val callType: CallType,
    val status: CallStatus,
    val isOutgoing: Boolean,
    val isMuted: Boolean = false,
    val isCameraEnabled: Boolean = true,
    val isFrontCamera: Boolean = true,
    val audioRoute: AudioRoute = AudioRoute.EARPIECE,
    val networkQuality: NetworkQuality = NetworkQuality.GOOD,
    val elapsedSec: Int = 0,
    val startedAtMs: Long = System.currentTimeMillis(),
    val connectedAtMs: Long? = null
)

@Immutable
data class CallEndedSummary(
    val callId: String,
    val peerUserId: String,
    val peerDisplayName: String,
    val peerUsername: String,
    val peerAvatarUrl: String? = null,
    val callType: CallType,
    val endStatus: CallStatus,
    val durationSec: Int,
    val adAlreadyShown: Boolean = false
)

@Immutable
data class NotificationItem(
    val id: String,
    val userId: String,
    val actorId: String?,
    val actorDisplayName: String,
    val actorUsername: String,
    val actorAvatarUrl: String? = null,
    val type: NotificationType,
    val title: String,
    val message: String,
    val referenceId: String? = null,
    val isRead: Boolean = false,
    val createdAt: String = ""
)

@Immutable
data class NotificationSettings(
    val messageSounds: Boolean = true,
    val callRingtones: Boolean = true,
    val vibration: Boolean = true,
    val pushAlerts: Boolean = true
)

fun formatCallDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format("%02d:%02d", mins, secs)
}
