package com.example.ui.chat

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class BubbleAnchor { TL, TR, BL, BR }
enum class BubbleLayer { BEHIND, FRONT }

@Immutable
data class BubblePart(
    val anchor: BubbleAnchor,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val layer: BubbleLayer,
    val svg: String
)

@Immutable
data class BubbleStrip(
    val fill: Color,
    val stroke: Color?,
    val left: Float,
    val right: Float,
    val bottom: Float,
    val height: Float,
    val radius: Float
)

@Immutable
data class Sides(val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f, val left: Float = 0f)

@Immutable
data class BubbleStyle(
    val id: String,
    val name: String,
    val fill: Color,
    val stroke: Color?,
    val strokeWidth: Float,
    val radius: Float,
    val textColor: Color,
    val overhang: Sides,
    val pad: Sides,
    val strip: BubbleStrip? = null,
    val parts: List<BubblePart> = emptyList()
)

private data class BaseBody(val x: Float, val y: Float, val w: Float, val h: Float)

private val A = BaseBody(14f, 28f, 92f, 30f)
private val B = BaseBody(16f, 24f, 88f, 34f)

private fun makePart(
    base: BaseBody,
    anchor: BubbleAnchor,
    ox: Float,
    oy: Float,
    w: Float,
    h: Float,
    layer: BubbleLayer,
    inner: String
): BubblePart {
    val ax = if (anchor == BubbleAnchor.TL || anchor == BubbleAnchor.BL) base.x else base.x + base.w
    val ay = if (anchor == BubbleAnchor.TL || anchor == BubbleAnchor.TR) base.y else base.y + base.h
    return BubblePart(
        anchor = anchor,
        x = ox - ax,
        y = oy - ay,
        w = w,
        h = h,
        layer = layer,
        svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"${ox.toInt()} ${oy.toInt()} ${w.toInt()} ${h.toInt()}\" width=\"${w.toInt()}\" height=\"${h.toInt()}\">$inner</svg>"
    )
}

private fun pA(anchor: BubbleAnchor, ox: Int, oy: Int, w: Int, h: Int, layer: BubbleLayer, inner: String) =
    makePart(A, anchor, ox.toFloat(), oy.toFloat(), w.toFloat(), h.toFloat(), layer, inner)

private fun pB(anchor: BubbleAnchor, ox: Int, oy: Int, w: Int, h: Int, layer: BubbleLayer, inner: String) =
    makePart(B, anchor, ox.toFloat(), oy.toFloat(), w.toFloat(), h.toFloat(), layer, inner)

private fun out(s: String) = "<g stroke=\"#4E342E\" stroke-width=\"1.3\" stroke-linejoin=\"round\">$s</g>"
private fun s(top: Int = 0, right: Int = 0, bottom: Int = 0, left: Int = 0) = Sides(top.toFloat(), right.toFloat(), bottom.toFloat(), left.toFloat())
private val DARK_TEXT = Color(0xFF2B1B10)
private val OUTLINE_BROWN = Color(0xFF4E342E)

/**
 * Exact Kotlin port of ALL 24 original sticker-style animal chat bubbles from src/lib/chatBubbles.ts.
 * Every SVG part, overhang, pad, strip, fill, stroke, and radius matches the attached file verbatim.
 */
object ChatBubbles {
    const val DEFAULT_ID = "default"

