package com.example.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.i18n.packs.AfricaPack
import com.example.i18n.packs.CentralAsiaMenaPack
import com.example.i18n.packs.EastAsiaPack
import com.example.i18n.packs.EastEuropePack
import com.example.i18n.packs.SouthAsiaPack
import com.example.i18n.packs.WestEuropePack

@Immutable
data class LanguageState(
    val languageCode: String = "en",
    val isRtl: Boolean = false,
    val strings: Map<String, String> = EnglishPack
) {
    fun t(key: String, fallback: String = key): String = strings[key] ?: EnglishPack[key] ?: fallback
}

private val EnglishPack: Map<String, String> = mapOf(
    "app.name" to "LiveConnect",
    "app.tagline" to "Chat, Video & Audio Calls",
    "nav.messages" to "Messages",
    "nav.search" to "Search ID",
    "nav.calls" to "Calls",
    "nav.family" to "Family",
    "nav.profile" to "Profile",
    "nav.admin" to "Admin",
    "nav.official" to "Official Chat",
    "nav.notifications" to "Notifications",
    "nav.add_friends" to "Add Friends",
    "auth.welcome" to "Welcome to LiveConnect",
    "auth.subtitle" to "Private real-time chat, video and audio calls.",
    "auth.login" to "Log In",
    "auth.signup" to "Create Account",
    "auth.identifier" to "Email, username or phone",
    "auth.email" to "Email address",
    "auth.password" to "Password",
    "auth.continue_google" to "Continue with Google",
    "auth.continue_passkey" to "Sign in with Passkey",
    "auth.verify_title" to "Verify your email",
    "auth.otp_sent" to "Enter the 6-digit code sent to your email.",
    "auth.resend" to "Resend code",
    "profile.edit" to "Edit Profile",
    "profile.settings" to "Settings",
    "profile.social" to "Social Links",
    "profile.followers" to "Followers",
    "profile.following" to "Following",
    "settings.title" to "Settings",
    "settings.account" to "Account",
    "settings.security" to "Security",
    "settings.notifications" to "Notifications",
    "settings.privacy" to "Privacy",
    "settings.appearance" to "Appearance & Theme",
    "settings.language" to "App Language",
    "settings.bubble" to "Chat Bubble",
    "settings.blocked" to "Blocked Accounts",
    "settings.permissions" to "Device Permissions",
    "settings.status" to "Account Status & Strikes",
    "settings.help" to "Help Center & Legal",
    "settings.delete" to "Delete Account",
    "settings.logout" to "Log Out",
    "common.save" to "Save",
    "common.saving" to "Saving…",
    "common.saved" to "Saved!",
    "common.cancel" to "Cancel",
    "common.confirm" to "Confirm",
    "common.search" to "Search",
    "common.dark_mode" to "Dark Mode",
    "common.light_mode" to "Light Mode",
    "common.system_status" to "System Status",
    "empty.messages.title" to "No conversations yet",
    "empty.messages.body" to "Start a direct or group chat to see messages here.",
    "empty.search.title" to "Find people on LiveConnect",
    "empty.search.body" to "Look up friends by unique username or ID.",
    "empty.calls.title" to "No recent calls",
    "empty.calls.body" to "Start a 1-to-1 video or audio call anytime.",
    "empty.family.title" to "No family groups yet",
    "empty.family.body" to "Create or join a private family space."
)

val LocalLanguage = staticCompositionLocalOf { LanguageState() }

private fun resolveRegionalPack(languageCode: String): Map<String, String>? {
    val normalized = languageCode.trim().lowercase()
    val base = normalized.substringBefore('-')
    if (base == "en") return null
    return SouthAsiaPack.forCode(base)
        ?: EastAsiaPack.forCode(normalized, base)
        ?: CentralAsiaMenaPack.forCode(base)
        ?: WestEuropePack.forCode(base)
        ?: EastEuropePack.forCode(base)
        ?: AfricaPack.forCode(base)
}

@Composable
fun LanguageProvider(
    languageCode: String = "en",
    content: @Composable () -> Unit
) {
    val dictionary = remember(languageCode) {
        val overlay = resolveRegionalPack(languageCode)
        if (overlay != null) EnglishPack + overlay else EnglishPack
    }
    val rtl = LanguageCatalog.isRtl(languageCode)
    val layoutDir = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalLanguage provides LanguageState(
            languageCode = languageCode,
            isRtl = rtl,
            strings = dictionary
        ),
        LocalLayoutDirection provides layoutDir,
        content = content
    )
}

@Composable
fun t(key: String, fallback: String = key): String = LocalLanguage.current.t(key, fallback)
