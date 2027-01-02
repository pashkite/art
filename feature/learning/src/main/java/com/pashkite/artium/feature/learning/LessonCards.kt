package com.pashkite.artium.feature.learning

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.content.DemoStrokeSequence
import com.pashkite.artium.core.content.DiagramSpec
import kotlinx.coroutines.delay

/*
 * Lesson cards shared by the learning screens and the studio's lesson guide (split pane on tablets,
 * picture-in-picture card on phones): diagrams, the stroke demo player and the reference works.
 */

/**
 * Verified external reference works (official open-access sources, licence and check date shown).
 * Works are not bundled: "원본 열기" opens the original page, so this part needs internet while the
 * lesson itself stays offline.
 */
@Composable
fun LessonReferencesCard(references: List<com.pashkite.artium.core.content.LessonReference>) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val images = com.pashkite.artium.core.content.ReferenceImageLibrary.of(androidx.compose.ui.platform.LocalContext.current)
    val catalog = rememberLearningReferenceCatalog(images)
    Card(modifier = Modifier.fillMaxWidth().testTag("lesson_references")) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("참고 자료", style = MaterialTheme.typography.titleSmall)
            Text("공식 공개 자료에서 라이선스를 확인한 작품입니다. 그림은 앱에 들어 있어 인터넷 없이 보이고, 원본 열기만 인터넷이 필요합니다.", style = MaterialTheme.typography.labelSmall)
            references.forEach { ref ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val img = remember(images, catalog, ref.id) { catalog?.firstOrNull { it.id == ref.id } }
                    val bmp = rememberLearningReferenceBitmap(images, img, 960)
                    if (bmp != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "${ref.title}, ${ref.author}",
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        )
                    }
                    Text(ref.whyKo, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${ref.title} — ${ref.author}" + (if (ref.date.isNotBlank()) " (${ref.date})" else ""),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text("${ref.provider} · ${ref.license} · 확인일 ${ref.verifiedDate}", style = MaterialTheme.typography.labelSmall)
                    img?.modificationNote?.takeIf { it.isNotBlank() }?.let {
                        Text("수정: $it", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { runCatching { uriHandler.openUri(ref.sourceUrl) } }) { Text("원본 열기") }
                }
            }
        }
    }
}

/**
 * Playable Vector Stroke Demonstration Player (BENCHMARK B04).
 */
@Composable
fun StrokeDemoPlayerCard(demo: DemoStrokeSequence, modifier: Modifier = Modifier, canvasHeight: androidx.compose.ui.unit.Dp = 180.dp) {
    var isPlaying by remember(demo.assetId) { mutableStateOf(false) }
    var progress by remember(demo.assetId) { mutableFloatStateOf(1f) }

    LaunchedEffect(isPlaying, demo.assetId) {
        if (isPlaying) {
            progress = 0f
            while (progress < 1f && isPlaying) {
                delay(32L)
                progress = (progress + 0.025f).coerceAtMost(1f)
            }
            isPlaying = false
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("벡터 획 시연 플레이어", style = MaterialTheme.typography.titleMedium)
                Row {
                    IconButton(onClick = { isPlaying = !isPlaying }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "시연 재생")
                    }
                    IconButton(onClick = { isPlaying = false; progress = 0f; isPlaying = true }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "다시 재생")
                    }
                }
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(canvasHeight)
                    .background(Color(0xFFF8FAFC), RoundedCornerShape(10.dp)),
            ) {
                val sx = size.width / demo.canvasSize.toFloat()
                val sy = size.height / demo.canvasSize.toFloat()
                val totalPoints = demo.strokes.sumOf { it.points.size }.coerceAtLeast(1)
                var budget = (totalPoints * progress).toInt().coerceAtLeast(1)

                for (stroke in demo.strokes) {
                    if (budget <= 0) break
                    val takeCount = minOf(stroke.points.size, budget)
                    if (takeCount >= 2) {
                        val path = Path().apply {
                            moveTo(stroke.points[0].x * sx, stroke.points[0].y * sy)
                            for (i in 1 until takeCount) {
                                lineTo(stroke.points[i].x * sx, stroke.points[i].y * sy)
                            }
                        }
                        val demoColor = stroke.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
                            ?: Color(0xFF4F46E5)
                        val demoWidth = stroke.widthPx?.let { it * minOf(sx, sy) } ?: 4f
                        drawPath(path, color = demoColor, style = Stroke(width = demoWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    budget -= takeCount
                }
            }
            demo.strokes.forEach { s ->
                Text("• ${s.labelKo}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun VectorDiagramCard(diagram: DiagramSpec, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(diagram.captionKo, style = MaterialTheme.typography.bodySmall)
            DiagramCanvas(
                diagram,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(800f / 640f)
                    .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp)),
            )
        }
    }
}

