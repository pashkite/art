package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.media.AnimationTimelineController
import com.pashkite.artium.core.drawing.media.SpeechBubble
import com.pashkite.artium.core.drawing.media.WebtoonDocument
import com.pashkite.artium.core.drawing.media.WebtoonEngine
import com.pashkite.artium.core.drawing.media.WebtoonPanel
import com.pashkite.artium.core.model.RectFModel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WebtoonAndAnimationBridgeTest {

    @Test
    fun frameLayer_isTransparentInsidePanels_andWhiteInTheGutters() {
        val doc = WebtoonDocument(
            widthPx = 200, heightPx = 400,
            panels = listOf(WebtoonPanel(bounds = RectFModel(10f, 10f, 190f, 150f)), WebtoonPanel(bounds = RectFModel(10f, 180f, 190f, 390f))),
        )
        val layer = WebtoonEngine.renderFrameLayer(doc)
        assertThat(Color.alpha(layer.getPixel(100, 80))).isEqualTo(0) // inside panel 1: drawing shows through
        assertThat(layer.getPixel(100, 165)).isEqualTo(Color.WHITE) // gutter between panels
        assertThat(Color.alpha(layer.getPixel(10, 80))).isGreaterThan(200) // border
        val bubbles = WebtoonEngine.renderBubbleLayer(doc.copy(bubbles = listOf(SpeechBubble(bounds = RectFModel(20f, 20f, 120f, 80f), textKo = "안녕"))))
        assertThat(Color.alpha(bubbles.getPixel(70, 50))).isGreaterThan(200)
        assertThat(Color.alpha(bubbles.getPixel(150, 300))).isEqualTo(0)
    }

    @Test
    fun slices_coverTheWholePicture() {
        val tall = Bitmap.createBitmap(50, 1000, Bitmap.Config.ARGB_8888)
        val slices = WebtoonEngine.sliceBitmaps(tall, 300)
        assertThat(slices.map { it.height }).containsExactly(300, 300, 300, 100).inOrder()
    }

    @Test
    fun capturingIntoAFrame_scalesToTheFrameSize_andResizeKeepsFrames() {
        val anim = AnimationTimelineController(widthPx = 40, heightPx = 40, initialFrameCount = 2)
        val pic = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        anim.setFrameBitmap(1, pic)
        assertThat(anim.state.value.frames[1].bitmap.width).isEqualTo(40)
        assertThat(anim.state.value.frames[1].bitmap.getPixel(20, 20)).isEqualTo(Color.RED)
        anim.resize(80, 60)
        assertThat(anim.state.value.frames.map { it.bitmap.width to it.bitmap.height }).containsExactly(80 to 60, 80 to 60)
        assertThat(anim.state.value.frames[1].bitmap.getPixel(40, 30)).isEqualTo(Color.RED)
    }
}
