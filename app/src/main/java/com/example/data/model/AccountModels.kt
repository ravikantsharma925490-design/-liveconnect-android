package com.example.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class SocialHandleItem(
    val id: String,
    val name: String,
    val handle: String,
    val url: String = "",
    val enabled: Boolean = true
)

@Immutable
data class UserAccount(
    val id: String,
    val email: String,
    val hasPassword: Boolean,
    val emailConfirmed: Boolean,
    val provider: String,
    val status: String = "active",
    val strikeCount: Int = 0,
    val banReason: String? = null,
    val scheduledDeletionAt: String? = null,
    val createdAt: String
)

@Immutable
data class UserProfile(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val bio: String = "",
    val gender: String? = null,
    val country: String? = null,
    val phoneNumber: String? = null,
    val age: Int? = null,
    val isVerified: Boolean = false,
    val isPrivate: Boolean = false,
    val findFriendsEnabled: Boolean = true,
    val useMyLocation: Boolean = true,
    val isOnline: Boolean = true,
    val lastSeen: String = "",
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val isCompleteForOnboarding: Boolean
        get() = displayName.isNotBlank() &&
            username.length >= 3 &&
            !country.isNullOrBlank() &&
            !gender.isNullOrBlank() &&
            (age ?: 0) >= 18 &&
            !phoneNumber.isNullOrBlank()
}

@Immutable
data class DeviceSessionItem(
    val token: String,
    val deviceName: String,
    val platform: String,
    val lastActiveAt: String,
    val createdAt: String,
    val isCurrent: Boolean,
    val locationLabel: String = ""
)

@Immutable
data class StepUpEmailDispatch(
    val challengeId: String,
    val mode: String, // "otp" | "link"
    val email: String,
    val dailyCountUsed: Int = 0,
    val dailyLimit: Int = 250
)

@Immutable
data class SecurityAlertItem(
    val id: String,
    val type: String,
    val title: String,
    val detail: String,
    val deviceLabel: String,
    val createdAt: String,
    val isRead: Boolean
)

@Immutable
data class PasskeyItem(
    val id: String,
    val credentialId: String,
    val name: String,
    val createdAt: String,
    val lastUsedAt: String?
)

@Immutable
data class TwoStepState(
    val enabled: Boolean = false,
    val method: String = "email", // email | password | totp
    val hasTotpSecret: Boolean = false,
    val unusedBackupCodesCount: Int = 0
)

@Immutable
data class WarningItem(
    val id: String,
    val reason: String,
    val ruleBroken: String,
    val acknowledged: Boolean,
    val createdAt: String
)

enum class PendingVerificationMode {
    Otp,
    Link
}

@Immutable
data class SignupFormPayload(
    val email: String,
    val password: String,
    val displayName: String,
    val username: String,
    val country: String,
    val phoneE164: String,
    val age: Int,
    val gender: String,
    val bio: String = "Hey there! I am using LiveConnect.",
    val avatarUrl: String? = null
)

@Immutable
data class PendingSignupVerification(
    val email: String,
    val password: String,
    val mode: PendingVerificationMode,
    val otpId: String,
    val expiresAtMillis: Long,
    val dailyCountUsed: Int,
    val dailyLimit: Int,
    val profilePayload: SignupFormPayload? = null
)

@Immutable
data class PendingTwoStepChallenge(
    val userId: String,
    val email: String,
    val method: String,
    val provider: String,
    val otpCodeHint: String? = null,
    val challengeId: String = ""
)

@Immutable
data class SavedLoginHint(
    val email: String,
    val displayName: String,
    val provider: String,
    val username: String? = null
)

fun defaultSocialHandles(): List<SocialHandleItem> = listOf(
    SocialHandleItem("instagram", "Instagram", "@liveconnect", "", true),
    SocialHandleItem("liveconnect", "LiveConnect", "@liveconnect.app", "", true),
    SocialHandleItem("youtube", "YouTube", "", "", false),
    SocialHandleItem("twitter", "Twitter / X", "", "", false),
    SocialHandleItem("telegram", "Telegram", "", "", false),
    SocialHandleItem("website", "Website", "", "", false)
)
