package com.example.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.caverock.androidsvg.SVG

private val svgCache = object : LinkedHashMap<String, SVG>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SVG>?): Boolean = size > 128
}

private fun cachedSvg(markup: String): SVG? {
    synchronized(svgCache) {
        svgCache[markup]?.let { return it }
    }
    val parsed = runCatching { SVG.getFromString(markup) }.getOrNull() ?: return null
    synchronized(svgCache) { svgCache[markup] = parsed }
    return parsed
}

/**
 * Renders any of the 24 exact LiveConnect chat bubbles with SVG parts drawn at their exact
 * anchor/layer offsets using androidsvg so every animal silhouette stretches cleanly to any text size.
 */
@Composable
fun StyledBubble(
    style: BubbleStyle,
    modifier: Modifier = Modifier,
    overrideGradient: List<Color>? = null,
    overrideFill: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val isDefault = style.id == ChatBubbles.DEFAULT_ID
    val shape = RoundedCornerShape(style.radius.dp)
    val behindParts = remember(style.id) { style.parts.filter { it.layer == BubbleLayer.BEHIND } }
    val frontParts = remember(style.id) { style.parts.filter { it.layer == BubbleLayer.FRONT } }

    Box(
        modifier = modifier.padding(
            top = style.overhang.top.dp,
            end = style.overhang.right.dp,
            bottom = style.overhang.bottom.dp,
            start = style.overhang.left.dp
        )
    ) {
        // Custom layout lets parts overhang freely outside the body bounds while sizing strictly to body!
        Layout(
            content = {
                // Slot 0: Body + optional strip + padded content
                val bodyBgMod = if (isDefault && !overrideGradient.isNullOrEmpty() && overrideGradient.size >= 2) {
                    Modifier.background(Brush.linearGradient(overrideGradient), shape)
                } else {
                    val fill = if (isDefault && overrideFill != null) overrideFill else style.fill
                    Modifier.background(fill, shape)
                }
                val borderMod = if (style.stroke != null && style.strokeWidth > 0f) {
                    Modifier.border(style.strokeWidth.dp, style.stroke, shape)
                } else Modifier

                Box(modifier = Modifier.clip(shape).then(bodyBgMod).then(borderMod)) {
                    style.strip?.let { strip ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(
                                    start = strip.left.dp,
                                    end = strip.right.dp,
                                    bottom = strip.bottom.dp
                                )
                                .height(strip.height.dp)
                                .clip(RoundedCornerShape(strip.radius.dp))
                                .background(strip.fill)
                                .then(
                                    if (strip.stroke != null) Modifier.border(1.3.dp, strip.stroke, RoundedCornerShape(strip.radius.dp))
                                    else Modifier
                                )
                        )
                    }
                    Box(
                        modifier = Modifier.padding(
                            top = (8f + style.pad.top).dp,
                            end = (12f + style.pad.right).dp,
                            bottom = (8f + style.pad.bottom).dp,
                            start = (12f + style.pad.left).dp
                        ),
                        content = content
                    )
                }

                // Slot 1: Behind + front SVG parts overlay drawn in native Canvas
                if (behindParts.isNotEmpty() || frontParts.isNotEmpty()) {
                    // Marker placeholder — behind parts drawn before body below via Canvas measure!
                    SvgPartsCanvas(parts = behindParts)
                    SvgPartsCanvas(parts = frontParts)
                }
            }
        ) { measurables, constraints ->
            val bodyPlaceable = measurables[0].measure(constraints)
            val bw = bodyPlaceable.width
            val bh = bodyPlaceable.height
            val partsConstraints = Constraints.fixed(bw, bh)
            val behindPlaceable = measurables.getOrNull(1)?.measure(partsConstraints)
            val frontPlaceable = measurables.getOrNull(2)?.measure(partsConstraints)

            layout(bw, bh) {
                behindPlaceable?.place(0, 0)
                bodyPlaceable.place(0, 0)
                frontPlaceable?.place(0, 0)
            }
        }
    }
}

@Composable
private fun SvgPartsCanvas(parts: List<BubblePart>) {
    Canvas(modifier = Modifier) {
        val densityScale = density
        val bw = size.width
        val bh = size.height
        val canvas = drawContext.canvas.nativeCanvas
        for (part in parts) {
            val svg = cachedSvg(part.svg) ?: continue
            val pw = part.w * densityScale
            val ph = part.h * densityScale
            val left = when (part.anchor) {
                BubbleAnchor.TL, BubbleAnchor.BL -> part.x * densityScale
                BubbleAnchor.TR, BubbleAnchor.BR -> bw + part.x * densityScale
            }
            val top = when (part.anchor) {
                BubbleAnchor.TL, BubbleAnchor.TR -> part.y * densityScale
                BubbleAnchor.BL, BubbleAnchor.BR -> bh + part.y * densityScale
            }
            canvas.save()
            canvas.translate(left, top)
            svg.setDocumentWidth(pw)
            svg.setDocumentHeight(ph)
            svg.renderToCanvas(canvas)
            canvas.restore()
        }
    }
}
