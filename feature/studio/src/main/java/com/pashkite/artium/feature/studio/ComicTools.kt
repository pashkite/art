package com.pashkite.artium.feature.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.TextLayerContent
import com.pashkite.artium.core.drawing.tools.Lettering
import com.pashkite.artium.core.drawing.tools.Panels
import com.pashkite.artium.core.drawing.vector.LineEditing
import com.pashkite.artium.core.model.BalloonShape
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.PanelSpec
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.TextLook
import com.pashkite.artium.core.model.TextSpec
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/* Tools that take hold of things on the canvas: vector lines, lettering and comic panels (ADR-0037). */

/** What a pen on the canvas does to things that can be held. All places are in document pixels. */
interface CanvasObjects {
    /** [reach]: how far from a handle still counts as on it. */
    fun down(at: Vec2, reach: Float)
    fun drag(to: Vec2)
    fun up(moved: Boolean)
    /** A second finger came down: everything is as before. */
    fun cancel()
    fun draw(scope: DrawScope, toScreen: (Vec2) -> Offset)
}

private val Accent = Color(0xFF4F46E5)

private fun DrawScope.handle(at: Offset, held: Boolean = false, color: Color = Accent) {
    drawCircle(Color.White, 7.dp.toPx(), at)
    drawCircle(color, if (held) 6.dp.toPx() else 4.dp.toPx(), at)
}

private fun DrawScope.outline(points: List<Offset>, closed: Boolean, color: Color = Color(0xFF8FB4FF), dashed: Boolean = false) {
    if (points.size < 2) return
    val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; if (closed) close() }
    drawPath(path, Color(0x99000000), style = Stroke(3f))
    drawPath(path, color, style = Stroke(1.5f, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 6f)) else null))
}

private fun Vec2.to(o: Vec2) = hypot(x - o.x, y - o.y)

/** Changes finished lines of a vector layer. */
class LineEditor(private val controller: DrawingEngineController, private val edited: () -> Unit, private val tell: (String) -> Unit) : CanvasObjects {
    enum class Mode(val labelKo: String) { BEND("휘기"), WIDTH("굵기"), MOVE("옮기기"), CUT("자르기"), JOIN("잇기") }

    var mode by mutableStateOf(Mode.BEND)
    var detail by mutableStateOf(LineEditing.Detail.SOME)
    var picked by mutableStateOf<String?>(null)
        private set

    private val layer: DrawingLayer? get() = controller.state.value.let { s -> s.layers.firstOrNull { it.id == s.activeLayerId } }?.takeIf { it.type == LayerType.VECTOR }
    val line: StrokeRecord? get() = picked?.let { id -> layer?.vectorStrokes?.firstOrNull { it.strokeId == id } }

    private var start: StrokeRecord? = null
    private var handles = emptyList<Int>()
    private var held = -1
    private var from = Vec2(0f, 0f)
    private var reach = 1f
    /** The line as it is while the pen moves it. */
    private var working by mutableStateOf<StrokeRecord?>(null)

    fun release() { if (start != null || working != null) cancel(); picked = null }

    override fun down(at: Vec2, reach: Float) {
        val layer = layer ?: return tell("선 편집은 벡터 레이어의 선에 쓸 수 있습니다. 벡터 레이어를 고르세요.")
        this.reach = reach; from = at; held = -1; start = null
        val current = line
        if (current != null && (mode == Mode.BEND || mode == Mode.WIDTH)) {
            handles = LineEditing.handles(current, detail)
            val near = handles.indices.minByOrNull { current.renderedPoints[handles[it]].to(at) }
            if (near != null && current.renderedPoints[handles[near]].to(at) <= reach) { held = near; start = current; return }
        }
        val i = LineEditing.pick(layer.vectorStrokes, at, reach)
        if (i < 0) { picked = null; return }
        val hit = LineEditing.fixed(layer.vectorStrokes[i])
        when {
            mode == Mode.CUT -> {
                val p = hit.renderedPoints.indices.minBy { hit.renderedPoints[it].to(at) }
                val parts = LineEditing.cut(hit, p)
                if (parts == null) tell("선의 가운데를 누르면 그 자리에서 잘립니다.") else { change(listOf(parts.first, parts.second)); picked = parts.second.strokeId }
            }
            mode == Mode.JOIN && current != null && current.strokeId != hit.strokeId -> change(listOf(LineEditing.join(current, hit)), listOf(hit.strokeId))
            else -> {
                val same = picked == hit.strokeId
                picked = hit.strokeId
                if (mode == Mode.MOVE) start = hit
                // Held between two handles, the line gets one there for as long as the pen is down.
                else if (same && mode != Mode.JOIN) {
                    val p = hit.renderedPoints.indices.minBy { hit.renderedPoints[it].to(at) }
                    handles = (LineEditing.handles(hit, detail) + p).distinct().sorted(); held = handles.indexOf(p); start = hit
                }
            }
        }
    }

