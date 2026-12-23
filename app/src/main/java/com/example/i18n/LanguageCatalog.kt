package com.example.i18n

import androidx.compose.runtime.Immutable

@Immutable
data class LanguageEntry(
    val code: String,
    val name: String,
    val nativeName: String,
    val region: String,
    val isRtl: Boolean = false
)

object LanguageCatalog {
    val RTL_CODES: Set<String> = setOf("ar", "ur", "he", "fa", "ps", "sd", "ug", "yi")

    val REGIONS: List<String> = listOf(
        "South Asia",
        "East Asia",
        "West Europe",
        "East Europe",
        "Central Asia & MENA",
        "Africa"
    )

    val ALL_LANGUAGES: List<LanguageEntry> = listOf(
        // South Asia (18)
        LanguageEntry("hi", "Hindi", "हिन्दी", "South Asia"),
        LanguageEntry("en", "English", "English", "South Asia"),
        LanguageEntry("bn", "Bengali", "বাংলা", "South Asia"),
        LanguageEntry("te", "Telugu", "తెలుగు", "South Asia"),
        LanguageEntry("mr", "Marathi", "मराठी", "South Asia"),
        LanguageEntry("ta", "Tamil", "தமிழ்", "South Asia"),
        LanguageEntry("ur", "Urdu", "اردو", "South Asia", isRtl = true),
        LanguageEntry("gu", "Gujarati", "ગુજરાતી", "South Asia"),
        LanguageEntry("kn", "Kannada", "ಕನ್ನಡ", "South Asia"),
        LanguageEntry("ml", "Malayalam", "മലയാളം", "South Asia"),
        LanguageEntry("pa", "Punjabi", "ਪੰਜਾਬੀ", "South Asia"),
        LanguageEntry("or", "Odia", "ଓଡ଼ିଆ", "South Asia"),
        LanguageEntry("as", "Assamese", "অসমীয়া", "South Asia"),
        LanguageEntry("ne", "Nepali", "नेपाली", "South Asia"),
        LanguageEntry("si", "Sinhala", "සිංහල", "South Asia"),
        LanguageEntry("sd", "Sindhi", "سنڌي", "South Asia", isRtl = true),
        LanguageEntry("ks", "Kashmiri", "कॉशुर", "South Asia"),
        LanguageEntry("dv", "Dhivehi", "ދިވެހި", "South Asia"),

        // East Asia & SE Asia (20)
        LanguageEntry("zh-CN", "Chinese (Simplified)", "简体中文", "East Asia"),
        LanguageEntry("zh-TW", "Chinese (Traditional)", "繁體中文", "East Asia"),
        LanguageEntry("ja", "Japanese", "日本語", "East Asia"),
        LanguageEntry("ko", "Korean", "한국어", "East Asia"),
        LanguageEntry("vi", "Vietnamese", "Tiếng Việt", "East Asia"),
        LanguageEntry("th", "Thai", "ไทย", "East Asia"),
        LanguageEntry("id", "Indonesian", "Bahasa Indonesia", "East Asia"),
        LanguageEntry("ms", "Malay", "Bahasa Melayu", "East Asia"),
        LanguageEntry("tl", "Filipino (Tagalog)", "Filipino", "East Asia"),
        LanguageEntry("my", "Burmese", "မြန်မာ", "East Asia"),
        LanguageEntry("km", "Khmer", "ខ្មែរ", "East Asia"),
        LanguageEntry("lo", "Lao", "ລາວ", "East Asia"),
        LanguageEntry("mn", "Mongolian", "Монгол", "East Asia"),
        LanguageEntry("jv", "Javanese", "Basa Jawa", "East Asia"),
        LanguageEntry("su", "Sundanese", "Basa Sunda", "East Asia"),
        LanguageEntry("ceb", "Cebuano", "Cebuano", "East Asia"),
        LanguageEntry("ilo", "Ilocano", "Ilokano", "East Asia"),
        LanguageEntry("hmn", "Hmong", "Hmoob", "East Asia"),
        LanguageEntry("bo", "Tibetan", "བོད་ཡིག", "East Asia"),
        LanguageEntry("yue", "Cantonese", "粵語", "East Asia"),

        // West Europe (22)
        LanguageEntry("es", "Spanish", "Español", "West Europe"),
        LanguageEntry("fr", "French", "Français", "West Europe"),
        LanguageEntry("de", "German", "Deutsch", "West Europe"),
        LanguageEntry("it", "Italian", "Italiano", "West Europe"),
        LanguageEntry("pt", "Portuguese", "Português", "West Europe"),
        LanguageEntry("pt-BR", "Portuguese (Brazil)", "Português (Brasil)", "West Europe"),
        LanguageEntry("nl", "Dutch", "Nederlands", "West Europe"),
        LanguageEntry("sv", "Swedish", "Svenska", "West Europe"),
        LanguageEntry("da", "Danish", "Dansk", "West Europe"),
        LanguageEntry("no", "Norwegian", "Norsk", "West Europe"),
        LanguageEntry("fi", "Finnish", "Suomi", "West Europe"),
        LanguageEntry("is", "Icelandic", "Íslenska", "West Europe"),
        LanguageEntry("ga", "Irish", "Gaeilge", "West Europe"),
        LanguageEntry("cy", "Welsh", "Cymraeg", "West Europe"),
        LanguageEntry("gd", "Scottish Gaelic", "Gàidhlig", "West Europe"),
        LanguageEntry("ca", "Catalan", "Català", "West Europe"),
        LanguageEntry("eu", "Basque", "Euskara", "West Europe"),
        LanguageEntry("gl", "Galician", "Galego", "West Europe"),
        LanguageEntry("lb", "Luxembourgish", "Lëtzebuergesch", "West Europe"),
        LanguageEntry("mt", "Maltese", "Malti", "West Europe"),
        LanguageEntry("el", "Greek", "Ελληνικά", "West Europe"),
        LanguageEntry("en-GB", "English (UK)", "English (UK)", "West Europe"),

        // East Europe (19)
        LanguageEntry("ru", "Russian", "Русский", "East Europe"),
        LanguageEntry("uk", "Ukrainian", "Українська", "East Europe"),
        LanguageEntry("pl", "Polish", "Polski", "East Europe"),
        LanguageEntry("cs", "Czech", "Čeština", "East Europe"),
        LanguageEntry("sk", "Slovak", "Slovenčina", "East Europe"),
        LanguageEntry("hu", "Hungarian", "Magyar", "East Europe"),
        LanguageEntry("ro", "Romanian", "Română", "East Europe"),
        LanguageEntry("bg", "Bulgarian", "Български", "East Europe"),
        LanguageEntry("hr", "Croatian", "Hrvatski", "East Europe"),
        LanguageEntry("sr", "Serbian", "Српски", "East Europe"),
        LanguageEntry("sl", "Slovenian", "Slovenščina", "East Europe"),
        LanguageEntry("bs", "Bosnian", "Bosanski", "East Europe"),
        LanguageEntry("mk", "Macedonian", "Македонски", "East Europe"),
        LanguageEntry("sq", "Albanian", "Shqip", "East Europe"),
        LanguageEntry("lt", "Lithuanian", "Lietuvių", "East Europe"),
        LanguageEntry("lv", "Latvian", "Latviešu", "East Europe"),
        LanguageEntry("et", "Estonian", "Eesti", "East Europe"),
        LanguageEntry("be", "Belarusian", "Беларуская", "East Europe"),
        LanguageEntry("hy", "Armenian", "Հայերեն", "East Europe"),

        // Central Asia & MENA (14)
        LanguageEntry("ar", "Arabic", "العربية", "Central Asia & MENA", isRtl = true),
        LanguageEntry("he", "Hebrew", "עברית", "Central Asia & MENA", isRtl = true),
        LanguageEntry("fa", "Persian (Farsi)", "فارسی", "Central Asia & MENA", isRtl = true),
        LanguageEntry("tr", "Turkish", "Türkçe", "Central Asia & MENA"),
        LanguageEntry("ps", "Pashto", "پښتو", "Central Asia & MENA", isRtl = true),
        LanguageEntry("ku", "Kurdish", "Kurdî", "Central Asia & MENA"),
        LanguageEntry("az", "Azerbaijani", "Azərbaycanca", "Central Asia & MENA"),
        LanguageEntry("kk", "Kazakh", "Қазақ тілі", "Central Asia & MENA"),
        LanguageEntry("uz", "Uzbek", "Oʻzbek", "Central Asia & MENA"),
        LanguageEntry("ky", "Kyrgyz", "Кыргызча", "Central Asia & MENA"),
        LanguageEntry("tg", "Tajik", "Тоҷикӣ", "Central Asia & MENA"),
        LanguageEntry("tk", "Turkmen", "Türkmen", "Central Asia & MENA"),
        LanguageEntry("ka", "Georgian", "ქართული", "Central Asia & MENA"),
        LanguageEntry("ug", "Uyghur", "ئۇيغۇرچە", "Central Asia & MENA", isRtl = true),

        // Africa (15)
        LanguageEntry("sw", "Swahili", "Kiswahili", "Africa"),
        LanguageEntry("ha", "Hausa", "Hausa", "Africa"),
        LanguageEntry("yo", "Yoruba", "Yorùbá", "Africa"),
        LanguageEntry("ig", "Igbo", "Igbo", "Africa"),
        LanguageEntry("am", "Amharic", "አማርኛ", "Africa"),
        LanguageEntry("om", "Oromo", "Afaan Oromoo", "Africa"),
        LanguageEntry("ti", "Tigrinya", "ትግርኛ", "Africa"),
        LanguageEntry("so", "Somali", "Soomaali", "Africa"),
        LanguageEntry("zu", "Zulu", "isiZulu", "Africa"),
        LanguageEntry("xh", "Xhosa", "isiXhosa", "Africa"),
        LanguageEntry("af", "Afrikaans", "Afrikaans", "Africa"),
        LanguageEntry("st", "Sesotho", "Sesotho", "Africa"),
        LanguageEntry("rw", "Kinyarwanda", "Ikinyarwanda", "Africa"),
        LanguageEntry("mg", "Malagasy", "Malagasy", "Africa"),
        LanguageEntry("sn", "Shona", "chiShona", "Africa")
    )