/** Draws a lesson diagram (800 x 640 diagram space) scaled uniformly into [modifier]'s bounds. */
@Composable
fun DiagramCanvas(diagram: DiagramSpec, modifier: Modifier = Modifier, strokeScale: Float = 1f) {
    Canvas(modifier = modifier.clipToBounds()) { drawLessonDiagram(diagram, strokeScale) }
}

/** Draws [diagram] (800 x 640 diagram space) scaled uniformly and centred into this draw scope. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLessonDiagram(diagram: DiagramSpec, strokeScale: Float = 1f) {
    run {
        // Uniform scale so circles stay circles (diagram space is 800 x 640).
        val k = minOf(size.width / 800f, size.height / 640f)
        val ox = (size.width - 800f * k) / 2f
        val oy = (size.height - 640f * k) / 2f
        fun pt(x: Float, y: Float) = Offset(ox + x * k, oy + y * k)
        for (p in diagram.primitives) {
            val c = runCatching { Color(android.graphics.Color.parseColor(p.color)) }.getOrDefault(Color(0xFF4F46E5))
            val w = (p.width * k * 1.6f * strokeScale).coerceAtLeast(1.5f)
            val effect = if (p.dashed) PathEffect.dashPathEffect(floatArrayOf(10f * k * 1.6f, 7f * k * 1.6f)) else null
            val stroke = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
            val fill = p.fill?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
            if (fill != null) {
                when (p.shape) {
                    "RECT" -> drawRect(fill, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k))
                    "OVAL" -> drawOval(fill, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k))
                    "POLYLINE" -> if (p.points.size >= 6) {
                        drawPath(
                            Path().apply {
                                val s0 = pt(p.points[0], p.points[1])
                                moveTo(s0.x, s0.y)
                                var i = 2
                                while (i + 1 < p.points.size) {
                                    val q = pt(p.points[i], p.points[i + 1]); lineTo(q.x, q.y); i += 2
                                }
                                close()
                            },
                            fill,
                        )
                    }
                }
            }
            when (p.shape) {
                "LINE" -> drawLine(c, pt(p.x1, p.y1), pt(p.x2, p.y2), strokeWidth = w, cap = StrokeCap.Round, pathEffect = effect)
                "ARROW" -> {
                    val a = pt(p.x1, p.y1)
                    val b = pt(p.x2, p.y2)
                    drawLine(c, a, b, strokeWidth = w, cap = StrokeCap.Round)
                    val ang = kotlin.math.atan2(b.y - a.y, b.x - a.x)
                    val head = 14f * k * 1.6f
                    for (spread in floatArrayOf(2.6f, -2.6f)) {
                        drawLine(
                            c, b,
                            Offset(b.x + head * kotlin.math.cos(ang + spread), b.y + head * kotlin.math.sin(ang + spread)),
                            strokeWidth = w, cap = StrokeCap.Round,
                        )
                    }
                }
                "RECT" -> drawRect(c, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k), style = stroke)
                "OVAL" -> drawOval(c, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k), style = stroke)
                "DOT" -> drawCircle(c, radius = (p.x2 * k * 1.6f).coerceAtLeast(2f), center = pt(p.x1, p.y1))
                "POLYLINE" -> if (p.points.size >= 4) {
                    val path = Path().apply {
                        val s = pt(p.points[0], p.points[1])
                        moveTo(s.x, s.y)
                        var i = 2
                        while (i + 1 < p.points.size) {
                            val q = pt(p.points[i], p.points[i + 1])
                            lineTo(q.x, q.y)
                            i += 2
                        }
                    }
                    drawPath(path, c, style = stroke)
                }
            }
        }
    }
}


/**
 * The diagram as a bitmap for the canvas ("캔버스 가이드로 보내기"): [widthPx] x [heightPx], transparent, the
 * diagram fitted and centred, lines thickened by [strokeScale] so they read at document size.
 */
fun renderLessonDiagramBitmap(diagram: DiagramSpec, widthPx: Int, heightPx: Int, strokeScale: Float = 1.6f): android.graphics.Bitmap {
    val w = widthPx.coerceAtLeast(1)
    val h = heightPx.coerceAtLeast(1)
    val image = androidx.compose.ui.graphics.ImageBitmap(w, h, androidx.compose.ui.graphics.ImageBitmapConfig.Argb8888)
    val canvas = androidx.compose.ui.graphics.Canvas(image)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        density = androidx.compose.ui.unit.Density(1f),
        layoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(w.toFloat(), h.toFloat()),
    ) { drawLessonDiagram(diagram, strokeScale) }
    return image.asAndroidBitmap()
}