    override fun drag(to: Vec2) {
        val s = start ?: return
        val next = when (mode) {
            Mode.BEND -> LineEditing.moveHandle(s, handles, held, LineEditing.fixed(s).renderedPoints[handles[held]].let { Vec2(it.x + to.x - from.x, it.y + to.y - from.y) })
            // Up or to the right makes it thicker.
            Mode.WIDTH -> LineEditing.thicken(s, handles, held, 2f.pow((to.x - from.x - (to.y - from.y)) / (reach * 4f)).coerceIn(0.1f, 10f))
            Mode.MOVE -> LineEditing.shift(s, to.x - from.x, to.y - from.y)
            else -> return
        }
        working = next
        // Layers with very many points are drawn again only when the pen is lifted; the line itself always shows.
        val layer = layer ?: return
        if (layer.vectorStrokes.size <= 400 && layer.vectorStrokes.sumOf { it.renderedPoints.size } <= 12_000) controller.previewLines(layer.id, listOf(next))
    }

    override fun up(moved: Boolean) {
        val next = working
        start = null; held = -1; working = null
        controller.endPreview()
        if (next != null && moved) change(listOf(next))
    }

    override fun cancel() { start = null; held = -1; working = null; controller.endPreview() }

    private fun change(strokes: List<StrokeRecord>, removed: List<String> = emptyList()) {
        val layer = layer ?: return
        controller.execute(DocumentCommand.ChangeLines(controller.nextSeq(), System.currentTimeMillis(), layerId = layer.id, isPrivateOrReference = layer.isExcludedFromTimelapse(), strokes = strokes, removed = removed))
        edited()
    }

    fun apply(what: (StrokeRecord) -> StrokeRecord) { line?.let { change(listOf(what(it))) } }
    fun thicker(factor: Float) = apply { LineEditing.thicken(it, emptyList(), null, factor) }
    fun smooth() = apply(LineEditing::smooth)
    fun recolour() = apply { it.copy(style = it.style.copy(colorArgb = controller.state.value.selectedColorArgb)) }
    fun rebrush() = apply { s ->
        val c = controller.state.value
        LineEditing.withBrush(s, c.selectedBrush.toStrokeStyle(c.selectedColorArgb, c.brushSizePx, c.brushOpacity, 0))
    }
    fun delete() { line?.let { change(emptyList(), listOf(it.strokeId)); release() } }

    override fun draw(scope: DrawScope, toScreen: (Vec2) -> Offset): Unit = with(scope) {
        val s = working ?: line ?: return@with
        val p = s.renderedPoints
        outline(p.map(toScreen), closed = false)
        if (mode == Mode.BEND || mode == Mode.WIDTH) {
            val on = if (working != null) handles else LineEditing.handles(s, detail)
            on.forEachIndexed { k, i -> if (i in p.indices) handle(toScreen(p[i]), working != null && k == held) }
        } else for (i in listOf(0, p.lastIndex)) if (i in p.indices) handle(toScreen(p[i]))
    }
}

/** Places text and speech balloons and changes them again. */
class LetteringEditor(private val controller: DrawingEngineController, private val edited: () -> Unit, private val ask: (Vec2) -> Unit, private val rewrite: () -> Unit) : CanvasObjects {
    private enum class Hold { NONE, BODY, SIZE, TAIL }

    private var hold = Hold.NONE
    private var before: TextLayerContent? = null
    private var now: TextLayerContent? = null
    private var from = Vec2(0f, 0f)
    private var chosenBefore = false

