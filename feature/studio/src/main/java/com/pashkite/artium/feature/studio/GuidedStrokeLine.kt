package com.pashkite.artium.feature.studio

import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.PerspectiveGuideConfig
import com.pashkite.artium.core.drawing.assist.RulerGuide
import com.pashkite.artium.core.drawing.assist.RulerSnap
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.Vec2

/**
 * The on-screen line of a stroke in progress for tools without a brush preview (eraser, liquify,
 * smudge-type brushes), laid on the ruler and perspective guides the same way as
 * `snapToPerspective(snapToRuler(points))`.
 *
 * Each frame adds only the points that arrived since the last frame, so the work per frame does not
 * grow with the length of the stroke. Anything that would move a point already drawn (another
 * stroke, a pan or zoom, a guide change, or a perspective snap that turns to another direction)
 * rebuilds the line from the first point, exactly as a fresh line would be.
 */
internal class GuidedStrokeLine(private val out: Sink) {
    /** Where the line goes: a path in the app, a list in tests. */
    interface Sink {
        fun reset()
        fun moveTo(x: Float, y: Float)
        fun lineTo(x: Float, y: Float)
    }

    private var first: RawStylusPoint? = null
    private var last: RawStylusPoint? = null
    private var count = 0
    private var snaps = false
    private var ruler: RulerGuide? = null
    private var perspective: PerspectiveGuideConfig? = null
    private var viewport: ViewportTransform? = null
    private var rulerSnap: RulerSnap? = null
    private var origin = Vec2(0f, 0f)
    private var direction: Vec2? = null

    /** Number of times the line was started over (tests). */
    var rebuilds = 0
        private set

    /** Brings the line up to [points]; [snapToGuides] is false for tools that ignore the guides. */
    fun update(
        points: List<RawStylusPoint>,
        snapToGuides: Boolean,
        ruler: RulerGuide?,
        perspective: PerspectiveGuideConfig,
        viewport: ViewportTransform,
    ) {
        if (points.isEmpty()) {
            reset()
            return
        }
        val head = points[0]
        val sameStroke = head === first && count in 1..points.size && points[count - 1] === last
        val sameView = snapToGuides == snaps && viewport == this.viewport &&
            (!snapToGuides || (ruler == this.ruler && perspective == this.perspective))
        if (!sameStroke || !sameView) {
            first = head
            snaps = snapToGuides
            this.ruler = ruler
            this.perspective = perspective
            this.viewport = viewport
            rulerSnap = if (snapToGuides) RulerSnap.of(ruler, Vec2(head.x, head.y)) else null
            origin = onRuler(head)
            count = 0
        }
        // The perspective snap takes its direction from the whole stroke, start to pen.
        val dir = if (snapToGuides && points.size >= 2) {
            DrawingGuides.perspectiveSnapDirection(origin, onRuler(points[points.size - 1]), perspective)
        } else {
            null
        }
        if (dir != direction) count = 0
        direction = dir
        if (count == 0) {
            out.reset()
            rebuilds++
        }
        for (i in count until points.size) {
            var p = onRuler(points[i])
            if (dir != null) p = DrawingGuides.snapAlong(p, origin, dir)
            val s = viewport.documentToScreen(p.x, p.y)
            if (i == 0) out.moveTo(s.x, s.y) else out.lineTo(s.x, s.y)
        }
        count = points.size
        last = points[points.size - 1]
    }

    private fun reset() {
        first = null
        last = null
        count = 0
        direction = null
        out.reset()
    }

    private fun onRuler(p: RawStylusPoint): Vec2 {
        val v = Vec2(p.x, p.y)
        return rulerSnap?.snap(v) ?: v
    }
}
