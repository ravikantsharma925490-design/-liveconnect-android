package com.example.i18n.packs

/**
 * Central Asia & MENA regional translation packs (includes RTL languages).
 */
object CentralAsiaMenaPack {
    private val Arabic: Map<String, String> = mapOf(
        "app.tagline" to "دردشة ومكالمات فيديو وصوت",
        "nav.messages" to "الرسائل",
        "nav.search" to "بحث عن معرّف",
        "nav.calls" to "المكالمات",
        "nav.family" to "العائلة",
        "nav.profile" to "الملف الشخصي",
        "nav.admin" to "الإدارة",
        "nav.notifications" to "الإشعارات",
        "auth.welcome" to "مرحباً بك في LiveConnect",
        "auth.login" to "تسجيل الدخول",
        "auth.signup" to "إنشاء حساب",
        "auth.continue_google" to "المتابعة باستخدام Google",
        "settings.title" to "الإعدادات",
        "settings.account" to "الحساب",
        "settings.security" to "الأمان",
        "settings.privacy" to "الخصوصية",
        "settings.language" to "لغة التطبيق",
        "settings.logout" to "تسجيل الخروج",
        "common.save" to "حفظ",
        "common.cancel" to "إلغاء",
        "common.dark_mode" to "الوضع الداكن",
        "common.light_mode" to "الوضع الفاتح"
    )

    private val Hebrew: Map<String, String> = mapOf(
        "nav.messages" to "הודעות",
        "nav.search" to "חיפוש מזהה",
        "nav.calls" to "שיחות",
        "nav.family" to "משפחה",
        "nav.profile" to "פרופיל",
        "auth.login" to "התחברות",
        "auth.signup" to "יצירת חשבון",
        "settings.title" to "הגדרות",
        "settings.language" to "שפה",
        "settings.logout" to "התנתקות"
    )

    private val Persian: Map<String, String> = mapOf(
        "nav.messages" to "پیام‌ها",
        "nav.search" to "جستجوی شناسه",
        "nav.calls" to "تماس‌ها",
        "nav.family" to "خانواده",
        "nav.profile" to "پروفایل",
        "auth.login" to "ورود",
        "auth.signup" to "ساخت حساب",
        "settings.title" to "تنظیمات",
        "settings.language" to "زبان برنامه",
        "settings.logout" to "خروج"
    )

    private val Turkish: Map<String, String> = mapOf(
        "nav.messages" to "Mesajlar",
        "nav.search" to "ID Ara",
        "nav.calls" to "Aramalar",
        "nav.family" to "Aile",
        "nav.profile" to "Profil",
        "nav.admin" to "Yönetim",
        "nav.notifications" to "Bildirimler",
        "auth.welcome" to "LiveConnect'e Hoş Geldiniz",
        "auth.login" to "Giriş Yap",
        "auth.signup" to "Hesap Oluştur",
        "settings.title" to "Ayarlar",
        "settings.language" to "Dil",
        "settings.logout" to "Çıkış Yap",
        "common.save" to "Kaydet",
        "common.cancel" to "İptal"
    )

    private val Pashto: Map<String, String> = mapOf(
        "nav.messages" to "پیغامونه",
        "nav.calls" to "زنګونه",
        "nav.profile" to "پروفایل",
        "settings.title" to "تنظیمات"
    )

    private val Kazakh: Map<String, String> = mapOf(
        "nav.messages" to "Хабарламалар",
        "nav.calls" to "Қоңыраулар",
        "nav.profile" to "Профиль",
        "settings.title" to "Баптаулар",
        "settings.language" to "Тіл"
    )

    private val Uzbek: Map<String, String> = mapOf(
        "nav.messages" to "Xabarlar",
        "nav.calls" to "Qo‘ng‘iroqlar",
        "nav.profile" to "Profil",
        "settings.title" to "Sozlamalar",
        "settings.language" to "Til"
    )

    fun forCode(baseCode: String): Map<String, String>? = when (baseCode) {
        "ar" -> Arabic
        "he" -> Hebrew
        "fa" -> Persian
        "tr" -> Turkish
        "ps" -> Pashto
        "kk" -> Kazakh
        "uz" -> Uzbek
        else -> null
    }
}