    val layer: DrawingLayer? get() = controller.state.value.let { s -> s.layers.firstOrNull { it.id == s.activeLayerId } }?.takeIf { it.type == LayerType.TEXT && it.textContent != null }
    val content: TextLayerContent? get() = layer?.textContent?.let(Lettering::modern)

    private fun corner(t: TextLayerContent) = t.look?.balloon?.takeIf { it.shape != BalloonShape.NONE }?.let { Vec2(t.position.x + it.halfWidth, t.position.y + it.halfHeight) }
        ?: Lettering.bounds(t).let { Vec2(it.right, it.bottom) }

    override fun down(at: Vec2, reach: Float) {
        from = at; now = null; hold = Hold.NONE
        val mine = content
        before = mine
        if (mine != null) {
            val tail = mine.look?.balloon?.tail
            if (tail != null && tail.to(at) <= reach) { hold = Hold.TAIL; return }
            if (corner(mine).to(at) <= reach) { hold = Hold.SIZE; return }
        }
        val s = controller.state.value
        val hit = s.layers.lastOrNull { it.type == LayerType.TEXT && it.props.visible && it.textContent?.let { t -> Lettering.bounds(Lettering.modern(t)).contains(at.x, at.y) } == true }
        chosenBefore = hit != null && hit.id == s.activeLayerId
        if (hit != null) { controller.selectLayer(hit.id); before = content; hold = Hold.BODY }
    }

    override fun drag(to: Vec2) {
        val t = before ?: return
        val look = t.look ?: return
        val dx = to.x - from.x; val dy = to.y - from.y
        val next = when (hold) {
            Hold.BODY -> t.copy(position = Vec2(t.position.x + dx, t.position.y + dy), look = look.copy(balloon = look.balloon?.let { b -> b.copy(tail = b.tail?.let { Vec2(it.x + dx, it.y + dy) }) }))
            Hold.TAIL -> t.copy(look = look.copy(balloon = look.balloon?.copy(tail = to)))
            Hold.SIZE -> {
                val b = look.balloon?.takeIf { it.shape != BalloonShape.NONE }
                if (b != null) t.copy(look = look.copy(balloon = b.copy(halfWidth = abs(to.x - t.position.x).coerceAtLeast(12f), halfHeight = abs(to.y - t.position.y).coerceAtLeast(12f))))
                else t.copy(fontSizePx = (t.fontSizePx * to.to(t.position) / from.to(t.position).coerceAtLeast(1f)).coerceIn(6f, 1200f))
            }
            Hold.NONE -> return
        }
        now = next
        layer?.let { l -> controller.previewLayer(l.id) { it.copy(textContent = next) } }
    }

    override fun up(moved: Boolean) {
        val next = now; val was = hold
        now = null; hold = Hold.NONE
        controller.endPreview()
        when {
            moved && next != null -> set(next)
            !moved && was == Hold.BODY && chosenBefore -> rewrite()
            !moved && was == Hold.NONE -> ask(from)
        }
    }

    override fun cancel() { now = null; hold = Hold.NONE; controller.endPreview() }

    fun set(t: TextLayerContent) {
        val l = layer ?: return
        if (l.textContent == t) return controller.endPreview()
        controller.execute(
            DocumentCommand.SetText(controller.nextSeq(), System.currentTimeMillis(), layerId = l.id, text = TextSpec(t.text, t.position, t.fontSizePx, t.colorArgb, t.bold, t.look)),
        )
        edited()
    }

    fun change(what: (TextLayerContent) -> TextLayerContent) { content?.let { set(what(it)) } }
    fun look(what: (TextLook) -> TextLook) = change { it.copy(look = what(it.look ?: TextLook())) }
    fun preview(what: (TextLayerContent) -> TextLayerContent) { val c = settled() ?: return; layer?.let { l -> controller.previewLayer(l.id) { it.copy(textContent = what(c)) } } }

    /** While a slider moves, the layer already shows the new value; the change starts from the one before. */
    private var sliderFrom: TextLayerContent? = null
    private fun settled() = sliderFrom ?: content.also { sliderFrom = it }
    fun finish(what: (TextLayerContent) -> TextLayerContent) { val c = settled() ?: return; sliderFrom = null; controller.endPreview(); set(what(c)) }