    val ALL: List<BubbleStyle> = listOf(
        // 1. Default
        BubbleStyle("default", "Default", Color(0xFF0095F6), null, 0f, 18f, Color.White, s(), s()),

        // ---- Sticker set (14) ----
        BubbleStyle(
            "capybara", "Capybara", Color(0xFFD9A066), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(8, 0, 8, 14), s(0, 0, 0, 16), parts = listOf(
                pA(BubbleAnchor.TL, 24, 20, 24, 14, BubbleLayer.BEHIND, out("""<circle cx="30" cy="27" r="4.5" fill="#B8793F"/><circle cx="40" cy="26" r="4" fill="#B8793F"/>""")),
                pA(BubbleAnchor.BL, 28, 54, 14, 12, BubbleLayer.BEHIND, out("""<rect x="30" y="56" width="10" height="7" rx="3" fill="#B8793F"/>""")),
                pA(BubbleAnchor.BR, 80, 54, 14, 12, BubbleLayer.BEHIND, out("""<rect x="82" y="56" width="10" height="7" rx="3" fill="#B8793F"/>""")),
                pA(BubbleAnchor.TL, 0, 32, 32, 26, BubbleLayer.FRONT, out("""<rect x="2" y="34" width="26" height="20" rx="9" fill="#C98F55"/><circle cx="8" cy="42" r="1.6" fill="#4E342E" stroke="none"/><circle cx="20" cy="40" r="2" fill="#4E342E" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "frog", "Frog", Color(0xFF4CAF50), OUTLINE_BROWN, 1.3f, 13f, Color(0xFF10260F),
            s(10, 0, 6, 0), s(4, 0, 10, 0),
            strip = BubbleStrip(Color(0xFFFFF59D), null, 8f, 6f, 3f, 8f, 4f),
            parts = listOf(
                pA(BubbleAnchor.BL, 20, 54, 20, 12, BubbleLayer.BEHIND, out("""<rect x="22" y="56" width="16" height="6" rx="3" fill="#2E7D32"/>""")),
                pA(BubbleAnchor.BR, 82, 54, 20, 12, BubbleLayer.BEHIND, out("""<rect x="84" y="56" width="16" height="6" rx="3" fill="#2E7D32"/>""")),
                pA(BubbleAnchor.TL, 20, 18, 36, 16, BubbleLayer.FRONT, out("""<circle cx="30" cy="26" r="7" fill="#FFFFFF"/><circle cx="30" cy="26" r="3" fill="#212121" stroke="none"/><circle cx="48" cy="26" r="7" fill="#FFFFFF"/><circle cx="48" cy="26" r="3" fill="#212121" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "cat-dog", "Cat dog", Color(0xFFFFF3D6), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(15, 0, 0, 0), s(6, 0, 0, 0), parts = listOf(
                pA(BubbleAnchor.TL, 16, 13, 28, 26, BubbleLayer.FRONT, out("""<polygon points="20,28 22,15 30,23" fill="#FFA726"/><polygon points="30,23 38,15 40,28" fill="#FFA726"/><circle cx="30" cy="28" r="9" fill="#FFA726"/><circle cx="27" cy="27" r="1.4" fill="#4E342E" stroke="none"/><circle cx="33" cy="27" r="1.4" fill="#4E342E" stroke="none"/>""")),
                pA(BubbleAnchor.TR, 70, 14, 32, 26, BubbleLayer.FRONT, out("""<ellipse cx="76" cy="26" rx="3.5" ry="7" fill="#78909C"/><ellipse cx="94" cy="26" rx="3.5" ry="7" fill="#78909C"/><circle cx="85" cy="27" r="8.5" fill="#B0BEC5"/><circle cx="82" cy="26" r="1.4" fill="#4E342E" stroke="none"/><circle cx="88" cy="26" r="1.4" fill="#4E342E" stroke="none"/><circle cx="85" cy="30" r="1.8" fill="#4E342E" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "facepalm-cat", "Facepalm cat", Color.White, OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(9, 0, 0, 2), s(0, 22, 0, 22), parts = listOf(
                pA(BubbleAnchor.TR, 80, 30, 26, 18, BubbleLayer.FRONT, out("""<ellipse cx="96" cy="38" rx="10" ry="8" fill="#37474F" stroke="none"/>""")),
                pA(BubbleAnchor.TL, 12, 19, 26, 32, BubbleLayer.FRONT, out("""<polygon points="15,33 16,21 24,28" fill="#FFFFFF"/><polygon points="24,28 32,22 33,33" fill="#FFFFFF"/><circle cx="24" cy="38" r="11" fill="#FFFFFF"/><ellipse cx="24" cy="38" rx="9" ry="5" fill="#FFE0B2"/><path d="M17 36 v-5 M21 35 v-6 M25 35 v-6 M29 36 v-5" fill="none" stroke-linecap="round"/>"""))
            )
        ),
        BubbleStyle(
            "heart-frog", "Heart frog", Color(0xFFF8C8DC), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(20, 0, 0, 2), s(0, 0, 0, 22), parts = listOf(
                pA(BubbleAnchor.TL, 12, 26, 26, 26, BubbleLayer.FRONT, out("""<circle cx="24" cy="40" r="11" fill="#66BB6A"/><circle cx="19" cy="32" r="4.2" fill="#FFFFFF"/><circle cx="29" cy="32" r="4.2" fill="#FFFFFF"/><circle cx="19" cy="32" r="1.7" fill="#212121" stroke="none"/><circle cx="29" cy="32" r="1.7" fill="#212121" stroke="none"/><path d="M18 44 Q24 49 30 44" fill="none" stroke-linecap="round"/>""")),
                pA(BubbleAnchor.TR, 52, 8, 46, 22, BubbleLayer.FRONT, out("""<path transform="translate(62,22) scale(1.3)" d="M0 4 C-7 -2 -3 -8 0 -3 C3 -8 7 -2 0 4Z" fill="#E53935"/><path transform="translate(86,19)" d="M0 4 C-7 -2 -3 -8 0 -3 C3 -8 7 -2 0 4Z" fill="#E53935"/>"""))
            )
        ),
        BubbleStyle(
            "pig-shark", "Pig shark", Color(0xFFDDE8FF), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(8, 0, 0, 0), s(0, 30, 0, 34), parts = listOf(
                pA(BubbleAnchor.TR, 78, 16, 24, 20, BubbleLayer.BEHIND, out("""<polygon points="80,34 90,20 98,34" fill="#5C8BD9"/>""")),
                pA(BubbleAnchor.TL, 12, 22, 34, 34, BubbleLayer.FRONT, out("""<polygon points="20,36 22,25 29,33" fill="#F8A5B8"/><ellipse cx="28" cy="43" rx="12" ry="8" fill="#F8A5B8"/><ellipse cx="18" cy="44" rx="4.5" ry="3.5" fill="#F06292"/><circle cx="30" cy="40" r="1.5" fill="#4E342E" stroke="none"/>""")),
                pA(BubbleAnchor.TR, 72, 36, 34, 20, BubbleLayer.FRONT, out("""<ellipse cx="88" cy="46" rx="13" ry="7" fill="#5C8BD9"/><ellipse cx="88" cy="49" rx="9" ry="3" fill="#E3EBFA" stroke="none"/><circle cx="80" cy="44" r="1.4" fill="#4E342E" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "tongue-bear", "Tongue bear", Color(0xFFFFD1DC), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(8, 0, 0, 8), s(0, 0, 10, 26),
            strip = BubbleStrip(Color(0xFFE53935), OUTLINE_BROWN, 6f, 6f, 3f, 8f, 4f),
            parts = listOf(
                pA(BubbleAnchor.TL, 6, 22, 30, 14, BubbleLayer.BEHIND, out("""<circle cx="12" cy="30" r="4.5" fill="#8D5524"/><circle cx="28" cy="30" r="4.5" fill="#8D5524"/>""")),
                pA(BubbleAnchor.TL, 7, 27, 28, 26, BubbleLayer.FRONT, out("""<circle cx="20" cy="40" r="11" fill="#8D5524"/><ellipse cx="20" cy="45" rx="6" ry="4.5" fill="#F5D7B5"/><circle cx="20" cy="43" r="1.8" fill="#4E342E" stroke="none"/><circle cx="15" cy="37" r="1.4" fill="#212121" stroke="none"/><circle cx="25" cy="37" r="1.4" fill="#212121" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "shiba", "Shiba", Color(0xFFF6C97B), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(16, 6, 6, 4), s(0, 26, 0, 0), parts = listOf(
                pA(BubbleAnchor.TL, 1, 28, 16, 14, BubbleLayer.BEHIND, out("""<ellipse cx="9" cy="35" rx="6" ry="5" fill="#F6C97B"/>""")),
                pA(BubbleAnchor.BR, 72, 52, 28, 12, BubbleLayer.FRONT, out("""<ellipse cx="80" cy="58" rx="6" ry="3.5" fill="#FFFFFF"/><ellipse cx="92" cy="58" rx="6" ry="3.5" fill="#FFFFFF"/>""")),
                pA(BubbleAnchor.TR, 84, 12, 28, 36, BubbleLayer.FRONT, out("""<polygon points="86,26 88,13 95,21" fill="#F6C97B"/><polygon points="101,21 108,13 110,26" fill="#F6C97B"/><circle cx="98" cy="32" r="11" fill="#F6C97B"/><ellipse cx="98" cy="38" rx="8" ry="5" fill="#FFF3D6"/><circle cx="93" cy="30" r="1.4" fill="#212121" stroke="none"/><circle cx="103" cy="30" r="1.4" fill="#212121" stroke="none"/><circle cx="98" cy="35" r="2" fill="#212121" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "frog-chick", "Frog chick", Color(0xFFBFE6F5), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(12, 0, 0, 0), s(), parts = listOf(
                pA(BubbleAnchor.TL, 20, 14, 22, 20, BubbleLayer.BEHIND, out("""<circle cx="30" cy="24" r="8" fill="#66BB6A"/><circle cx="26" cy="19" r="3" fill="#FFFFFF"/><circle cx="34" cy="19" r="3" fill="#FFFFFF"/>""")),
                pA(BubbleAnchor.TR, 78, 16, 26, 18, BubbleLayer.BEHIND, out("""<circle cx="88" cy="25" r="7" fill="#FFEB3B"/><polygon points="94,26 100,28 94,30" fill="#FF9800"/>""")),
                pA(BubbleAnchor.BL, 26, 47, 10, 10, BubbleLayer.FRONT, """<circle cx="30" cy="52" r="2.5" fill="#FFFFFF"/>"""),
                pA(BubbleAnchor.BR, 86, 48, 10, 10, BubbleLayer.FRONT, """<circle cx="90" cy="53" r="3" fill="#FFFFFF"/>""")
            )
        ),
        BubbleStyle(
            "hungry-dog", "Hungry dog", Color(0xFFC84B31), OUTLINE_BROWN, 1.3f, 13f, Color.White,
            s(2, 12, 8, 14), s(0, 0, 0, 30), parts = listOf(
                pA(BubbleAnchor.TR, 102, 28, 20, 20, BubbleLayer.BEHIND, out("""<polygon points="104,36 118,30 116,44" fill="#C84B31"/>""")),
                pA(BubbleAnchor.BL, 32, 54, 14, 12, BubbleLayer.BEHIND, out("""<rect x="34" y="56" width="10" height="7" rx="3" fill="#A8602A"/>""")),
                pA(BubbleAnchor.BR, 80, 54, 14, 12, BubbleLayer.BEHIND, out("""<rect x="82" y="56" width="10" height="7" rx="3" fill="#A8602A"/>""")),
                pA(BubbleAnchor.TL, 0, 26, 34, 32, BubbleLayer.FRONT, out("""<ellipse cx="16" cy="40" rx="13" ry="11" fill="#E9A66B"/><ellipse cx="28" cy="34" rx="4" ry="9" fill="#A8602A"/><path d="M3 44 Q10 55 21 46 Z" fill="#7F1D1D"/><circle cx="11" cy="50" r="3" fill="#F06292"/><circle cx="4" cy="38" r="2.5" fill="#212121" stroke="none"/><circle cx="18" cy="36" r="1.8" fill="#212121" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "dino", "Dino", Color(0xFFA8E0E6), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(10, 12, 8, 14), s(0, 0, 0, 20), parts = listOf(
                pA(BubbleAnchor.TL, 36, 16, 30, 14, BubbleLayer.BEHIND, out("""<polygon points="39,28 44,18 49,28" fill="#4FA3B0"/><polygon points="53,28 58,18 63,28" fill="#4FA3B0"/>""")),
                pA(BubbleAnchor.TR, 64, 16, 30, 14, BubbleLayer.BEHIND, out("""<polygon points="67,28 72,18 77,28" fill="#4FA3B0"/><polygon points="81,28 86,18 91,28" fill="#4FA3B0"/>""")),
                pA(BubbleAnchor.TR, 102, 32, 20, 26, BubbleLayer.BEHIND, out("""<polygon points="104,34 118,48 104,56" fill="#A8E0E6"/>""")),
                pA(BubbleAnchor.BL, 32, 54, 14, 12, BubbleLayer.BEHIND, out("""<rect x="34" y="56" width="10" height="7" rx="3" fill="#6CC5D1"/>""")),
                pA(BubbleAnchor.BR, 80, 54, 14, 12, BubbleLayer.BEHIND, out("""<rect x="82" y="56" width="10" height="7" rx="3" fill="#6CC5D1"/>""")),
                pA(BubbleAnchor.TL, 0, 28, 32, 26, BubbleLayer.FRONT, out("""<rect x="2" y="30" width="26" height="22" rx="9" fill="#6CC5D1"/><circle cx="20" cy="38" r="2.2" fill="#212121" stroke="none"/><circle cx="6" cy="38" r="1.3" fill="#212121" stroke="none"/><polygon points="6,50 9,45 12,50" fill="#FFFFFF"/><polygon points="14,50 17,45 20,50" fill="#FFFFFF"/>"""))
            )
        ),
        BubbleStyle(
            "dachshund", "Dachshund", Color(0xFF6D4C41), Color(0xFF2E1E18), 1.3f, 13f, Color.White,
            s(0, 10, 8, 14), s(0, 0, 0, 26), parts = listOf(
                pA(BubbleAnchor.TR, 102, 24, 18, 22, BubbleLayer.BEHIND, out("""<polygon points="104,34 116,27 107,43" fill="#6D4C41"/>""")),
                pA(BubbleAnchor.BL, 24, 54, 26, 12, BubbleLayer.BEHIND, out("""<rect x="26" y="56" width="8" height="8" rx="3" fill="#4E342E"/><rect x="38" y="56" width="8" height="8" rx="3" fill="#4E342E"/>""")),
                pA(BubbleAnchor.BR, 76, 54, 26, 12, BubbleLayer.BEHIND, out("""<rect x="78" y="56" width="8" height="8" rx="3" fill="#4E342E"/><rect x="90" y="56" width="8" height="8" rx="3" fill="#4E342E"/>""")),
                pA(BubbleAnchor.TL, 0, 29, 30, 26, BubbleLayer.FRONT, out("""<ellipse cx="14" cy="40" rx="12" ry="9" fill="#8D6E63"/><ellipse cx="5" cy="44" rx="6" ry="4" fill="#A1887F"/><circle cx="2" cy="43" r="2" fill="#212121" stroke="none"/><ellipse cx="22" cy="45" rx="4" ry="8" fill="#4E342E"/><circle cx="14" cy="37" r="1.8" fill="#212121" stroke="none"/>"""))
            )
        ),
        BubbleStyle(
            "green-frog", "Green frog", Color(0xFFD8E8D0), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(4, 0, 0, 6), s(0, 12, 0, 26), parts = listOf(
                pA(BubbleAnchor.BR, 60, 44, 22, 12, BubbleLayer.FRONT, out("""<ellipse cx="70" cy="50" rx="9" ry="4" fill="#66BB6A"/>""")),
                pA(BubbleAnchor.TR, 90, 34, 14, 14, BubbleLayer.FRONT, out("""<circle cx="96" cy="40" r="4" fill="#FFD54F"/>""")),
                pA(BubbleAnchor.TL, 8, 24, 28, 34, BubbleLayer.FRONT, out("""<circle cx="22" cy="42" r="12" fill="#43A047"/><circle cx="15" cy="31" r="5" fill="#FFFFFF"/><circle cx="29" cy="31" r="5" fill="#FFFFFF"/><circle cx="15" cy="31" r="2.2" fill="#212121" stroke="none"/><circle cx="29" cy="31" r="2.2" fill="#212121" stroke="none"/><path d="M14 46 Q22 52 30 46" fill="none" stroke-linecap="round"/>"""))
            )
        ),
        BubbleStyle(
            "screamer", "Screamer", Color(0xFFF48FB1), OUTLINE_BROWN, 1.3f, 13f, DARK_TEXT,
            s(10, 12, 4, 0), s(0, 0, 0, 36), parts = listOf(
                pA(BubbleAnchor.TR, 48, 16, 26, 14, BubbleLayer.BEHIND, out("""<polygon points="50,28 60,18 72,28" fill="#F06292"/>""")),
                pA(BubbleAnchor.TR, 102, 22, 20, 42, BubbleLayer.BEHIND, out("""<polygon points="104,34 118,24 118,62 104,52" fill="#F06292"/>""")),
                pA(BubbleAnchor.TL, 6, 30, 44, 28, BubbleLayer.FRONT, out("""<ellipse cx="18" cy="43" rx="10" ry="11" fill="#B71C1C"/><rect x="12" y="33" width="12" height="4" fill="#FFFFFF"/><ellipse cx="18" cy="51" rx="5" ry="3" fill="#F06292"/><path d="M30 33 l6 3 l-6 3" fill="none" stroke-linecap="round"/>"""))
            )
        ),

        // ---- Animal set (9) ----
        BubbleStyle(
            "froggy", "Froggy", Color(0xFF4CAF50), null, 0f, 17f, Color(0xFF10260F),
            s(10, 0, 6, 0), s(4, 0, 0, 0), parts = listOf(
                pB(BubbleAnchor.BL, 22, 56, 20, 10, BubbleLayer.BEHIND, """<ellipse cx="32" cy="60" rx="9" ry="3.5" fill="#388E3C"/>"""),
                pB(BubbleAnchor.BR, 76, 56, 20, 10, BubbleLayer.BEHIND, """<ellipse cx="86" cy="60" rx="9" ry="3.5" fill="#388E3C"/>"""),
                pB(BubbleAnchor.TL, 25, 14, 38, 18, BubbleLayer.FRONT, """<circle cx="34" cy="22" r="7" fill="#FFFFFF" stroke="#388E3C" stroke-width="2"/><circle cx="34" cy="22" r="3" fill="#1B3A1E"/><circle cx="54" cy="22" r="7" fill="#FFFFFF" stroke="#388E3C" stroke-width="2"/><circle cx="54" cy="22" r="3" fill="#1B3A1E"/>""")
            )
        ),
        BubbleStyle(
            "kitty", "Kitty", Color(0xFFF2A65A), null, 0f, 17f, DARK_TEXT,
            s(16, 16, 0, 16), s(3, 0, 0, 20), parts = listOf(
                pB(BubbleAnchor.TL, 26, 8, 22, 22, BubbleLayer.BEHIND, """<polygon points="28,28 34,10 46,26" fill="#F2A65A"/><polygon points="32,25 35,16 41,25" fill="#F8BBD0"/>"""),
                pB(BubbleAnchor.TR, 58, 8, 22, 22, BubbleLayer.BEHIND, """<polygon points="60,26 72,10 78,28" fill="#F2A65A"/><polygon points="64,25 71,16 74,25" fill="#F8BBD0"/>"""),
                pB(BubbleAnchor.TR, 100, 28, 20, 26, BubbleLayer.BEHIND, """<path d="M103 50 Q118 50 114 32" stroke="#F2A65A" stroke-width="6" fill="none" stroke-linecap="round"/>"""),
                pB(BubbleAnchor.TR, 58, 24, 30, 14, BubbleLayer.FRONT, """<path d="M62 27 v8 M72 27 v8 M82 27 v8" stroke="#D9833B" stroke-width="3" stroke-linecap="round" fill="none"/>"""),
                pB(BubbleAnchor.TL, 0, 34, 36, 22, BubbleLayer.FRONT, """<circle cx="31" cy="38" r="2.2" fill="#3E2723"/><polygon points="15,42 21,42 18,46" fill="#E91E63"/><path d="M12 47 L2 45 M12 50 L2 52" stroke="#8D5A2B" stroke-width="1.2" stroke-linecap="round" fill="none"/>""")
            )
        ),
        BubbleStyle(
            "puppy", "Puppy", Color(0xFFC68B59), null, 0f, 17f, DARK_TEXT,
            s(10, 20, 4, 12), s(0, 0, 0, 36), parts = listOf(
                pB(BubbleAnchor.TR, 100, 14, 22, 30, BubbleLayer.BEHIND, """<path d="M103 38 Q116 30 112 18" stroke="#C68B59" stroke-width="6" fill="none" stroke-linecap="round"/>"""),
                pB(BubbleAnchor.TL, 4, 26, 46, 36, BubbleLayer.FRONT, """<ellipse cx="38" cy="40" rx="7" ry="13" fill="#7A4A25"/><ellipse cx="17" cy="44" rx="10" ry="8" fill="#E8C9A0"/><circle cx="10" cy="41" r="3.6" fill="#2B1B10"/><circle cx="29" cy="36" r="2.2" fill="#2B1B10"/><ellipse cx="20" cy="54" rx="3" ry="4" fill="#F06292"/>""")
            )
        ),
        BubbleStyle(
            "bunny", "Bunny", Color(0xFFF8BBD0), null, 0f, 17f, DARK_TEXT,
            s(28, 12, 0, 0), s(0, 0, 0, 22), parts = listOf(
                pB(BubbleAnchor.TL, 30, -4, 34, 32, BubbleLayer.BEHIND, """<ellipse cx="38" cy="13" rx="6" ry="14" fill="#F8BBD0"/><ellipse cx="38" cy="14" rx="3" ry="9" fill="#F48FB1"/><ellipse cx="56" cy="11" rx="6" ry="14" fill="#F8BBD0"/><ellipse cx="56" cy="12" rx="3" ry="9" fill="#F48FB1"/>"""),
                pB(BubbleAnchor.TR, 96, 36, 20, 20, BubbleLayer.BEHIND, """<circle cx="106" cy="46" r="8" fill="#FFFFFF" stroke="#F48FB1" stroke-width="1"/>"""),
                pB(BubbleAnchor.TL, 14, 32, 24, 22, BubbleLayer.FRONT, """<circle cx="30" cy="37" r="2.2" fill="#5D4037"/><circle cx="19" cy="42" r="2.4" fill="#E91E63"/><circle cx="28" cy="47" r="3" fill="#F48FB1"/>""")
            )
        ),
        BubbleStyle(
            "panda", "Panda", Color.White, Color(0xFF607D8B), 1.5f, 17f, Color(0xFF1F2A30),
            s(9, 0, 8, 4), s(0, 0, 0, 24), parts = listOf(
                pB(BubbleAnchor.TL, 24, 15, 38, 16, BubbleLayer.BEHIND, """<circle cx="32" cy="24" r="7" fill="#263238"/><circle cx="54" cy="24" r="7" fill="#263238"/>"""),
                pB(BubbleAnchor.BL, 28, 54, 18, 12, BubbleLayer.BEHIND, """<rect x="30" y="56" width="14" height="8" rx="4" fill="#263238"/>"""),
                pB(BubbleAnchor.BR, 74, 54, 18, 12, BubbleLayer.BEHIND, """<rect x="76" y="56" width="14" height="8" rx="4" fill="#263238"/>"""),
                pB(BubbleAnchor.TL, 8, 30, 30, 20, BubbleLayer.FRONT, """<ellipse cx="29" cy="38" rx="6" ry="5" fill="#263238"/><circle cx="29" cy="37" r="1.6" fill="#FFFFFF"/><circle cx="15" cy="43" r="3.2" fill="#263238"/>""")
            )
        ),
        BubbleStyle(
            "ducky", "Ducky", Color(0xFFFFD54F), null, 0f, 17f, DARK_TEXT,
            s(12, 0, 10, 16), s(0, 0, 0, 26), parts = listOf(
                pB(BubbleAnchor.BL, 24, 56, 18, 12, BubbleLayer.BEHIND, """<polygon points="26,66 33,58 40,66" fill="#FF9800"/>"""),
                pB(BubbleAnchor.BR, 70, 56, 18, 12, BubbleLayer.BEHIND, """<polygon points="72,66 79,58 86,66" fill="#FF9800"/>"""),
                pB(BubbleAnchor.TL, 32, 12, 18, 16, BubbleLayer.BEHIND, """<path d="M36 25 Q37 14 44 19" stroke="#FFD54F" stroke-width="4" fill="none" stroke-linecap="round"/>"""),
                pB(BubbleAnchor.TL, 0, 32, 36, 24, BubbleLayer.FRONT, """<ellipse cx="12" cy="42" rx="11" ry="5" fill="#FF9800"/><ellipse cx="11" cy="48" rx="9" ry="3.5" fill="#F57C00"/><circle cx="30" cy="36" r="2.4" fill="#3E2723"/>""")
            )
        ),
        BubbleStyle(
            "piggy", "Piggy", Color(0xFFF8A5B8), null, 0f, 17f, DARK_TEXT,
            s(15, 12, 6, 12), s(0, 0, 0, 26), parts = listOf(
                pB(BubbleAnchor.TL, 32, 9, 20, 20, BubbleLayer.BEHIND, """<polygon points="34,27 38,11 50,26" fill="#F06292"/>"""),
                pB(BubbleAnchor.TR, 56, 9, 18, 20, BubbleLayer.BEHIND, """<polygon points="58,26 68,11 72,27" fill="#F06292"/>"""),
                pB(BubbleAnchor.TR, 100, 32, 16, 18, BubbleLayer.BEHIND, """<path d="M103 46 Q114 44 112 38 Q110 33 106 38" stroke="#F06292" stroke-width="3" fill="none" stroke-linecap="round"/>"""),
                pB(BubbleAnchor.BL, 26, 55, 16, 10, BubbleLayer.BEHIND, """<ellipse cx="34" cy="60" rx="7" ry="4" fill="#F06292"/>"""),
                pB(BubbleAnchor.BR, 76, 55, 16, 10, BubbleLayer.BEHIND, """<ellipse cx="84" cy="60" rx="7" ry="4" fill="#F06292"/>"""),
                pB(BubbleAnchor.TL, 4, 32, 34, 20, BubbleLayer.FRONT, """<ellipse cx="14" cy="42" rx="9" ry="8" fill="#F06292"/><circle cx="11" cy="42" r="1.5" fill="#AD1457"/><circle cx="17" cy="42" r="1.5" fill="#AD1457"/><circle cx="31" cy="36" r="2.2" fill="#4A1428"/>""")
            )
        ),
        BubbleStyle(
            "foxy", "Foxy", Color(0xFFFF8A3D), null, 0f, 17f, DARK_TEXT,
            s(18, 20, 0, 10), s(0, 0, 0, 28), parts = listOf(
                pB(BubbleAnchor.TL, 26, 6, 22, 24, BubbleLayer.BEHIND, """<polygon points="28,28 34,8 46,26" fill="#FF8A3D"/><polygon points="33,26 35,15 41,25" fill="#3E2723"/>"""),
                pB(BubbleAnchor.TR, 56, 6, 22, 24, BubbleLayer.BEHIND, """<polygon points="58,26 68,8 76,28" fill="#FF8A3D"/><polygon points="63,25 68,15 72,26" fill="#3E2723"/>"""),
                pB(BubbleAnchor.TR, 100, 38, 24, 18, BubbleLayer.BEHIND, """<ellipse cx="110" cy="46" rx="9" ry="6" fill="#FF8A3D"/><ellipse cx="116" cy="47" rx="4" ry="4" fill="#FFF3E0"/>"""),
                pB(BubbleAnchor.TL, 6, 32, 30, 22, BubbleLayer.FRONT, """<ellipse cx="19" cy="45" rx="11" ry="8" fill="#FFF3E0"/><circle cx="10" cy="43" r="2.6" fill="#212121"/><circle cx="31" cy="36" r="2.2" fill="#212121"/>""")
            )
        ),
        BubbleStyle(
            "penguin", "Penguin", Color(0xFF2C3E66), null, 0f, 17f, Color.White,
            s(0, 0, 6, 13), s(0, 0, 0, 28), parts = listOf(
                pB(BubbleAnchor.BL, 26, 55, 20, 10, BubbleLayer.BEHIND, """<ellipse cx="36" cy="60" rx="8" ry="3.5" fill="#FFA726"/>"""),
                pB(BubbleAnchor.BR, 74, 55, 20, 10, BubbleLayer.BEHIND, """<ellipse cx="84" cy="60" rx="8" ry="3.5" fill="#FFA726"/>"""),
                pB(BubbleAnchor.TL, 0, 28, 36, 26, BubbleLayer.FRONT, """<circle cx="30" cy="35" r="3.4" fill="#FFFFFF"/><circle cx="30" cy="35" r="1.6" fill="#111111"/><polygon points="16,38 3,43 16,48" fill="#FFA726"/>""")
            )
        )
    )

    private val BY_ID: Map<String, BubbleStyle> = ALL.associateBy { it.id }

    fun get(id: String?): BubbleStyle = BY_ID[id] ?: ALL.first()

    fun isValidId(id: String?): Boolean = !id.isNullOrBlank() && BY_ID.containsKey(id)
}
