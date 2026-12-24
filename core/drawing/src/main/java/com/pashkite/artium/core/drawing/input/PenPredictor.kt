package com.pashkite.artium.core.drawing.input

import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor

/** Where the pen will probably be when the next frame is shown. Only for display; never part of a stroke. */
class PenPredictor(view: View) {
    private val predictor = MotionEventPredictor.newInstance(view)

    fun record(event: MotionEvent) = predictor.record(event)

    /** Screen position a frame ahead, or null while nothing can be said. */
    fun ahead(): Pair<Float, Float>? {
        val event = predictor.predict() ?: return null
        return (event.x to event.y).also { event.recycle() }
    }
}
