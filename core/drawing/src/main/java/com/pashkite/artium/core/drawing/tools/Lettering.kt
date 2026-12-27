package com.pashkite.artium.core.drawing.tools

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.pashkite.artium.core.drawing.layer.TextLayerContent
import com.pashkite.artium.core.model.Balloon
import com.pashkite.artium.core.model.BalloonShape
import com.pashkite.artium.core.model.TextLook
import com.pashkite.artium.core.model.TextSide
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Draws text and speech balloons (ADR-0037). */
object Lettering {
    private const val UPRIGHT_ROTATED = "()[]{}<>〈〉《》「」『』【】〔〕（）［］｛｝-–—―ー~～〜…‥=:;：；|"
    private const val HIGH = "、。，．,."

    private fun paint(t: TextLayerContent, look: TextLook) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = t.colorArgb.toInt()
        textSize = t.fontSizePx
        isFakeBoldText = t.bold
        typeface = FontBook.faceOrDefault(look.font)
        letterSpacing = if (look.vertical) 0f else look.letterSpacing
    }

    /** Width and height of the text by itself, before it is turned. */
    fun size(t: TextLayerContent, look: TextLook = t.look ?: TextLook()): Pair<Float, Float> {
        val p = paint(t, look)
        val lines = t.text.split("\n")
        val across = t.fontSizePx * (1f + (lines.size - 1) * look.lineSpacing)
        return if (look.vertical) across to lines.maxOf { letters(it).size } * t.fontSizePx * (1f + look.letterSpacing)
        else lines.maxOf { p.measureText(it) } to across
    }

    /** The rectangle around everything drawn, a little too large rather than too small. */
    fun bounds(t: TextLayerContent): RectF {
        val look = t.look ?: TextLook()
        val (w, h) = size(t, look)
        val a = Math.toRadians(look.rotationDeg.toDouble())
        val c = abs(cos(a)).toFloat(); val s = abs(sin(a)).toFloat()
        val margin = look.outlinePx + t.fontSizePx * 0.15f
        val r = RectF(-(w * c + h * s) / 2 - margin, -(w * s + h * c) / 2 - margin, (w * c + h * s) / 2 + margin, (w * s + h * c) / 2 + margin)
        r.offset(t.position.x, t.position.y)
        look.balloon?.takeIf { it.shape != BalloonShape.NONE }?.let { b ->
            r.union(RectF(t.position.x - b.halfWidth * 1.2f, t.position.y - b.halfHeight * 1.2f, t.position.x + b.halfWidth * 1.2f, t.position.y + b.halfHeight * 1.2f))
            b.tail?.let { r.union(it.x, it.y) }
            r.inset(-b.lineWidthPx, -b.lineWidthPx)
        }
        return r
    }

    /** A text of the time before looks existed, as one that has a look and stands where it stood. */
    fun modern(t: TextLayerContent): TextLayerContent {
        if (t.look != null) return t
        val look = TextLook(side = TextSide.LEFT)
        val (w, h) = size(t, look)
        val m = paint(t, look).fontMetrics
        return t.copy(look = look, position = Vec2(t.position.x + w / 2, t.position.y - baseline(t.fontSizePx, m) + h / 2))
    }

    /** How large a balloon must be to hold its text. */
    fun fit(t: TextLayerContent, shape: BalloonShape): Pair<Float, Float> {
        val (w, h) = size(t)
        val pad = t.fontSizePx * 0.55f
        val k = when (shape) { BalloonShape.OVAL, BalloonShape.THOUGHT, BalloonShape.WHISPER -> 1.3f; BalloonShape.SHOUT -> 1.75f; else -> 1f }
        return (w / 2 * k + pad) to (h / 2 * k + pad)
    }

    private fun baseline(size: Float, m: Paint.FontMetrics) = (size - (m.descent - m.ascent)) / 2 - m.ascent

    private fun letters(line: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < line.length) { val n = Character.charCount(line.codePointAt(i)); out += line.substring(i, i + n); i += n }
        return out
    }

    fun draw(canvas: Canvas, t: TextLayerContent) {
        val look = t.look ?: return drawPlain(canvas, t)
        look.balloon?.let { drawBalloon(canvas, t.position, it) }
        if (t.text.isBlank()) return
        val fill = paint(t, look)
        val save = canvas.save()
        canvas.translate(t.position.x, t.position.y)
        canvas.rotate(look.rotationDeg)
        // The outline of every letter comes first, so that none covers its neighbour.
        if (look.outlinePx > 0f) letters(canvas, t, look, Paint(fill).apply {
            style = Paint.Style.STROKE; strokeWidth = look.outlinePx * 2; strokeJoin = Paint.Join.ROUND; color = look.outlineArgb.toInt()
        })
        letters(canvas, t, look, fill)
        canvas.restoreToCount(save)
    }

    private fun letters(canvas: Canvas, t: TextLayerContent, look: TextLook, p: Paint) {
        val (w, h) = size(t, look)
        val em = t.fontSizePx
        val base = baseline(em, p.fontMetrics)
        val lines = t.text.split("\n")
        if (!look.vertical) {
            lines.forEachIndexed { i, line ->
                val free = w - p.measureText(line)
                val x = -w / 2 + when (look.side) { TextSide.LEFT -> 0f; TextSide.CENTER -> free / 2; TextSide.RIGHT -> free }
                canvas.drawText(line, x, -h / 2 + i * em * look.lineSpacing + base, p)
            }
            return
        }
        val step = em * (1f + look.letterSpacing)
        lines.forEachIndexed { i, line ->
            // Columns run from right to left.
            val cx = w / 2 - em / 2 - i * em * look.lineSpacing
            val all = letters(line)
            val free = h - all.size * step
            var y = -h / 2 + when (look.side) { TextSide.LEFT -> 0f; TextSide.CENTER -> free / 2; TextSide.RIGHT -> free }
            for (ch in all) {
                val half = p.measureText(ch) / 2
                val middle = y + em / 2
                when {
                    ch in UPRIGHT_ROTATED -> {
                        val s = canvas.save()
                        canvas.rotate(90f, cx, middle)
                        canvas.drawText(ch, cx - half, middle - em / 2 + base, p)
                        canvas.restoreToCount(s)
                    }
                    ch in HIGH -> canvas.drawText(ch, cx + em / 2 - half * 2 - em * 0.05f, y + base - em * 0.55f, p)
                    else -> canvas.drawText(ch, cx - half, y + base, p)
                }
                y += step
            }
        }
    }

    /** As artworks from before ADR-0037 were drawn; they must not change. */
    private fun drawPlain(canvas: Canvas, t: TextLayerContent) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.colorArgb.toInt(); textSize = t.fontSizePx; isFakeBoldText = t.bold }
        var y = t.position.y
        for (line in t.text.split("\n")) { canvas.drawText(line, t.position.x, y, paint); y += t.fontSizePx * 1.3f }
    }

    // ---- balloons ----

    fun drawBalloon(canvas: Canvas, at: Vec2, b: Balloon) {
        if (b.shape == BalloonShape.NONE) return
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = b.fillArgb.toInt() }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = b.lineArgb.toInt(); strokeWidth = b.lineWidthPx
            strokeJoin = if (b.shape == BalloonShape.SHOUT) Paint.Join.MITER else Paint.Join.ROUND
            if (b.shape == BalloonShape.WHISPER) { strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(b.lineWidthPx * 3f, b.lineWidthPx * 3.2f), 0f) }
        }
        val body = body(at, b)
        val far = b.tail?.takeIf { outside(at, b, it) }
        if (b.shape == BalloonShape.THOUGHT) far?.let { tip ->
            // Bubbles that get smaller on the way to the head of the one who thinks.
            val edge = edge(at, b, tip)
            for ((k, f) in listOf(0.22f, 0.55f, 0.85f).withIndex()) {
                val r = min(b.halfWidth, b.halfHeight) * (0.17f - 0.045f * k)
                val x = edge.x + (tip.x - edge.x) * f; val y = edge.y + (tip.y - edge.y) * f
                canvas.drawCircle(x, y, r, fill); canvas.drawCircle(x, y, r, line)
            }
        } else far?.let { tip ->
            // The tail grows out of the body: joined to it first, one line goes round both.
            val dx = tip.x - at.x; val dy = tip.y - at.y; val d = hypot(dx, dy)
            val half = min(b.halfWidth, b.halfHeight) * 0.2f
            val from = Vec2(at.x + dx / d * min(b.halfWidth, b.halfHeight) * 0.4f, at.y + dy / d * min(b.halfWidth, b.halfHeight) * 0.4f)
            val bend = half * 0.9f
            body.op(Path().apply {
                moveTo(from.x - dy / d * half, from.y + dx / d * half)
                quadTo((from.x + tip.x) / 2 - dy / d * bend, (from.y + tip.y) / 2 + dx / d * bend, tip.x, tip.y)
                quadTo((from.x + tip.x) / 2 + dy / d * half * 0.2f, (from.y + tip.y) / 2 - dx / d * half * 0.2f, from.x + dy / d * half, from.y - dx / d * half)
                close()
            }, Path.Op.UNION)
        }
        canvas.drawPath(body, fill)
        if (b.lineWidthPx > 0f) canvas.drawPath(body, line)
    }

    private fun edge(at: Vec2, b: Balloon, to: Vec2): Vec2 {
        val dx = to.x - at.x; val dy = to.y - at.y
        val k = 1f / hypot(dx / b.halfWidth, dy / b.halfHeight).coerceAtLeast(1e-4f)
        return Vec2(at.x + dx * k, at.y + dy * k)
    }

    private fun outside(at: Vec2, b: Balloon, p: Vec2) = hypot((p.x - at.x) / b.halfWidth, (p.y - at.y) / b.halfHeight) > 1.05f

    private fun body(at: Vec2, b: Balloon): Path {
        val w = max(4f, b.halfWidth); val h = max(4f, b.halfHeight)
        val r = RectF(at.x - w, at.y - h, at.x + w, at.y + h)
        return when (b.shape) {
            BalloonShape.ROUND -> Path().apply { val c = min(w, h) * 0.45f; addRoundRect(r, c, c, Path.Direction.CW) }
            BalloonShape.BOX -> Path().apply { addRect(r, Path.Direction.CW) }
            BalloonShape.SHOUT -> Path().apply {
                // Spikes of uneven length, always the same ones for a balloon of the same proportions.
                val n = (14 + (w / h * 3).toInt()).coerceIn(14, 26)
                for (i in 0 until n * 2) {
                    val a = PI * i / n - PI / 2
                    val k = if (i % 2 == 0) 1f + 0.17f * wobble(i) else 0.8f + 0.04f * wobble(i)
                    val x = at.x + (cos(a) * w * k).toFloat(); val y = at.y + (sin(a) * h * k).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            BalloonShape.THOUGHT -> Path().apply {
                addOval(RectF(at.x - w * 0.86f, at.y - h * 0.84f, at.x + w * 0.86f, at.y + h * 0.84f), Path.Direction.CW)
                val n = (9 + (max(w, h) / min(w, h) * 2).toInt()).coerceIn(9, 17)
                for (i in 0 until n) {
                    val a = 2 * PI * i / n
                    val c = min(w, h) * (0.3f + 0.04f * wobble(i))
                    op(Path().apply { addCircle(at.x + (cos(a) * (w - c * 0.95f)).toFloat(), at.y + (sin(a) * (h - c * 0.95f)).toFloat(), c, Path.Direction.CW) }, Path.Op.UNION)
                }
            }
            else -> Path().apply { addOval(r, Path.Direction.CW) }
        }
    }

    /** Between -1 and 1, different for each number. */
    private fun wobble(i: Int) = sin(i * 12.9898 + 4.1414).toFloat()
}
