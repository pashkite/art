package com.pashkite.artium.feature.learning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.content.ColorScience
import kotlin.math.roundToInt

/**
 * Paint picker for colour exercises: the exercise palette as swatches and, when the exercise allows
 * free colour, hue / saturation / value sliders. The readout shows the measured hue, saturation and
 * perceptual lightness with the same formulas the colour evaluator uses, so learners can check a
 * colour before painting with it.
 */
@Composable
fun PracticeColorBar(
    spec: PracticeColorSpec,
    selectedArgb: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measured = ColorScience.measure(selectedArgb)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .size(28.dp)
                    .background(Color(selectedArgb.toInt()), CircleShape)
                    .border(1.dp, Color(0xFF94A3B8), CircleShape),
            )
            Text(
                (if (measured.isNeutral) "무채색" else "색상 ${measured.hueDeg.roundToInt()}°") +
                    " · 채도 ${(measured.saturation * 100).roundToInt()}% · 명도 ${(measured.lightness * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.testTag("practice_color_readout"),
            )
        }
        if (spec.palette.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(spec.palette) { argb ->
                    val selected = argb == selectedArgb
                    Box(
                        Modifier
                            .size(if (selected) 38.dp else 32.dp)
                            .background(Color(argb.toInt()), CircleShape)
                            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color(0xFFCBD5E1), CircleShape)
                            .clickable { onSelect(argb) }
                            .semantics { contentDescription = "팔레트 색 #%06X".format(argb and 0xFFFFFFL) }
                            .testTag("practice_swatch"),
                    )
                }
            }
        }
        // With a palette the sliders are optional and start folded to save canvas space; free-colour-only
        // exercises need them, so they start open.
        var slidersOpen by remember { mutableStateOf(spec.palette.isEmpty()) }
        if (spec.freeColor && spec.palette.isNotEmpty()) {
            TextButton(onClick = { slidersOpen = !slidersOpen }) { Text(if (slidersOpen) "색 직접 조절 접기" else "색 직접 조절 열기") }
        }
        if (spec.freeColor && slidersOpen) {
            // Slider state follows the chosen colour; a palette tap moves the sliders too.
            var hue by remember { mutableFloatStateOf(measured.hueDeg.toFloat()) }
            var sat by remember { mutableFloatStateOf(measured.saturation.toFloat()) }
            var value by remember { mutableFloatStateOf(measured.value.toFloat()) }
            // Resync only when the colour changed from outside (a palette tap), not after our own slider
            // moves: a grey has no hue, so resyncing then would snap the hue slider back to 0.
            var lastEmitted by remember { mutableStateOf(selectedArgb) }
            if (selectedArgb != lastEmitted) {
                hue = measured.hueDeg.toFloat()
                sat = measured.saturation.toFloat()
                value = measured.value.toFloat()
                lastEmitted = selectedArgb
            }
            fun emit() {
                val argb = hsvToArgb(hue, sat, value)
                lastEmitted = argb
                onSelect(argb)
            }
            HsvSlider("색상", hue, 0f..360f, "${hue.roundToInt()}°") { hue = it; emit() }
            HsvSlider("채도", sat, 0f..1f, "${(sat * 100).roundToInt()}%") { sat = it; emit() }
            HsvSlider("밝기", value, 0f..1f, "${(value * 100).roundToInt()}%") { value = it; emit() }
        }
    }
}

@Composable
private fun HsvSlider(label: String, v: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(36.dp))
        Slider(value = v, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f).testTag("practice_slider_$label"))
        Text(shown, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
    }
}
