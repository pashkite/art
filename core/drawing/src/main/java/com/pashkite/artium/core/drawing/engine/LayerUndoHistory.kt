package com.pashkite.artium.core.drawing.engine

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.StrokeDamage
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.SparseRaster

/**
 * Memory-bounded undo/redo for the layer stack.
 *
 * The earlier history kept a deep copy of *every* layer bitmap for each step. At 1080x1080 that is
 * ~4.7 MB per layer per stroke, so 200 steps of a 3-layer drawing held ~2.8 GB of native memory and
 * the app could be killed during an ordinary drawing session.
 *
 * This history relies on one invariant of [DrawingEngineController]: a bitmap that has been published
 * in [CanvasState.layers] is never drawn on again (commands draw on a copy). Under that invariant a
 * step only has to keep
 * - the layer metadata (order, props, vector strokes) before and after the step, and
 * - for each layer whose pixels changed in place, the before/after pixels of each changed tile rectangle,
 * - full bitmaps only for layers that cannot be rebuilt from a neighbouring state (a deleted layer,
 *   a layer that did not exist before, or a bitmap whose size changed).
 * Undo rebuilds the previous state from the current one by pasting the "before" rectangles into a
 * copy of the current bitmap; redo pastes the "after" rectangles the same way.
 *
 * Steps are evicted from the oldest end when either [maxDepth] or [maxBytes] is exceeded; the most
 * recent step is always kept so a single large edit can still be undone.
 */
