package com.pashkite.artium.feature.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** Hue (0..360), saturation and value (0..1) of an opaque colour, and conversions. */
data class Hsv(val h: Float, val s: Float, val v: Float) {
    fun toArgb(): Long = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL

    companion object {
        fun fromArgb(argb: Long): Hsv {
            val out = FloatArray(3)
            android.graphics.Color.colorToHSV(argb.toInt(), out)
            return Hsv(out[0], out[1], out[2])
        }
    }
}

/** "#RRGGBB" for an ARGB colour. */
fun argbToHex(argb: Long): String = "#%06X".format(argb and 0xFFFFFFL)

/** Parses "#RGB", "#RRGGBB" or "RRGGBB" (case-insensitive) to opaque ARGB; null if invalid. */
fun parseHexColor(text: String): Long? {
    val t = text.trim().removePrefix("#")
    val full = when (t.length) {
        3 -> t.map { "$it$it" }.joinToString("")
        6 -> t
        else -> return null
    }
    val rgb = full.toLongOrNull(16) ?: return null
    return 0xFF000000L or rgb
}

/**
 * Saturation/brightness square + hue bar + hex field + recent colours. [onColorChanging] is called
 * while dragging (brush colour follows live); [onColorCommitted] once a pick is finished, so it can
 * be added to the recent colours.
 */
@Composable
fun ColorPicker(
    colorArgb: Long,
    recentColors: List<Long>,
    onColorChanging: (Long) -> Unit,
    onColorCommitted: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Hue is kept separately so it survives greys (where it cannot be recovered from the colour).
    var hsv by remember { mutableStateOf(Hsv.fromArgb(colorArgb)) }
    // Follow colour changes made elsewhere (eyedropper, palette) without fighting the user's drag.
    LaunchedEffect(colorArgb) {
        if (hsv.toArgb() != (colorArgb and 0xFFFFFFFFL)) {
            val incoming = Hsv.fromArgb(colorArgb)
            hsv = if (incoming.s == 0f || incoming.v == 0f) incoming.copy(h = hsv.h) else incoming
        }
    }

    fun update(next: Hsv) {
        hsv = next
        onColorChanging(next.toArgb())
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(hsv.toArgb()))
                    .border(1.dp, Color.Gray, RoundedCornerShape(8.dp)),
            )
            Text(
                "색상 ${hsv.h.toInt()}° · 채도 ${(hsv.s * 100).toInt()}% · 명도 ${(hsv.v * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
            )
        }

        // Saturation (x) / value (y) square for the current hue.
        val hueColor = Color(Hsv(hsv.h, 1f, 1f).toArgb())
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    fun at(p: Offset) = hsvFromSquare(p, size.width.toFloat(), size.height.toFloat())
                    detectTapGestures { p ->
                        val next = hsv.copy(s = at(p).first, v = at(p).second)
                        update(next)
                        onColorCommitted(next.toArgb())
                    }
                }
                .pointerInput(Unit) {
                    fun at(p: Offset) = hsvFromSquare(p, size.width.toFloat(), size.height.toFloat())
                    detectDragGestures(
                        onDragEnd = { onColorCommitted(hsv.toArgb()) },
                    ) { change, _ ->
                        change.consume()
                        val (s, v) = at(change.position)
                        update(hsv.copy(s = s, v = v))
                    }
                },
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val c = Offset(hsv.s * size.width, (1f - hsv.v) * size.height)
            drawCircle(Color.White, radius = 9f, center = c, style = Stroke(width = 3f))
            drawCircle(Color.Black, radius = 11f, center = c, style = Stroke(width = 1f))
        }

        // Hue bar.
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        val next = hsv.copy(h = (p.x / size.width).coerceIn(0f, 1f) * 360f)
                        update(next)
                        onColorCommitted(next.toArgb())
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { onColorCommitted(hsv.toArgb()) }) { change, _ ->
                        change.consume()
                        update(hsv.copy(h = (change.position.x / size.width).coerceIn(0f, 1f) * 360f))
                    }
                },
        ) {
            val stops = (0..6).map { Color(Hsv(it * 60f % 360f, 1f, 1f).toArgb()) }
            drawRect(Brush.horizontalGradient(stops.dropLast(1) + Color(Hsv(359.9f, 1f, 1f).toArgb())))
            val x = hsv.h / 360f * size.width
            drawCircle(Color.White, radius = size.height * 0.42f, center = Offset(x, size.height / 2f), style = Stroke(width = 3f))
        }

        var hexDraft by remember(hsv) { mutableStateOf(argbToHex(hsv.toArgb())) }
        OutlinedTextField(
            value = hexDraft,
            onValueChange = { text ->
                hexDraft = text.take(7)
                parseHexColor(hexDraft)?.let { parsed ->
                    hsv = Hsv.fromArgb(parsed)
                    onColorChanging(parsed)
                    onColorCommitted(parsed)
                }
            },
            label = { Text("HEX") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (recentColors.isNotEmpty()) {
            Text("최근 색", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(recentColors) { argb ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(1.dp, Color.Gray, CircleShape)
                            .clickable {
                                hsv = Hsv.fromArgb(argb)
                                onColorChanging(argb)
                                onColorCommitted(argb)
                            },
                    )
                }
            }
        }
    }
}

private fun hsvFromSquare(p: Offset, w: Float, h: Float): Pair<Float, Float> =
    (p.x / w).coerceIn(0f, 1f) to (1f - p.y / h).coerceIn(0f, 1f)

/** Most recent first, without duplicates, at most [max] entries. */
fun pushRecentColor(recent: List<Long>, argb: Long, max: Int = 16): List<Long> =
    (listOf(argb) + recent.filter { it != argb }).take(max)
