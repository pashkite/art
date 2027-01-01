package com.pashkite.artium.feature.studio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pashkite.artium.core.drawing.engine.CanvasState
import com.pashkite.artium.core.drawing.engine.DrawingEngineController

/*
 * ADR-0116: the studio's bars and palettes read the canvas through [chromeView], so committing a stroke
 * no longer recomposes the whole studio. A stroke replaces the active layer's bitmap and bumps the
 * history counters on every commit; the bars and palettes show none of that. The few panels that do
 * show layers (layer lists, layer thumbnails, the file panel's layer count, the timelapse step count)
 * read the controller's state themselves, so only they follow each stroke.
 */

/**
 * The canvas as the studio chrome sees it: everything except what a stroke changes on every commit
 * (the layer list with its bitmaps, history depths, command count, revision, recovery checkpoints).
 * Two chrome views of states that differ only in those fields are equal.
 *
 * A composable given a chrome view must not read [CanvasState.layers], [CanvasState.commandCount],
 * [CanvasState.revision], [CanvasState.undoDepth], [CanvasState.redoDepth] or
 * [CanvasState.checkpoints]: they are empty or zero here. Read them from the controller instead.
 */
internal fun CanvasState.chromeView(): CanvasState = copy(
    layers = emptyList(),
    undoDepth = 0,
    redoDepth = 0,
    commandCount = 0,
    revision = 0L,
    checkpoints = emptyList(),
)

/**
 * The controller's state as a [chromeView] that only changes (and only recomposes its readers) when a
 * field the chrome shows changes. Equal views keep the same instance, so composables given it skip.
 * Collection follows the lifecycle: it pauses while the studio is in the background.
 */
@Composable
internal fun DrawingEngineController.rememberChromeState(): State<CanvasState> {
    val source = state.collectAsStateWithLifecycle()
    return remember(source) { derivedStateOf(structuralEqualityPolicy()) { source.value.chromeView() } }
}

/**
 * One value read from the controller's state that recomposes its readers only when it changes, for
 * panels that need a single changing field (a layer count, the command count) next to the chrome.
 */
@Composable
internal fun <T> DrawingEngineController.rememberCanvasValue(select: (CanvasState) -> T): State<T> {
    val source = state.collectAsStateWithLifecycle()
    return remember(source) { derivedStateOf(structuralEqualityPolicy()) { select(source.value) } }
}

/** A layer as a list shows it: what changes when a layer is added, renamed or set up, not when it is drawn on. */
internal data class LayerOutline(
    val id: String,
    val type: com.pashkite.artium.core.model.LayerType,
    val props: com.pashkite.artium.core.model.LayerProps,
    val isPrivate: Boolean,
    val hasMask: Boolean,
)

/** The layers' outline, bottom first. Strokes leave it unchanged. */
internal fun CanvasState.layerOutline(): List<LayerOutline> =
    layers.map { LayerOutline(it.id, it.type, it.props, it.isPrivate, it.maskBitmap != null) }
