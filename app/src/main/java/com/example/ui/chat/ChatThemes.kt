package com.example.ui.chat

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class ChatThemeGroup(val id: String, val label: String) {
    SOLID("solid", "Solid"),
    GRADIENT("gradient", "Gradient"),
    PATTERN("pattern", "Patterns"),
    LOVE("love", "Love"),
    DOGS("dogs", "Dogs"),
    CATS("cats", "Cats"),
    ANIMATED("animated", "Animated")
}

@Immutable
data class ChatThemePalette(
    val feedBg: Color,
    val feedGradient: List<Color>? = null,
    val patternColor: Color? = null,
    val patternAccent: Color? = null,
    val patternOpacity: Float = 0.14f,
    val sentBubbleColors: List<Color>,
    val sentBubbleBorder: Color? = null,
    val sentTextColor: Color,
    val sentSubtextColor: Color,
    val sentQuoteBg: Color,
    val sentQuoteBorder: Color
)

@Immutable
data class ChatThemeConfig(
    val id: String,
    val name: String,
    val group: ChatThemeGroup,
    val pattern: String = "none",
    val animation: String = "none",
    val forcesDarkFeed: Boolean = false,
    val swatchColors: List<Color>,
    val light: ChatThemePalette,
    val dark: ChatThemePalette
) {
    fun resolve(isDarkMode: Boolean): ChatThemePalette =
        if (forcesDarkFeed || isDarkMode) dark else light
}

private fun hex(v: Long): Color = Color(v)

/**
 * Exact Kotlin port of ALL 26 chat themes from src/lib/chatThemes.ts.
 * Data-driven: extra themes loaded later from app_config/app_settings can be merged seamlessly.
 */
object ChatThemes {
    private val defaultSentSub = Color(0xE6DBEAFE)
    private val white = Color(0xFFFFFFFF)
    private val darkText = Color(0xFF1F2937)
    private val darkSub = Color(0xBD1F2937)

