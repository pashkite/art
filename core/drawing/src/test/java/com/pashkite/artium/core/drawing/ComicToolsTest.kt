package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.drawing.layer.TextLayerContent
import com.pashkite.artium.core.drawing.tools.FontBook
import com.pashkite.artium.core.drawing.tools.Lettering
import com.pashkite.artium.core.drawing.tools.Panels
import com.pashkite.artium.core.drawing.tools.Tones
import com.pashkite.artium.core.drawing.vector.LineEditing
import com.pashkite.artium.core.drawing.vector.VectorLineartEngine
import com.pashkite.artium.core.model.*
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComicToolsTest {
    private val w = 600
    private val h = 500
    private val c = DrawingEngineController(widthPx = w, heightPx = h)
    private val live = LiveStrokeComposite(w, h)
    private val state get() = c.state.value

    @Before fun fonts() = FontBook.open(ApplicationProvider.getApplicationContext())

    private fun Bitmap.all() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    private fun Bitmap.ink() = all().sumOf { (it ushr 24).toLong() } / 255.0
    private fun differ(a: Bitmap, b: Bitmap, by: Int = 24): Int { val x = a.all(); val y = b.all(); return x.indices.count { i -> listOf(0, 8, 16, 24).any { s -> abs((x[i] shr s and 255) - (y[i] shr s and 255)) > by } } }

    private fun wave(id: String, y: Float, layer: String = "ink", brush: String = "brush_ink_gpen", size: Float = 14f, n: Int = 60): StrokeRecord {
        val pts = List(n) { Vec2(40f + it * 500f / (n - 1), y + 40f * sin(it * 2 * PI / (n - 1)).toFloat()) }
        // Pressed harder towards the end.
        val raw = pts.mapIndexed { i, p -> RawStylusPoint(p.x, p.y, i * 8L, 0.15f + 0.8f * i / n, 0f, 0f, StylusToolType.STYLUS, false, false) }
        return StrokeRecord(id, layer, raw, pts, DefaultBrushes.byId(brush).toStrokeStyle(0xFF101010L, size, 1f, 0), isVector = true, createdAtMs = 0L)
    }

    private fun paint(vararg s: StrokeRecord) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> s.forEach { StrokeRasterizer.renderStroke(b, it) } }

    private fun add(id: String, type: LayerType, props: LayerProps = LayerProps(id)) {
        c.execute(DocumentCommand.AddLayer(c.nextSeq(), 1L, layerId = id, layerType = type, props = props, insertIndex = state.layers.size)); c.selectLayer(id)
    }
    private fun checkScreen(what: String) {
        val a = c.renderScreen(live).all(); val b = c.renderComposite().all()
        assertWithMessage(what).that(a.indices.count { a[it] != b[it] }).isEqualTo(0)
    }

    // ---- lines ----

    @Test
    fun aHandleBendsTheLine_onlyUpToItsNeighbours_andKeepsItsThickness() {
        val s = wave("a", 200f)
        val on = LineEditing.handles(s, LineEditing.Detail.SOME)
        assertThat(on.first()).isEqualTo(0); assertThat(on.last()).isEqualTo(59); assertThat(on.size).isIn(5..16)
        assertThat(LineEditing.handles(s, LineEditing.Detail.MANY).size).isGreaterThan(on.size)
        val k = on.size / 2
        val p = s.renderedPoints
        val moved = LineEditing.moveHandle(s, on, k, Vec2(p[on[k]].x + 10f, p[on[k]].y - 60f))
        assertThat(moved.renderedPoints[on[k]].y).isWithin(0.01f).of(p[on[k]].y - 60f)
        for (i in p.indices) if (i <= on[k - 1] || i >= on[k + 1]) assertThat(moved.renderedPoints[i]).isEqualTo(p[i])
        assertThat(moved.vectorWidths).isEqualTo(LineEditing.widths(s))
        // Left as it is, a line looks the same with its thickness written down.
        assertThat(differ(paint(s), paint(LineEditing.fixed(s)), 3)).isEqualTo(0)
        val thick = LineEditing.thicken(s, on, k, 2f)
        assertThat(thick.vectorWidths[on[k]]).isWithin(0.05f).of(LineEditing.widths(s)[on[k]] * 2)
        assertThat(thick.vectorWidths[on[k - 1]]).isWithin(0.01f).of(LineEditing.widths(s)[on[k - 1]])
    }

    @Test
    fun cuttingAndJoining_leaveTheLineAsItLooked() {
        for (brush in listOf("brush_ink_gpen", "brush_cel")) {
            val s = wave("a", 200f, brush = brush)
            val (a, b) = LineEditing.cut(s, 24)!!
            assertThat(a.strokeId).isEqualTo("a")
            assertWithMessage(brush).that(differ(paint(s), paint(a, b), 90)).isLessThan(60)
            val whole = LineEditing.join(b, a)
            assertThat(whole.renderedPoints.size).isAtLeast(60)
            assertWithMessage(brush).that(differ(paint(s), paint(whole), 90)).isLessThan(120)
        }
        val far = LineEditing.join(wave("a", 100f), wave("b", 300f))
        for (i in 1 until far.renderedPoints.size) assertThat(hypot(far.renderedPoints[i].x - far.renderedPoints[i - 1].x, far.renderedPoints[i].y - far.renderedPoints[i - 1].y)).isLessThan(13f)
        assertThat(LineEditing.cut(wave("a", 1f), 0)).isNull()
    }

    @Test
    fun whatAnEraserLeavesOfALine_keepsItsThickness() {
        val s = wave("a", 200f, size = 20f)
        val across = listOf(Vec2(300f, 100f), Vec2(300f, 300f))
        val before = LineEditing.widths(s)
        val left = VectorLineartEngine.eraseVectorStrokes(listOf(s), across, 10f, EraseMode.PARTIAL)
        assertThat(left).hasSize(2)
        assertThat(left[1].vectorWidths.last()).isWithin(0.01f).of(before.last())
        assertThat(left[1].vectorWidths.first()).isGreaterThan(before[28])
        val cross = StrokeRecord("x", "ink", emptyList(), listOf(Vec2(200f, 50f), Vec2(200f, 400f)), s.style, createdAtMs = 0L)
        val upTo = VectorLineartEngine.eraseVectorStrokes(listOf(s, cross), listOf(Vec2(60f, 220f)), 20f, EraseMode.INTERSECTION).first { it.strokeId != "x" }
        val near = s.renderedPoints.indices.minBy { abs(s.renderedPoints[it].x - 200f) }
        assertThat(upTo.vectorWidths.first()).isWithin(0.8f).of(before[near])
        assertThat(upTo.vectorWidths.last()).isWithin(0.01f).of(before.last())
    }

    @Test
    fun changedLines_keepTheirPlace_areUndone_andSaved() {
        add("ink", LayerType.VECTOR)
        for ((i, y) in listOf(100f, 200f, 300f).withIndex()) wave("s$i", y).let { c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = "ink", stroke = it)) }
        val before = c.renderComposite().all()
        val ink = { state.layers.first { it.id == "ink" }.vectorStrokes }
        assertThat(LineEditing.pick(ink(), Vec2(40f, 205f), 20f)).isEqualTo(1)
        assertThat(LineEditing.pick(ink(), Vec2(40f, 460f), 20f)).isEqualTo(-1)
        val moved = LineEditing.shift(ink()[1], 0f, 60f)
        c.previewLines("ink", listOf(moved)); checkScreen("preview")
        c.execute(DocumentCommand.ChangeLines(c.nextSeq(), 1L, layerId = "ink", strokes = listOf(moved)))
        checkScreen("moved")
        assertThat(ink().map { it.strokeId }).containsExactly("s0", "s1", "s2").inOrder()
        val (a, b) = LineEditing.cut(ink()[0], 30)!!
        c.execute(DocumentCommand.ChangeLines(c.nextSeq(), 1L, layerId = "ink", strokes = listOf(a, b), removed = listOf("s2")))
        assertThat(ink()).hasSize(3); checkScreen("cut")
        val file = File.createTempFile("lines", ".artium"); c.saveAtomic(file)
        val other = DrawingEngineController(widthPx = w, heightPx = h)
        other.loadDocument(com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec.load(file))
        assertThat(other.renderComposite().all().contentEquals(c.renderComposite().all())).isTrue()
        c.undo(); c.undo(); checkScreen("undone")
        assertThat(c.renderComposite().all().contentEquals(before)).isTrue()
    }

    // ---- lettering ----

    private fun text(t: String, look: TextLook? = TextLook(), size: Float = 40f, at: Vec2 = Vec2(300f, 250f)) = TextLayerContent(t, at, size, 0xFF111111, look = look)
    private fun draw(t: TextLayerContent) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Lettering.draw(Canvas(it), t) }

    @Test
    fun olderText_looksAsBefore_alsoWhenItIsChangedForTheFirstTime() {
        val old = text("안녕하세요\nABC", look = null, at = Vec2(80f, 120f))
        val now = Lettering.modern(old)
        assertThat(now.look).isNotNull()
        assertThat(differ(draw(old), draw(now), 120)).isLessThan(40)
    }

    @Test
    fun everyFontOfTheApp_hasKoreanLetters_ofItsOwn() {
        val pictures = FontBook.BUILT_IN.filter { it.id.startsWith("app:") }.map { f ->
            assertWithMessage(f.name).that(FontBook.has(f.id)).isTrue()
            assertWithMessage(f.name).that(FontBook.faceOrDefault(f.id)).isNotEqualTo(android.graphics.Typeface.DEFAULT)
            draw(text("뷁한글", TextLook(font = f.id))).also { assertThat(it.ink()).isGreaterThan(300.0) }
        }
        for (i in pictures.indices) for (k in 0 until i) assertThat(differ(pictures[i], pictures[k])).isGreaterThan(200)
        // An unknown font is replaced, not left out.
        assertThat(draw(text("한글", TextLook(font = "file:0000"))).ink()).isGreaterThan(200.0)
        assertThat(FontBook.looksLikeFont(ByteArray(4000))).isFalse()
    }

    @Test
    fun textStaysInsideItsBounds_inEveryDirection() {
        for (look in listOf(TextLook(), TextLook(vertical = true), TextLook(rotationDeg = 30f, outlinePx = 5f), TextLook(side = TextSide.RIGHT, letterSpacing = 0.1f), TextLook(vertical = true, side = TextSide.LEFT, lineSpacing = 1.5f))) {
            val t = text("세로 쓰기ー\n「안녕…」, 네.", look, 32f)
            val r = Lettering.bounds(t)
            val b = draw(t)
            assertThat(b.ink()).isGreaterThan(300.0)
            var out = 0
            for (y in 0 until h) for (x in 0 until w) if (b.getPixel(x, y) ushr 24 > 60 && !r.contains(x + 0.5f, y + 0.5f)) out++
            assertWithMessage("$look").that(out).isAtMost(3)
        }
        val (across, down) = Lettering.size(text("가나다라마", TextLook(vertical = true)))
        assertThat(down).isGreaterThan(across * 3)
    }

    @Test
    fun balloons_differInShape_holdTheirText_andPointWithTheirTail() {
        val shapes = BalloonShape.entries.filter { it != BalloonShape.NONE }
        val pictures = shapes.map { shape ->
            val (hw, hh) = Lettering.fit(text("이것은\n말풍선"), shape)
            val b = draw(text("이것은\n말풍선").let { it.copy(look = TextLook(balloon = Balloon(shape, hw, hh, tail = Vec2(420f, 430f)))) })
            assertWithMessage("$shape inside").that(b.getPixel(300, (250 + hh * 0.7f).toInt()) ushr 24).isGreaterThan(200)
            if (shape != BalloonShape.THOUGHT) assertWithMessage("$shape tail").that((-3..3).any { b.getPixel(418 + it, 427) ushr 24 > 100 }).isTrue()
            assertThat(b.getPixel(150, 430) ushr 24).isEqualTo(0)
            b
        }
        for (i in pictures.indices) for (k in 0 until i) assertWithMessage("${shapes[i]} ${shapes[k]}").that(differ(pictures[i], pictures[k])).isGreaterThan(250)
    }

    // ---- tones ----

    @Test
    fun tones_coverAsMuchPaperAsTheySay_andFade() {
        for (kind in listOf(ToneKind.DOTS, ToneKind.LINES, ToneKind.GRID, ToneKind.SAND)) for (d in listOf(0.1f, 0.35f, 0.5f, 0.8f)) {
            val share = Tones.render(w, h, ToneSpec(kind, 12f, d)).ink() / (w * h)
            assertWithMessage("$kind $d").that(share).isWithin(0.03).of(d.toDouble())
        }
        val fade = Tones.render(w, h, ToneSpec(ToneKind.DOTS, 10f, 0.8f, densityEnd = 0f, from = Vec2(0f, 0f), to = Vec2(0f, 500f)))
        fun band(y: Int) = Bitmap.createBitmap(fade, 0, y, w, 50).ink() / (w * 50)
        assertThat(band(0)).isWithin(0.06).of(0.76); assertThat(band(225)).isWithin(0.06).of(0.4); assertThat(band(450)).isLessThan(0.08)
        val focus = Tones.render(w, h, ToneSpec(ToneKind.FOCUS, 20f, 0.4f, center = Vec2(200f, 200f)))
        assertThat(Bitmap.createBitmap(focus, 160, 170, 80, 60).ink()).isEqualTo(0.0)
        assertThat(focus.ink()).isGreaterThan(20_000.0)
        assertThat(Tones.render(w, h, ToneSpec(ToneKind.SPEED, 20f, 0.4f)).ink()).isGreaterThan(8_000.0)
        // The same settings always give the same picture.
        assertThat(focus.sameAs(Tones.render(w, h, ToneSpec(ToneKind.FOCUS, 20f, 0.4f, center = Vec2(200f, 200f))))).isTrue()
    }

    // ---- panels ----

    @Test
    fun aLineCutsThePanelsItCrosses_leavingTheGutter() {
        val one = PanelSpec(frames = listOf(Panels.box(50f, 50f, 550f, 450f)), gutterX = 20f, gutterY = 30f)
        val two = Panels.cut(one, Vec2(20f, 250f), Panels.straighten(Vec2(20f, 250f), Vec2(580f, 262f)))
        assertThat(two.frames).hasSize(2)
        assertThat(two.frames[0].maxOf { it.y }).isWithin(0.1f).of(235f); assertThat(two.frames[1].minOf { it.y }).isWithin(0.1f).of(265f)
        val three = Panels.cut(two, Vec2(300f, 270f), Vec2(300f, 460f))
        assertThat(three.frames).hasSize(3)
        assertThat(three.frames[1].maxOf { it.x }).isWithin(0.1f).of(290f)
        // Too short a line cuts nothing; a slanted one keeps its slant.
        assertThat(Panels.cut(one, Vec2(200f, 200f), Vec2(260f, 200f)).frames).hasSize(1)
        val slanted = Panels.cut(one, Vec2(250f, 30f), Vec2(350f, 470f))
        assertThat(slanted.frames[0].map { it.x }.distinct().size).isGreaterThan(2)
        val again = Panels.join(three, 1, 2)
        assertThat(again.frames).hasSize(2)
        assertThat(again.frames[1].minOf { it.x }).isWithin(0.1f).of(50f); assertThat(again.frames[1].maxOf { it.x }).isWithin(0.1f).of(550f)
        assertThat(Panels.at(three, Vec2(500f, 400f))).isEqualTo(2); assertThat(Panels.at(three, Vec2(5f, 5f))).isEqualTo(-1)
        for (l in Panels.Layout.entries) for ((pw, ph) in listOf(600 to 500, 800 to 6400)) {
            val s = Panels.layout(l, pw, ph)
            assertThat(s.frames).isNotEmpty()
            for (f in s.frames) for (p in f) { assertThat(p.x).isAtLeast(0f); assertThat(p.x).isAtMost(pw.toFloat()); assertThat(p.y).isAtMost(ph.toFloat()) }
        }
    }

    // ---- as layers ----

    @Test
    fun textTonesAndPanels_areDrawnInTilesAsInTheWhole_andSurviveSavingAndUndo() {
        val paper = state.layers[0].id
        add("tone", LayerType.TONE, LayerProps("tone", tone = ToneSpec(density = 0.4f), blendMode = BlendModeType.MULTIPLY))
        add("frames", LayerType.PANELS, LayerProps("frames", panels = Panels.layout(Panels.Layout.PAGE, w, h)))
        add("say", LayerType.TEXT)
        c.execute(DocumentCommand.SetText(c.nextSeq(), 1L, layerId = "say", text = TextSpec("안녕", Vec2(200f, 200f), 40f, 0xFF111111, look = TextLook(balloon = Balloon(tail = Vec2(300f, 350f))))))
        checkScreen("start")
        for (masked in listOf(false, true)) {
            if (masked) c.execute(DocumentCommand.LayerMask(c.nextSeq(), 1L, layerId = "tone", action = MaskAction.SHOW_SELECTION, selectionPolygon = Panels.box(100f, 100f, 420f, 400f)))
            c.selectLayer(paper)
            for (y in listOf(120f, 300f)) {
                c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = paper, stroke = wave("p$y$masked", y, paper, "brush_cel", 40f)))
                checkScreen("stroke $y $masked")
            }
        }
        c.selectLayer("tone")
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = "tone", stroke = wave("m", 420f, "tone", "brush_cel", 50f), onMask = true))
        checkScreen("tone painted")
        c.previewLayerProps("tone", state.layers[1].props.copy(tone = ToneSpec(ToneKind.LINES))); checkScreen("preview"); c.endPreview(); checkScreen("after preview")
        val picture = c.renderComposite().all()
        val file = File.createTempFile("comic", ".artium"); c.saveAtomic(file)
        val other = DrawingEngineController(widthPx = w, heightPx = h)
        other.loadDocument(com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec.load(file))
        assertThat(other.renderComposite().all().contentEquals(picture)).isTrue()
        repeat(5) { c.undo(); checkScreen("undo $it") }
        repeat(5) { c.redo() }
        assertThat(c.renderComposite().all().contentEquals(picture)).isTrue()
        // Outside of the panels there is only paper.
        assertThat(c.renderComposite().getPixel(5, 5)).isEqualTo(Color.WHITE)
    }
}
