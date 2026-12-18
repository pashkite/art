package com.pashkite.artium.feature.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** One action of the radial quick menu. */
internal data class QuickMenuItem(val labelKo: String, val icon: ImageVector, val enabled: Boolean = true, val onClick: () -> Unit)

/** The quick menu's five actions, in clockwise order from the top. */
internal fun quickMenuItems(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onEyedropper: () -> Unit,
    onFlipView: () -> Unit,
    onClearLayer: () -> Unit,
): List<QuickMenuItem> = listOf(
    QuickMenuItem("실행 취소", Icons.AutoMirrored.Filled.Undo, canUndo, onUndo),
    QuickMenuItem("다시 실행", Icons.AutoMirrored.Filled.Redo, canRedo, onRedo),
    QuickMenuItem("스포이트", Icons.Filled.Colorize, true, onEyedropper),
    QuickMenuItem("좌우 반전 보기", Icons.Filled.Flip, true, onFlipView),
    QuickMenuItem("레이어 지우기", Icons.Filled.DeleteSweep, true, onClearLayer),
)

/** Radius of the ring the buttons sit on, and each button's size (a 56dp target, above the 48dp minimum). */
private val RING_RADIUS = 92.dp
private val BUTTON_SIZE = 56.dp
private val ITEM_WIDTH = 88.dp

/**
 * Radial quick menu at [center] (screen px inside the canvas). Five 56dp round buttons on a ring, kept
 * inside the canvas near its edges. A tap outside closes it; an action runs and closes it.
 */
@Composable
internal fun RadialQuickMenu(center: Offset, items: List<QuickMenuItem>, onDismiss: () -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .semantics { contentDescription = "빠른 메뉴 닫기" }
            .testTag("studio_quick_menu"),
    ) {
        val density = LocalDensity.current
        val ringPx = with(density) { RING_RADIUS.toPx() } 
        val buttonPx = with(density) { BUTTON_SIZE.toPx() }
        val itemPx = with(density) { ITEM_WIDTH.toPx() }
        val margin = ringPx + buttonPx
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        // Keep the whole ring on screen even when the menu is opened near an edge.
        val cx = center.x.coerceIn(minOf(margin, wPx / 2f), maxOf(wPx - margin, wPx / 2f))
        val cy = center.y.coerceIn(minOf(margin, hPx / 2f), maxOf(hPx - margin, hPx / 2f))
        items.forEachIndexed { i, item ->
            val angle = -Math.PI / 2 + i * 2 * Math.PI / items.size
            val x = cx + ringPx * cos(angle).toFloat() - itemPx / 2f
            val y = cy + ringPx * sin(angle).toFloat() - buttonPx / 2f
            Column(
                Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.width(ITEM_WIDTH),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(BUTTON_SIZE)
                        .clip(CircleShape)
                        .background(if (item.enabled) StudioRaised else StudioBar)
                        .clickable(enabled = item.enabled) {
                            item.onClick()
                            onDismiss()
                        }
                        .semantics {
                            contentDescription = item.labelKo
                            role = Role.Button
                        }
                        .testTag("quick_menu_${i}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        tint = if (item.enabled) Color(0xFFE6E6E8) else Color(0xFF6A6A72),
                    )
                }
                Text(
                    item.labelKo,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFE6E6E8),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xAA000000))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}