    override fun draw(scope: DrawScope, toScreen: (Vec2) -> Offset): Unit = with(scope) {
        val t = now ?: content ?: return@with
        // Opposite corners are as far from the middle as the one that can be held.
        val far = corner(t); val m = t.position
        outline(Panels.box(2 * m.x - far.x, 2 * m.y - far.y, far.x, far.y).map(toScreen), closed = true, dashed = true)
        handle(toScreen(corner(t)), hold == Hold.SIZE)
        t.look?.balloon?.tail?.let { handle(toScreen(it), hold == Hold.TAIL, Color(0xFFE0703A)) }
        Unit
    }
}

/** Cuts the page into panels. */
class PanelEditor(private val controller: DrawingEngineController, private val edited: () -> Unit, private val tell: (String) -> Unit) : CanvasObjects {
    var picked by mutableStateOf(-1)
        private set
    var joining by mutableStateOf(false)

    private var corner = -1
    private var from = Vec2(0f, 0f)
    private var to by mutableStateOf<Vec2?>(null)
    private var start: PanelSpec? = null
    private var bent: PanelSpec? = null

    /** The selected panel layer, or else the topmost one. */
    val layer: DrawingLayer? get() = controller.state.value.let { s ->
        s.layers.firstOrNull { it.id == s.activeLayerId && it.type == LayerType.PANELS } ?: s.layers.lastOrNull { it.type == LayerType.PANELS }
    }
    val spec: PanelSpec? get() = layer?.props?.panels

    override fun down(at: Vec2, reach: Float) {
        from = at; to = null; corner = -1; bent = null
        val s = spec ?: return tell("먼저 위의 '컷 만들기'에서 모양을 고르세요.")
        start = s
        s.frames.getOrNull(picked)?.let { f -> corner = f.indices.minBy { f[it].to(at) }.takeIf { f[it].to(at) <= reach } ?: -1 }
    }

    override fun drag(to: Vec2) {
        val s = start ?: return
        if (corner < 0) { this.to = Panels.straighten(from, to); return }
        val next = Panels.moveCorner(s, picked, corner, to)
        bent = next
        layer?.let { controller.previewLayerProps(it.id, it.props.copy(panels = next)) }
    }

    override fun up(moved: Boolean) {
        val s = start; val end = to; val next = bent; val c = corner
        cancel()
        s ?: return
        when {
            !moved -> {
                val hit = Panels.at(s, from)
                if (joining && picked >= 0 && hit >= 0 && hit != picked) { set(Panels.join(s, picked, hit)); picked = minOf(picked, hit); joining = false }
                else picked = hit
            }
            c >= 0 -> if (next != null) set(next)
            end != null -> {
                val cut = Panels.cut(s, from, end)
                if (cut.frames.size == s.frames.size) tell("컷의 한쪽 바깥에서 반대쪽 바깥까지 그으면 나뉩니다.") else { picked = -1; set(cut) }
            }
        }
    }

    override fun cancel() { start = null; to = null; bent = null; corner = -1; controller.endPreview() }

    fun set(next: PanelSpec) {
        controller.endPreview()
        val l = layer ?: return
        if (next == l.props.panels) return
        controller.execute(DocumentCommand.UpdateLayerProps(controller.nextSeq(), System.currentTimeMillis(), layerId = l.id, props = l.props.copy(panels = next)))
        edited()
    }

    fun removePicked() { val s = spec ?: return; if (picked in s.frames.indices) { set(Panels.remove(s, picked)); picked = -1 } }

    override fun draw(scope: DrawScope, toScreen: (Vec2) -> Offset): Unit = with(scope) {
        val s = spec ?: return@with
        s.frames.getOrNull(picked)?.let { f ->
            outline(f.map(toScreen), closed = true)
            f.forEachIndexed { i, p -> handle(toScreen(p), i == corner) }
        }
        to?.let { outline(listOf(toScreen(from), toScreen(it)), closed = false, color = Color(0xFFE0703A)) }
        Unit
    }
}
