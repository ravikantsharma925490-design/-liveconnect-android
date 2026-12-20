package com.example.data.model

import androidx.compose.runtime.Immutable

enum class MessageDeliveryStatus {
    Sending,
    Sent,
    Delivered,
    Seen,
    Failed
}

enum class MuteDuration(val label: String, val seconds: Long?) {
    ONE_HOUR("1 hour", 3600L),
    EIGHT_HOURS("8 hours", 8L * 3600L),
    ONE_WEEK("1 week", 7L * 86400L),
    ALWAYS("Always", -1L),
    OFF("Off", 0L)
}

enum class DisappearingDuration(val label: String, val seconds: Int) {
    OFF("Off", 0),
    HOURS_24("24 hours", 86400),
    DAYS_7("7 days", 604800),
    DAYS_90("90 days", 7776000)
}

@Immutable
data class ConversationMember(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val role: String = "member", // owner | admin | member
    val isVerified: Boolean = false,
    val isOnline: Boolean = false,
    val lastSeen: String = "",
    val joinedAt: String = ""
)

@Immutable
data class ConversationItem(
    val id: String,
    val type: String, // direct | group
    val title: String,
    val username: String = "",
    val description: String = "",
    val avatarUrl: String? = null,
    val ownerId: String = "",
    val otherUserId: String? = null,
    val isVerified: Boolean = false,
    val isOnline: Boolean = false,
    val lastSeen: String = "",
    val lastMessageText: String = "",
    val lastMessageSenderId: String? = null,
    val lastMessageAt: String = "",
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    val pinnedAt: String? = null,
    val isMutedAlways: Boolean = false,
    val mutedUntil: String? = null,
    val clearedAt: String? = null,
    val pinnedMessageId: String? = null,
    val disappearingSeconds: Int = 0,
    val themeId: String = "default",
    val myRole: String = "member",
    val memberCount: Int = 2,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val isGroup: Boolean get() = type == "group"
    val isMuted: Boolean
        get() {
            if (isMutedAlways) return true
            val until = mutedUntil ?: return false
            return runCatching {
                java.time.Instant.parse(until).isAfter(java.time.Instant.now())
            }.getOrDefault(false)
        }
}

@Immutable
data class ChatMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val senderDisplayName: String = "",
    val senderUsername: String = "",
    val senderAvatarUrl: String? = null,
    val content: String,
    val replyToMessageId: String? = null,
    val replyPreviewText: String? = null,
    val replySenderName: String? = null,
    val reactions: Map<String, List<String>> = emptyMap(), // emoji -> list of userIds
    val mentions: List<String> = emptyList(),
    val mediaType: String? = null, // image | document | audio | sticker | system | null
    val mediaUrl: String? = null,
    val mediaFileName: String? = null,
    val mediaDurationSec: Int = 0,
    val bubbleStyle: String = "default",
    val expiresAt: String? = null,
    val isDeleted: Boolean = false,
    val isPinned: Boolean = false,
    val status: MessageDeliveryStatus = MessageDeliveryStatus.Sent,
    val seenByNames: List<String> = emptyList(),
    val uploadProgress: Float? = null,
    val translatedText: String? = null,
    val translatedLangName: String? = null,
    val isTranslating: Boolean = false,
    val translationError: String? = null,
    val showOriginal: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val isSystem: Boolean get() = mediaType == "system"
}

@Immutable
data class TypingUser(
    val userId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val expiresAtMillis: Long
)

@Immutable
data class SharedMediaItem(
    val messageId: String,
    val mediaType: String, // image | document | link
    val title: String,
    val url: String,
    val senderName: String,
    val createdAt: String
)

const val DELETED_TOMBSTONE = "This message was deleted"

val QUICK_REACTIONS = listOf("❤️", "😂", "😮", "😢", "🙏", "👍", "🔥", "🎉")

val QUICK_EMOJIS = listOf(
    "😀", "😃", "😄", "😁", "😅", "😂", "🤣", "😊",
    "😍", "🥰", "😘", "😎", "🤩", "🥳", "🤔", "🤗",
    "😮", "😢", "😭", "😡", "🥺", "🙏", "👍", "👎",
    "👏", "🙌", "🤝", "✌️", "🤞", "❤️", "💖", "🔥",
    "✨", "🎉", "💯", "🚀", "🌟", "☕", "🍕", "🎵"
)

val STICKER_PACK = listOf(
    "🐾 Hello!",
    "🚀 On my way!",
    "🔥 So cool!",
    "❤️ Miss you!",
    "😂 Too funny!",
    "🎉 Congrats!",
    "🙏 Thank you!",
    "😴 Goodnight!"
)
