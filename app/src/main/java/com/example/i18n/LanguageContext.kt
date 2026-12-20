package com.example.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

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
    "empty.messages.title" to "Messages are ready to wire",
    "empty.messages.body" to "Direct and group chats will appear here in Part 4.",
    "empty.search.title" to "Search ID coming soon",
    "empty.search.body" to "Look up people by unique username or ID in Part 3.",
    "empty.calls.title" to "Calls foundation ready",
    "empty.calls.body" to "1-to-1 WebRTC video and audio calling will connect in Part 5.",
    "empty.family.title" to "Family groups coming soon",
    "empty.family.body" to "Create or join scalable family spaces in Part 6."
)

private val HindiPack: Map<String, String> = mapOf(
    "app.tagline" to "चैट, वीडियो और ऑडियो कॉल",
    "nav.messages" to "संदेश",
    "nav.search" to "ID खोजें",
    "nav.calls" to "कॉल",
    "nav.family" to "परिवार",
    "nav.profile" to "प्रोफ़ाइल",
    "auth.welcome" to "LiveConnect में आपका स्वागत है",
    "auth.login" to "लॉग इन करें",
    "auth.signup" to "खाता बनाएँ",
    "auth.email" to "ईमेल पता",
    "auth.password" to "पासवर्ड",
    "auth.continue_google" to "Google से जारी रखें",
    "profile.edit" to "प्रोफ़ाइल संपादित करें",
    "profile.settings" to "सेटिंग्स",
    "settings.title" to "सेटिंग्स",
    "settings.account" to "खाता",
    "settings.security" to "सुरक्षा",
    "settings.notifications" to "सूचनाएं",
    "settings.privacy" to "गोपनीयता",
    "settings.appearance" to "थीम और रूप",
    "settings.language" to "ऐप की भाषा",
    "settings.logout" to "लॉग आउट",
    "common.save" to "सहेजें",
    "common.cancel" to "रद्द करें"
)

private val SpanishPack: Map<String, String> = mapOf(
    "app.tagline" to "Chat, video y llamadas de audio",
    "nav.messages" to "Mensajes",
    "nav.search" to "Buscar ID",
    "nav.calls" to "Llamadas",
    "nav.family" to "Familia",
    "nav.profile" to "Perfil",
    "auth.welcome" to "Bienvenido a LiveConnect",
    "auth.login" to "Iniciar sesión",
    "auth.signup" to "Crear cuenta",
    "auth.continue_google" to "Continuar con Google",
    "settings.title" to "Configuración",
    "settings.account" to "Cuenta",
    "settings.security" to "Seguridad",
    "settings.language" to "Idioma de la app",
    "settings.logout" to "Cerrar sesión"
)

private val ArabicPack: Map<String, String> = mapOf(
    "app.tagline" to "دردشة ومكالمات فيديو وصوت",
    "nav.messages" to "الرسائل",
    "nav.search" to "بحث عن معرّف",
    "nav.calls" to "المكالمات",
    "nav.family" to "العائلة",
    "nav.profile" to "الملف الشخصي",
    "auth.welcome" to "مرحباً بك في LiveConnect",
    "auth.login" to "تسجيل الدخول",
    "auth.signup" to "إنشاء حساب",
    "auth.continue_google" to "المتابعة باستخدام Google",
    "settings.title" to "الإعدادات",
    "settings.account" to "الحساب",
    "settings.security" to "الأمان",
    "settings.language" to "لغة التطبيق",
    "settings.logout" to "تسجيل الخروج"
)

private val UrduPack: Map<String, String> = mapOf(
    "nav.messages" to "پیغامات",
    "nav.search" to "آئی ڈی تلاش",
    "nav.calls" to "کالز",
    "nav.family" to "خاندان",
    "nav.profile" to "پروفائل",
    "auth.login" to "لاگ ان",
    "auth.signup" to "اکاؤنٹ بنائیں",
    "settings.title" to "سیٹنگز",
    "settings.account" to "اکاؤنٹ",
    "settings.security" to "سیکیورٹی",
    "settings.logout" to "لاگ آؤٹ"
)

private val FrenchPack: Map<String, String> = mapOf(
    "nav.messages" to "Messages",
    "nav.search" to "Chercher ID",
    "nav.calls" to "Appels",
    "nav.family" to "Famille",
    "nav.profile" to "Profil",
    "auth.login" to "Connexion",
    "auth.signup" to "Créer un compte",
    "settings.title" to "Paramètres",
    "settings.account" to "Compte",
    "settings.security" to "Sécurité",
    "settings.language" to "Langue",
    "settings.logout" to "Déconnexion"
)

val LocalLanguage = staticCompositionLocalOf { LanguageState() }

@Composable
fun LanguageProvider(
    languageCode: String = "en",
    content: @Composable () -> Unit
) {
    val base = languageCode.lowercase().substringBefore('-')
    val dictionary = when (base) {
        "hi" -> EnglishPack + HindiPack
        "es" -> EnglishPack + SpanishPack
        "ar" -> EnglishPack + ArabicPack
        "ur" -> EnglishPack + UrduPack
        "fr" -> EnglishPack + FrenchPack
        else -> EnglishPack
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