internal class LayerUndoHistory(
    private val maxDepth: Int,
    private val maxBytes: Long,
    /** Makes the mutable copy of a layer bitmap that undo and redo paste into. */
    private val copyBitmap: (Bitmap) -> Bitmap = { it.copy(Bitmap.Config.ARGB_8888, true) },
) {
    class PixelPatch(val left: Int, val top: Int, val before: Bitmap, val after: Bitmap) {
        val bytes: Long get() = before.allocationByteCount.toLong() + after.allocationByteCount.toLong()
    }

    class Step(
        val beforeLayers: List<DrawingLayer>,
        val afterLayers: List<DrawingLayer>,
        /** Bitmaps of [beforeLayers] that are not present (by identity) in the after state. */
        val beforeOnlyBitmaps: Map<String, Bitmap>,
        /** Bitmaps of [afterLayers] that are not present (by identity) in the before state. */
        val afterOnlyBitmaps: Map<String, Bitmap>,
        val patches: Map<String, List<PixelPatch>>,
        /** Layers whose bitmap is the same on both sides; taken from the canvas being left. */
        val shared: Set<String>,
        /** Sequence id of the command this step applied. */
        val commandSequenceId: Long,
        /** Whether that command was private/reference (undo/redo markers copy this flag). */
        val commandIsPrivate: Boolean,
    ) {
        val bytes: Long = patches.values.sumOf { list -> list.sumOf { it.bytes } } +
            beforeOnlyBitmaps.values.sumOf { it.allocationByteCount.toLong() } +
            afterOnlyBitmaps.values.sumOf { it.allocationByteCount.toLong() }
    }

    private val undoSteps = ArrayDeque<Step>()
    private val redoSteps = ArrayDeque<Step>()
    private var scratchA: IntArray = IntArray(0)
    private var scratchB: IntArray = IntArray(0)

    val undoDepth: Int get() = undoSteps.size
    val redoDepth: Int get() = redoSteps.size
    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    /** Bytes currently held by undo and redo steps (patches and unrecoverable bitmaps). */
    val retainedBytes: Long get() = undoSteps.sumOf { it.bytes } + redoSteps.sumOf { it.bytes }

    fun clear() {
        undoSteps.clear()
        redoSteps.clear()
    }

    fun peekUndo(): Step? = undoSteps.lastOrNull()
    fun peekRedo(): Step? = redoSteps.lastOrNull()

    /**
     * Records the transition [before] -> [after]. A layer whose bitmap was replaced by a same-size
     * bitmap (a stroke drawn on a copy, a transform result) is stored as each changed tile rectangle only.
     */
    fun record(
        before: List<DrawingLayer>,
        after: List<DrawingLayer>,
        commandSequenceId: Long,
        commandIsPrivate: Boolean,
        damage: StrokeDamage? = null,
    ) {
        val afterById = after.associateBy { it.id }

        val patches = HashMap<String, List<PixelPatch>>()
        val beforeOnly = HashMap<String, Bitmap>()
        val afterOnly = HashMap<String, Bitmap>()
        // Layers whose pixels are identical on both sides: rebuilt from the canvas they return to.
        val shared = HashSet<String>()

        for (b in before) {
            val bBmp = b.rasterBitmap ?: continue
            val aBmp = afterById[b.id]?.rasterBitmap
            when {
                aBmp === bBmp -> shared += b.id
                aBmp != null && aBmp.width == bBmp.width && aBmp.height == bBmp.height -> {
                    val changed = diffPatches(bBmp, aBmp, damage?.takeIf { it.source === bBmp && it.target === aBmp })
                    if (changed.isNotEmpty()) patches[b.id] = changed else shared += b.id
                }
                else -> beforeOnly[b.id] = bBmp
            }
        }
        for (a in after) {
            val aBmp = a.rasterBitmap ?: continue
            if (a.id in patches || a.id in shared) continue
            afterOnly[a.id] = aBmp
        }
        val rebuiltBefore = patches.keys + beforeOnly.keys + shared
        val rebuiltAfter = patches.keys + afterOnly.keys + shared

        undoSteps.addLast(
            Step(
                beforeLayers = before.map { if (it.id in rebuiltBefore) it.copy(rasterBitmap = null) else it },
                afterLayers = after.map { if (it.id in rebuiltAfter) it.copy(rasterBitmap = null) else it },
                beforeOnlyBitmaps = beforeOnly,
                afterOnlyBitmaps = afterOnly,
                shared = shared,
                patches = patches,
                commandSequenceId = commandSequenceId,
                commandIsPrivate = commandIsPrivate,
            ),
        )
        redoSteps.clear()
        trim()
    }

    /** Returns the layer list before the most recent step, rebuilt from [current]; null if none. */
    fun undo(current: List<DrawingLayer>): Pair<Step, List<DrawingLayer>>? {
        val step = undoSteps.lastOrNull() ?: return null
        val rebuilt = rebuild(step.beforeLayers, current, step.beforeOnlyBitmaps, step, useBefore = true)
        redoSteps.addLast(step)
        undoSteps.removeLast()
        return step to rebuilt
    }

    /** Returns the layer list after the most recently undone step, rebuilt from [current]; null if none. */
    fun redo(current: List<DrawingLayer>): Pair<Step, List<DrawingLayer>>? {
        val step = redoSteps.lastOrNull() ?: return null
        val rebuilt = rebuild(step.afterLayers, current, step.afterOnlyBitmaps, step, useBefore = false)
        undoSteps.addLast(step)
        redoSteps.removeLast()
        trim()
        return step to rebuilt
    }

    private fun trim() {
        while (undoSteps.size > maxDepth) undoSteps.removeFirst()
        var total = retainedBytes
        while (total > maxBytes && undoSteps.size > 1) {
            total -= undoSteps.removeFirst().bytes
        }
    }

    private fun rebuild(
        targetLayers: List<DrawingLayer>,
        current: List<DrawingLayer>,
        storedBitmaps: Map<String, Bitmap>,
        step: Step,
        useBefore: Boolean,
    ): List<DrawingLayer> {
        val currentById = current.associateBy { it.id }
        fun currentBitmap(id: String): Bitmap = currentById[id]?.rasterBitmap
            ?: error("Undo history is out of sync: layer $id has no bitmap on the canvas")
        return targetLayers.map { layer ->
            val changed = step.patches[layer.id]
            when {
                changed != null -> {
                    val copy = copyBitmap(currentBitmap(layer.id))
                    for (patch in changed) {
                        paste(copy, if (useBefore) patch.before else patch.after, patch.left, patch.top)
                    }
                    layer.copy(rasterBitmap = copy)
                }
                layer.id in storedBitmaps -> layer.copy(rasterBitmap = storedBitmaps.getValue(layer.id))
                layer.id in step.shared -> {
                    val bitmap = currentBitmap(layer.id)
                    // The composite cache recognises layers by identity: an untouched layer stays the same object.
                    currentById.getValue(layer.id).takeIf { sameExceptBitmap(it, layer) }
                        ?: layer.copy(rasterBitmap = bitmap)
                }
                else -> layer
            }
        }
    }

    /** By reference, so long stroke lists are never compared. A false negative only costs a cache miss. */
    private fun sameExceptBitmap(a: DrawingLayer, b: DrawingLayer): Boolean =
        a.type == b.type && a.props === b.props && a.maskBitmap === b.maskBitmap &&
            a.vectorStrokes === b.vectorStrokes && a.textContent === b.textContent && a.isPrivate == b.isPrivate

    /** Full scan for arbitrary commands, with two bounded buffers and no gaps between distant edits. */
    private fun diffPatches(before: Bitmap, after: Bitmap, damage: StrokeDamage?): List<PixelPatch> {
        val side = SparseRaster.SIDE
        val n = minOf(side, before.width) * minOf(side, before.height)
        if (scratchA.size < n) {
            scratchA = IntArray(n)
            scratchB = IntArray(n)
        }
        val patches = mutableListOf<PixelPatch>()
        for (top in 0 until before.height step side) {
            val h = minOf(side, before.height - top)
            for (left in 0 until before.width step side) {
                if (damage != null && !damage.mayChange(left, top)) continue
                val w = minOf(side, before.width - left)
                before.getPixels(scratchA, 0, w, left, top, w, h)
                after.getPixels(scratchB, 0, w, left, top, w, h)
                var minX = w
                var minY = h
                var maxX = -1
                var maxY = -1
                for (y in 0 until h) {
                    val row = y * w
                    var x = 0
                    while (x < w && scratchA[row + x] == scratchB[row + x]) x++
                    if (x == w) continue
                    minX = minOf(minX, x)
                    minY = minOf(minY, y)
                    maxY = y
                    x = w - 1
                    while (scratchA[row + x] == scratchB[row + x]) x--
                    maxX = maxOf(maxX, x)
                }
                if (maxX < 0) continue
                val x = left + minX
                val y = top + minY
                val pw = maxX - minX + 1
                val ph = maxY - minY + 1
                patches += PixelPatch(x, y, crop(before, x, y, pw, ph), crop(after, x, y, pw, ph))
            }
        }
        return patches
    }

    private fun crop(source: Bitmap, x: Int, y: Int, w: Int, h: Int): Bitmap {
        // Drawn with SRC so premultiplied pixels are copied exactly (no unpremultiply round trip).
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            source,
            android.graphics.Rect(x, y, x + w, y + h),
            android.graphics.Rect(0, 0, w, h),
            SRC_PAINT,
        )
        return out
    }

    private fun paste(target: Bitmap, patch: Bitmap, left: Int, top: Int) {
        Canvas(target).drawBitmap(patch, left.toFloat(), top.toFloat(), SRC_PAINT)
    }

    private companion object {
        val SRC_PAINT = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
            isFilterBitmap = false
            isAntiAlias = false
        }
    }
}