    fun byCode(code: String): LanguageEntry =
        ALL_LANGUAGES.firstOrNull { it.code.equals(code, ignoreCase = true) }
            ?: ALL_LANGUAGES.first { it.code == "en" }

    fun isRtl(code: String): Boolean =
        byCode(code).isRtl || RTL_CODES.contains(code.lowercase().substringBefore('-'))

    fun flagFor(code: String): String = when (code.lowercase()) {
        "en", "en-us" -> "🇺🇸"
        "en-gb" -> "🇬🇧"
        "hi", "bn", "te", "mr", "ta", "gu", "kn", "ml", "pa", "or", "as", "ks" -> "🇮🇳"
        "ur", "sd", "ps" -> "🇵🇰"
        "ne" -> "🇳🇵"
        "si" -> "🇱🇰"
        "dv" -> "🇲🇻"
        "zh-cn", "zh-tw", "yue", "bo" -> "🇨🇳"
        "ja" -> "🇯🇵"
        "ko" -> "🇰🇷"
        "vi" -> "🇻🇳"
        "th" -> "🇹🇭"
        "id", "jv", "su" -> "🇮🇩"
        "ms" -> "🇲🇾"
        "tl", "ceb", "ilo" -> "🇵🇭"
        "my" -> "🇲🇲"
        "km" -> "🇰🇭"
        "lo" -> "🇱🇦"
        "mn" -> "🇲🇳"
        "es", "ca", "eu", "gl" -> "🇪🇸"
        "fr" -> "🇫🇷"
        "de" -> "🇩🇪"
        "it" -> "🇮🇹"
        "pt" -> "🇵🇹"
        "pt-br" -> "🇧🇷"
        "nl" -> "🇳🇱"
        "sv" -> "🇸🇪"
        "da" -> "🇩🇰"
        "no" -> "🇳🇴"
        "fi" -> "🇫🇮"
        "is" -> "🇮🇸"
        "ga" -> "🇮🇪"
        "cy", "gd" -> "🇬🇧"
        "lb" -> "🇱🇺"
        "mt" -> "🇲🇹"
        "el" -> "🇬🇷"
        "ru" -> "🇷🇺"
        "uk" -> "🇺🇦"
        "pl" -> "🇵🇱"
        "cs" -> "🇨🇿"
        "sk" -> "🇸🇰"
        "hu" -> "🇭🇺"
        "ro" -> "🇷🇴"
        "bg" -> "🇧🇬"
        "hr" -> "🇭🇷"
        "sr" -> "🇷🇸"
        "sl" -> "🇸🇮"
        "bs" -> "🇧🇦"
        "mk" -> "🇲🇰"
        "sq" -> "🇦🇱"
        "lt" -> "🇱🇹"
        "lv" -> "🇱🇻"
        "et" -> "🇪🇪"
        "be" -> "🇧🇾"
        "hy" -> "🇦🇲"
        "ar" -> "🇸🇦"
        "he" -> "🇮🇱"
        "fa" -> "🇮🇷"
        "tr", "ku" -> "🇹🇷"
        "az" -> "🇦🇿"
        "kk" -> "🇰🇿"
        "uz" -> "🇺🇿"
        "ky" -> "🇰🇬"
        "tg" -> "🇹🇯"
        "tk" -> "🇹🇲"
        "ka" -> "🇬🇪"
        "sw" -> "🇰🇪"
        "ha", "yo", "ig" -> "🇳🇬"
        "am", "om" -> "🇪🇹"
        "ti" -> "🇪🇷"
        "so" -> "🇸🇴"
        "zu", "xh", "af", "st" -> "🇿🇦"
        "rw" -> "🇷🇼"
        "mg" -> "🇲🇬"
        "sn" -> "🇿🇼"
        else -> "🌐"
    }
}