    val ALL: List<ChatThemeConfig> = listOf(
        // ==================== SOLID (6) ====================
        ChatThemeConfig(
            id = "default", name = "Default", group = ChatThemeGroup.SOLID,
            swatchColors = listOf(hex(0xFF2563EB)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFAFAFA), sentBubbleColors = listOf(hex(0xFF2563EB)), sentBubbleBorder = hex(0xFF3B82F6),
                sentTextColor = white, sentSubtextColor = defaultSentSub,
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFBFDBFE)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0A0A0A), sentBubbleColors = listOf(hex(0xFF2563EB)), sentBubbleBorder = hex(0xFF3B82F6),
                sentTextColor = white, sentSubtextColor = defaultSentSub,
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFBFDBFE)
            )
        ),
        ChatThemeConfig(
            id = "ocean_blue", name = "Ocean Blue", group = ChatThemeGroup.SOLID,
            swatchColors = listOf(hex(0xFF0095F6)),
            light = ChatThemePalette(
                feedBg = hex(0xFFEAF4FE), sentBubbleColors = listOf(hex(0xFF0095F6)), sentBubbleBorder = hex(0xFF1EA5FA),
                sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBAE6FD)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0E1A26), sentBubbleColors = listOf(hex(0xFF0095F6)), sentBubbleBorder = hex(0xFF1EA5FA),
                sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBAE6FD)
            )
        ),
        ChatThemeConfig(
            id = "rose_pink", name = "Rose Pink", group = ChatThemeGroup.SOLID,
            swatchColors = listOf(hex(0xFFE91E63)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFDEBF1), sentBubbleColors = listOf(hex(0xFFE91E63)), sentBubbleBorder = hex(0xFFF06292),
                sentTextColor = white, sentSubtextColor = Color(0xEBFCE7F3),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFBCFE8)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF26121A), sentBubbleColors = listOf(hex(0xFFE91E63)), sentBubbleBorder = hex(0xFFF06292),
                sentTextColor = white, sentSubtextColor = Color(0xEBFCE7F3),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFBCFE8)
            )
        ),
        ChatThemeConfig(
            id = "forest_green", name = "Forest Green", group = ChatThemeGroup.SOLID,
            swatchColors = listOf(hex(0xFF2E9E5B)),
            light = ChatThemePalette(
                feedBg = hex(0xFFE8F6EE), sentBubbleColors = listOf(hex(0xFF2E9E5B)), sentBubbleBorder = hex(0xFF45B872),
                sentTextColor = white, sentSubtextColor = Color(0xEBDCFCE7),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBBF7D0)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF11211A), sentBubbleColors = listOf(hex(0xFF2E9E5B)), sentBubbleBorder = hex(0xFF45B872),
                sentTextColor = white, sentSubtextColor = Color(0xEBDCFCE7),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBBF7D0)
            )
        ),
        ChatThemeConfig(
            id = "sunset_orange", name = "Sunset Orange", group = ChatThemeGroup.SOLID,
            swatchColors = listOf(hex(0xFFFF7A1A)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFF0E3), sentBubbleColors = listOf(hex(0xFFFF7A1A)), sentBubbleBorder = hex(0xFFFF9447),
                sentTextColor = white, sentSubtextColor = Color(0xEBFFF7ED),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFFED7AA)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF26180D), sentBubbleColors = listOf(hex(0xFFFF7A1A)), sentBubbleBorder = hex(0xFFFF9447),
                sentTextColor = white, sentSubtextColor = Color(0xEBFFF7ED),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFFED7AA)
            )
        ),
        ChatThemeConfig(
            id = "royal_purple", name = "Royal Purple", group = ChatThemeGroup.SOLID,
            swatchColors = listOf(hex(0xFF7C4DFF)),
            light = ChatThemePalette(
                feedBg = hex(0xFFF0EAFF), sentBubbleColors = listOf(hex(0xFF7C4DFF)), sentBubbleBorder = hex(0xFF9770FF),
                sentTextColor = white, sentSubtextColor = Color(0xEBEDE9FE),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFDDD6FE)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF1A1428), sentBubbleColors = listOf(hex(0xFF7C4DFF)), sentBubbleBorder = hex(0xFF9770FF),
                sentTextColor = white, sentSubtextColor = Color(0xEBEDE9FE),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFDDD6FE)
            )
        ),

        // ==================== GRADIENT (4) ====================
        ChatThemeConfig(
            id = "grad_sunset", name = "Sunset", group = ChatThemeGroup.GRADIENT,
            swatchColors = listOf(hex(0xFFFF512F), hex(0xFFF09819)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFF2EB), sentBubbleColors = listOf(hex(0xFFFF512F), hex(0xFFF09819)),
                sentTextColor = white, sentSubtextColor = Color(0xEBFFF7ED),
                sentQuoteBg = Color(0x2E000000), sentQuoteBorder = hex(0xFFFED7AA)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF241410), sentBubbleColors = listOf(hex(0xFFFF512F), hex(0xFFF09819)),
                sentTextColor = white, sentSubtextColor = Color(0xEBFFF7ED),
                sentQuoteBg = Color(0x2E000000), sentQuoteBorder = hex(0xFFFED7AA)
            )
        ),
        ChatThemeConfig(
            id = "grad_aurora", name = "Aurora", group = ChatThemeGroup.GRADIENT,
            swatchColors = listOf(hex(0xFF00C6FF), hex(0xFF0072FF)),
            light = ChatThemePalette(
                feedBg = hex(0xFFEBF8FF), sentBubbleColors = listOf(hex(0xFF00C6FF), hex(0xFF0072FF)),
                sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x2E000000), sentQuoteBorder = hex(0xFFBAE6FD)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0D1C2B), sentBubbleColors = listOf(hex(0xFF00C6FF), hex(0xFF0072FF)),
                sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x2E000000), sentQuoteBorder = hex(0xFFBAE6FD)
            )
        ),
        ChatThemeConfig(
            id = "grad_cotton_candy", name = "Cotton Candy", group = ChatThemeGroup.GRADIENT,
            swatchColors = listOf(hex(0xFFFF9A9E), hex(0xFFFAD0C4)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFF3F5), sentBubbleColors = listOf(hex(0xFFFF9A9E), hex(0xFFFAD0C4)),
                sentBubbleBorder = Color(0x29BE185D), sentTextColor = darkText, sentSubtextColor = darkSub,
                sentQuoteBg = Color(0x7AFFFFFF), sentQuoteBorder = hex(0xFFE11D48)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF26171C), sentBubbleColors = listOf(hex(0xFFFF9A9E), hex(0xFFFAD0C4)),
                sentBubbleBorder = Color(0x29BE185D), sentTextColor = darkText, sentSubtextColor = darkSub,
                sentQuoteBg = Color(0x7AFFFFFF), sentQuoteBorder = hex(0xFFE11D48)
            )
        ),
        ChatThemeConfig(
            id = "grad_midnight", name = "Midnight", group = ChatThemeGroup.GRADIENT, forcesDarkFeed = true,
            swatchColors = listOf(hex(0xFF232526), hex(0xFF414345)),
            light = ChatThemePalette(
                feedBg = hex(0xFF101214), sentBubbleColors = listOf(hex(0xFF232526), hex(0xFF414345)),
                sentBubbleBorder = Color(0x24FFFFFF), sentTextColor = hex(0xFFF9FAFB), sentSubtextColor = Color(0xD9D1D5DB),
                sentQuoteBg = Color(0x1AFFFFFF), sentQuoteBorder = hex(0xFF9CA3AF)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0D0F12), sentBubbleColors = listOf(hex(0xFF232526), hex(0xFF414345)),
                sentBubbleBorder = Color(0x24FFFFFF), sentTextColor = hex(0xFFF9FAFB), sentSubtextColor = Color(0xD9D1D5DB),
                sentQuoteBg = Color(0x1AFFFFFF), sentQuoteBorder = hex(0xFF9CA3AF)
            )
        ),

        // ==================== PATTERNS (4) ====================
        ChatThemeConfig(
            id = "pat_doodles", name = "Doodles", group = ChatThemeGroup.PATTERN, pattern = "doodles",
            swatchColors = listOf(hex(0xFFE2E8F0)),
            light = ChatThemePalette(
                feedBg = hex(0xFFF3F6FA), patternColor = hex(0xFF64748B), patternOpacity = 0.16f,
                sentBubbleColors = listOf(hex(0xFF2563EB)), sentTextColor = white, sentSubtextColor = defaultSentSub,
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFBFDBFE)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF111622), patternColor = hex(0xFF94A3B8), patternOpacity = 0.14f,
                sentBubbleColors = listOf(hex(0xFF2563EB)), sentTextColor = white, sentSubtextColor = defaultSentSub,
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFBFDBFE)
            )
        ),
        ChatThemeConfig(
            id = "pat_stars_night", name = "Stars Night", group = ChatThemeGroup.PATTERN, pattern = "stars_night", forcesDarkFeed = true,
            swatchColors = listOf(hex(0xFF0B1026), hex(0xFF1F2A56)),
            light = ChatThemePalette(
                feedBg = hex(0xFF0B1026), patternColor = hex(0xFFE2E8F0), patternAccent = hex(0xFFFDE68A), patternOpacity = 0.22f,
                sentBubbleColors = listOf(hex(0xFF2563EB)), sentTextColor = white, sentSubtextColor = defaultSentSub,
                sentQuoteBg = Color(0x33000000), sentQuoteBorder = hex(0xFF93C5FD)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0B1026), patternColor = hex(0xFFE2E8F0), patternAccent = hex(0xFFFDE68A), patternOpacity = 0.22f,
                sentBubbleColors = listOf(hex(0xFF2563EB)), sentTextColor = white, sentSubtextColor = defaultSentSub,
                sentQuoteBg = Color(0x33000000), sentQuoteBorder = hex(0xFF93C5FD)
            )
        ),
        ChatThemeConfig(
            id = "pat_cricket", name = "Cricket", group = ChatThemeGroup.PATTERN, pattern = "cricket",
            swatchColors = listOf(hex(0xFFD8F1E2)),
            light = ChatThemePalette(
                feedBg = hex(0xFFE8F6EE), patternColor = hex(0xFF1E7A45), patternOpacity = 0.16f,
                sentBubbleColors = listOf(hex(0xFF2E9E5B)), sentTextColor = white, sentSubtextColor = Color(0xEBDCFCE7),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBBF7D0)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF11211A), patternColor = hex(0xFF86EFAC), patternOpacity = 0.14f,
                sentBubbleColors = listOf(hex(0xFF2E9E5B)), sentTextColor = white, sentSubtextColor = Color(0xEBDCFCE7),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBBF7D0)
            )
        ),
        ChatThemeConfig(
            id = "pat_flowers", name = "Flowers", group = ChatThemeGroup.PATTERN, pattern = "flowers",
            swatchColors = listOf(hex(0xFFFAD6E4)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFDEBF1), patternColor = hex(0xFFDB2777), patternAccent = hex(0xFF16A34A), patternOpacity = 0.16f,
                sentBubbleColors = listOf(hex(0xFFE91E63)), sentTextColor = white, sentSubtextColor = Color(0xEBFCE7F3),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFBCFE8)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF26121A), patternColor = hex(0xFFF9A8D4), patternAccent = hex(0xFF86EFAC), patternOpacity = 0.15f,
                sentBubbleColors = listOf(hex(0xFFE91E63)), sentTextColor = white, sentSubtextColor = Color(0xEBFCE7F3),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFBCFE8)
            )
        ),

        // ==================== LOVE (3) ====================
        ChatThemeConfig(
            id = "love_hearts", name = "Hearts", group = ChatThemeGroup.LOVE, pattern = "hearts",
            swatchColors = listOf(hex(0xFFFFE4EC)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFE4EC), patternColor = hex(0xFFF8A5C2), patternOpacity = 0.45f,
                sentBubbleColors = listOf(hex(0xFFE91E63)), sentTextColor = white, sentSubtextColor = Color(0xEBFCE7F3),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFBCFE8)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF2A1520), patternColor = hex(0xFFF8A5C2), patternOpacity = 0.2f,
                sentBubbleColors = listOf(hex(0xFFE91E63)), sentTextColor = white, sentSubtextColor = Color(0xEBFCE7F3),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFBCFE8)
            )
        ),
        ChatThemeConfig(
            id = "love_floating_hearts", name = "Floating Hearts", group = ChatThemeGroup.LOVE, animation = "floating_hearts",
            swatchColors = listOf(hex(0xFFFF5C8A), hex(0xFFFFB3C6)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFEAF1), feedGradient = listOf(hex(0xFFFFF2F7), hex(0xFFFFDDE9)),
                sentBubbleColors = listOf(hex(0xFFFF5C8A)), sentTextColor = white, sentSubtextColor = Color(0xEBFFF1F5),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFFECDD3)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF25101A), feedGradient = listOf(hex(0xFF2D121F), hex(0xFF1C0A13)),
                sentBubbleColors = listOf(hex(0xFFFF5C8A)), sentTextColor = white, sentSubtextColor = Color(0xEBFFF1F5),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFECDD3)
            )
        ),
        ChatThemeConfig(
            id = "love_rose", name = "Rose Love", group = ChatThemeGroup.LOVE, pattern = "rose_love", forcesDarkFeed = true,
            swatchColors = listOf(hex(0xFF4A0E2A), hex(0xFF8E1B4D)),
            light = ChatThemePalette(
                feedBg = hex(0xFF4A0E2A), feedGradient = listOf(hex(0xFF4A0E2A), hex(0xFF8E1B4D)),
                patternColor = hex(0xFFFDA4AF), patternOpacity = 0.2f,
                sentBubbleColors = listOf(hex(0xFFFF5C8A)), sentTextColor = white, sentSubtextColor = Color(0xEBFFF1F5),
                sentQuoteBg = Color(0x33000000), sentQuoteBorder = hex(0xFFFECDD3)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF4A0E2A), feedGradient = listOf(hex(0xFF4A0E2A), hex(0xFF8E1B4D)),
                patternColor = hex(0xFFFDA4AF), patternOpacity = 0.2f,
                sentBubbleColors = listOf(hex(0xFFFF5C8A)), sentTextColor = white, sentSubtextColor = Color(0xEBFFF1F5),
                sentQuoteBg = Color(0x33000000), sentQuoteBorder = hex(0xFFFECDD3)
            )
        ),

        // ==================== DOGS (3) ====================
        ChatThemeConfig(
            id = "dogs_paw_prints", name = "Paw Prints", group = ChatThemeGroup.DOGS, pattern = "paw_prints",
            swatchColors = listOf(hex(0xFFFFF4E0)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFF4E0), patternColor = hex(0xFFE0B77A), patternOpacity = 0.36f,
                sentBubbleColors = listOf(hex(0xFFC68B59)), sentTextColor = white, sentSubtextColor = Color(0xEBFFF7ED),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFDE68A)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF2A2118), patternColor = hex(0xFFE0B77A), patternOpacity = 0.18f,
                sentBubbleColors = listOf(hex(0xFFC68B59)), sentTextColor = white, sentSubtextColor = Color(0xEBFFF7ED),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFFDE68A)
            )
        ),
        ChatThemeConfig(
            id = "dogs_bones_balls", name = "Bones and Balls", group = ChatThemeGroup.DOGS, pattern = "bones_and_balls",
            swatchColors = listOf(hex(0xFFFFF8E1)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFF8E1), patternColor = hex(0xFFD8B86A), patternOpacity = 0.36f,
                sentBubbleColors = listOf(hex(0xFFE0A030)), sentTextColor = darkText, sentSubtextColor = darkSub,
                sentQuoteBg = Color(0x73FFFFFF), sentQuoteBorder = hex(0xFF92400E)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF231F14), patternColor = hex(0xFFD8B86A), patternOpacity = 0.18f,
                sentBubbleColors = listOf(hex(0xFFE0A030)), sentTextColor = darkText, sentSubtextColor = darkSub,
                sentQuoteBg = Color(0x73FFFFFF), sentQuoteBorder = hex(0xFF92400E)
            )
        ),
        ChatThemeConfig(
            id = "dogs_puppy_faces", name = "Puppy Faces", group = ChatThemeGroup.DOGS, pattern = "puppy_faces",
            swatchColors = listOf(hex(0xFFEAF4FE)),
            light = ChatThemePalette(
                feedBg = hex(0xFFEAF4FE), patternColor = hex(0xFFB57D4C), patternOpacity = 0.2f,
                sentBubbleColors = listOf(hex(0xFF0095F6)), sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBAE6FD)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0E1A26), patternColor = hex(0xFFD4A373), patternOpacity = 0.18f,
                sentBubbleColors = listOf(hex(0xFF0095F6)), sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBAE6FD)
            )
        ),

        // ==================== CATS (3) ====================
        ChatThemeConfig(
            id = "cats_faces", name = "Cat Faces", group = ChatThemeGroup.CATS, pattern = "cat_faces",
            swatchColors = listOf(hex(0xFFFFF0F5)),
            light = ChatThemePalette(
                feedBg = hex(0xFFFFF0F5), patternColor = hex(0xFFBE7C94), patternOpacity = 0.2f,
                sentBubbleColors = listOf(hex(0xFFF2A65A)), sentTextColor = darkText, sentSubtextColor = darkSub,
                sentQuoteBg = Color(0x75FFFFFF), sentQuoteBorder = hex(0xFFB45309)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF26121A), patternColor = hex(0xFFF3B7CE), patternOpacity = 0.18f,
                sentBubbleColors = listOf(hex(0xFFF2A65A)), sentTextColor = darkText, sentSubtextColor = darkSub,
                sentQuoteBg = Color(0x75FFFFFF), sentQuoteBorder = hex(0xFFB45309)
            )
        ),
        ChatThemeConfig(
            id = "cats_yarn_fish", name = "Yarn and Fish", group = ChatThemeGroup.CATS, pattern = "yarn_and_fish",
            swatchColors = listOf(hex(0xFFEEF3FF)),
            light = ChatThemePalette(
                feedBg = hex(0xFFEEF3FF), patternColor = hex(0xFF9FB4E8), patternOpacity = 0.36f,
                sentBubbleColors = listOf(hex(0xFF5C7CFA)), sentTextColor = white, sentSubtextColor = Color(0xEBE0E7FF),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFC7D2FE)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0E1426), patternColor = hex(0xFF9FB4E8), patternOpacity = 0.18f,
                sentBubbleColors = listOf(hex(0xFF5C7CFA)), sentTextColor = white, sentSubtextColor = Color(0xEBE0E7FF),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFC7D2FE)
            )
        ),
        ChatThemeConfig(
            id = "cats_sleepy", name = "Sleepy Cats", group = ChatThemeGroup.CATS, pattern = "sleepy_cats", forcesDarkFeed = true,
            swatchColors = listOf(hex(0xFF0F1730)),
            light = ChatThemePalette(
                feedBg = hex(0xFF0F1730), patternColor = hex(0xFFC7D2FE), patternOpacity = 0.18f,
                sentBubbleColors = listOf(hex(0xFF7C8CFF)), sentTextColor = white, sentSubtextColor = Color(0xEBEEF2FF),
                sentQuoteBg = Color(0x2E000000), sentQuoteBorder = hex(0xFFE0E7FF)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0F1730), patternColor = hex(0xFFC7D2FE), patternOpacity = 0.18f,
                sentBubbleColors = listOf(hex(0xFF7C8CFF)), sentTextColor = white, sentSubtextColor = Color(0xEBEEF2FF),
                sentQuoteBg = Color(0x2E000000), sentQuoteBorder = hex(0xFFE0E7FF)
            )
        ),

        // ==================== ANIMATED (3) ====================
        ChatThemeConfig(
            id = "anim_falling_snow", name = "Falling Snow", group = ChatThemeGroup.ANIMATED, animation = "falling_snow",
            swatchColors = listOf(hex(0xFFCFE4F7), hex(0xFF9CC5EC)),
            light = ChatThemePalette(
                feedBg = hex(0xFFDCEBFA), sentBubbleColors = listOf(hex(0xFF0095F6)),
                sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBAE6FD)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0D1B2A), sentBubbleColors = listOf(hex(0xFF0095F6)),
                sentTextColor = white, sentSubtextColor = Color(0xEBE0F2FE),
                sentQuoteBg = Color(0x26000000), sentQuoteBorder = hex(0xFFBAE6FD)
            )
        ),
        ChatThemeConfig(
            id = "anim_twinkling_stars", name = "Twinkling Stars", group = ChatThemeGroup.ANIMATED, animation = "twinkling_stars", forcesDarkFeed = true,
            swatchColors = listOf(hex(0xFF0B1026), hex(0xFF1F2A56)),
            light = ChatThemePalette(
                feedBg = hex(0xFF0B1026), sentBubbleColors = listOf(hex(0xFF7C4DFF)),
                sentTextColor = white, sentSubtextColor = Color(0xEBEDE9FE),
                sentQuoteBg = Color(0x33000000), sentQuoteBorder = hex(0xFFDDD6FE)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0B1026), sentBubbleColors = listOf(hex(0xFF7C4DFF)),
                sentTextColor = white, sentSubtextColor = Color(0xEBEDE9FE),
                sentQuoteBg = Color(0x33000000), sentQuoteBorder = hex(0xFFDDD6FE)
            )
        ),
        ChatThemeConfig(
            id = "anim_rain", name = "Rain", group = ChatThemeGroup.ANIMATED, animation = "rain",
            swatchColors = listOf(hex(0xFFC7D9EA), hex(0xFF8BB0D2)),
            light = ChatThemePalette(
                feedBg = hex(0xFFD5E3EF), sentBubbleColors = listOf(hex(0xFF4A7FB5)),
                sentTextColor = white, sentSubtextColor = Color(0xEBE2EEFA),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFBFDBFE)
            ),
            dark = ChatThemePalette(
                feedBg = hex(0xFF0F1C27), sentBubbleColors = listOf(hex(0xFF4A7FB5)),
                sentTextColor = white, sentSubtextColor = Color(0xEBE2EEFA),
                sentQuoteBg = Color(0x29000000), sentQuoteBorder = hex(0xFFBFDBFE)
            )
        )
    )

    private val BY_ID: Map<String, ChatThemeConfig> = ALL.associateBy { it.id }

    fun get(id: String?): ChatThemeConfig = BY_ID[id] ?: ALL.first()

    fun isValidId(id: String?): Boolean = !id.isNullOrBlank() && BY_ID.containsKey(id)
}
