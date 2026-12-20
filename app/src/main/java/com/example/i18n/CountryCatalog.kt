package com.example.i18n

import androidx.compose.runtime.Immutable

@Immutable
data class CountryEntry(
    val iso: String,
    val name: String,
    val dialCode: String,
    val flag: String
)

object CountryCatalog {
    val ALL_COUNTRIES: List<CountryEntry> = listOf(
        CountryEntry("IN", "India", "+91", "🇮🇳"),
        CountryEntry("US", "United States", "+1", "🇺🇸"),
        CountryEntry("GB", "United Kingdom", "+44", "🇬🇧"),
        CountryEntry("CA", "Canada", "+1", "🇨🇦"),
        CountryEntry("AU", "Australia", "+61", "🇦🇺"),
        CountryEntry("AE", "United Arab Emirates", "+971", "🇦🇪"),
        CountryEntry("SA", "Saudi Arabia", "+966", "🇸🇦"),
        CountryEntry("PK", "Pakistan", "+92", "🇵🇰"),
        CountryEntry("BD", "Bangladesh", "+880", "🇧🇩"),
        CountryEntry("NP", "Nepal", "+977", "🇳🇵"),
        CountryEntry("LK", "Sri Lanka", "+94", "🇱🇰"),
        CountryEntry("SG", "Singapore", "+65", "🇸🇬"),
        CountryEntry("MY", "Malaysia", "+60", "🇲🇾"),
        CountryEntry("ID", "Indonesia", "+62", "🇮🇩"),
        CountryEntry("PH", "Philippines", "+63", "🇵🇭"),
        CountryEntry("TH", "Thailand", "+66", "🇹🇭"),
        CountryEntry("VN", "Vietnam", "+84", "🇻🇳"),
        CountryEntry("JP", "Japan", "+81", "🇯🇵"),
        CountryEntry("KR", "South Korea", "+82", "🇰🇷"),
        CountryEntry("CN", "China", "+86", "🇨🇳"),
        CountryEntry("DE", "Germany", "+49", "🇩🇪"),
        CountryEntry("FR", "France", "+33", "🇫🇷"),
        CountryEntry("ES", "Spain", "+34", "🇪🇸"),
        CountryEntry("IT", "Italy", "+39", "🇮🇹"),
        CountryEntry("NL", "Netherlands", "+31", "🇳🇱"),
        CountryEntry("SE", "Sweden", "+46", "🇸🇪"),
        CountryEntry("NO", "Norway", "+47", "🇳🇴"),
        CountryEntry("CH", "Switzerland", "+41", "🇨🇭"),
        CountryEntry("PL", "Poland", "+48", "🇵🇱"),
        CountryEntry("RU", "Russia", "+7", "🇷🇺"),
        CountryEntry("UA", "Ukraine", "+380", "🇺🇦"),
        CountryEntry("TR", "Turkey", "+90", "🇹🇷"),
        CountryEntry("EG", "Egypt", "+20", "🇪🇬"),
        CountryEntry("NG", "Nigeria", "+234", "🇳🇬"),
        CountryEntry("KE", "Kenya", "+254", "🇰🇪"),
        CountryEntry("ZA", "South Africa", "+27", "🇿🇦"),
        CountryEntry("BR", "Brazil", "+55", "🇧🇷"),
        CountryEntry("MX", "Mexico", "+52", "🇲🇽"),
        CountryEntry("AR", "Argentina", "+54", "🇦🇷"),
        CountryEntry("NZ", "New Zealand", "+64", "🇳🇿"),
        CountryEntry("IE", "Ireland", "+353", "🇮🇪"),
        CountryEntry("IL", "Israel", "+972", "🇮🇱"),
        CountryEntry("QA", "Qatar", "+974", "🇶🇦"),
        CountryEntry("KW", "Kuwait", "+965", "🇰🇼"),
        CountryEntry("OM", "Oman", "+968", "🇴🇲"),
        CountryEntry("PT", "Portugal", "+351", "🇵🇹"),
        CountryEntry("BE", "Belgium", "+32", "🇧🇪"),
        CountryEntry("AT", "Austria", "+43", "🇦🇹"),
        CountryEntry("RO", "Romania", "+40", "🇷🇴"),
        CountryEntry("GR", "Greece", "+30", "🇬🇷")
    )

    fun byName(name: String): CountryEntry =
        ALL_COUNTRIES.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: ALL_COUNTRIES.first()

    fun byDialCode(dial: String): CountryEntry =
        ALL_COUNTRIES.firstOrNull { it.dialCode == dial } ?: ALL_COUNTRIES.first()
}
