package com.example.i18n.packs

/**
 * Africa regional translation packs.
 */
object AfricaPack {
    private val Swahili: Map<String, String> = mapOf(
        "nav.messages" to "Ujumbe",
        "nav.search" to "Tafuta ID",
        "nav.calls" to "Simu",
        "nav.family" to "Familia",
        "nav.profile" to "Wasifu",
        "nav.notifications" to "Arifa",
        "auth.login" to "Ingia",
        "auth.signup" to "Fungua akaunti",
        "settings.title" to "Mipangilio",
        "settings.language" to "Lugha",
        "settings.logout" to "Ondoka",
        "common.save" to "Hifadhi",
        "common.cancel" to "Ghairi"
    )

    private val Hausa: Map<String, String> = mapOf(
        "nav.messages" to "Saƙonni",
        "nav.calls" to "Kira",
        "nav.profile" to "Bayani",
        "settings.title" to "Saituna",
        "settings.language" to "Harshe"
    )

    private val Yoruba: Map<String, String> = mapOf(
        "nav.messages" to "Àwọn ìfiránsẹ́",
        "nav.calls" to "Ìpè",
        "nav.profile" to "Profaili",
        "settings.title" to "Àwọn ètò",
        "settings.language" to "Èdè"
    )

    private val Amharic: Map<String, String> = mapOf(
        "nav.messages" to "መልዕክቶች",
        "nav.calls" to "ጥሪዎች",
        "nav.profile" to "መገለጫ",
        "settings.title" to "ቅንብሮች",
        "settings.language" to "ቋንቋ"
    )

    private val Somali: Map<String, String> = mapOf(
        "nav.messages" to "Farriimaha",
        "nav.calls" to "Wicitaannada",
        "nav.profile" to "Xogta",
        "settings.title" to "Dejinta",
        "settings.language" to "Luqadda"
    )

    private val Zulu: Map<String, String> = mapOf(
        "nav.messages" to "Imilayezo",
        "nav.calls" to "Amakholi",
        "nav.profile" to "Iphrofayili",
        "settings.title" to "Izilungiselelo",
        "settings.language" to "Ulimi"
    )

    private val Afrikaans: Map<String, String> = mapOf(
        "nav.messages" to "Boodskappe",
        "nav.calls" to "Oproepe",
        "nav.profile" to "Profiel",
        "settings.title" to "Instellings",
        "settings.language" to "Taal"
    )

    fun forCode(baseCode: String): Map<String, String>? = when (baseCode) {
        "sw" -> Swahili
        "ha" -> Hausa
        "yo" -> Yoruba
        "am" -> Amharic
        "so" -> Somali
        "zu" -> Zulu
        "af" -> Afrikaans
        else -> null
    }
}
