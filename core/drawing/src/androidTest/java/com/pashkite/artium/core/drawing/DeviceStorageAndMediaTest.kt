package com.pashkite.artium.core.drawing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.os.Debug
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.timelapse.Mp4VideoValidator
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportConfig
import com.pashkite.artium.core.drawing.timelapse.TimelapseMp4Exporter
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * On-device checks for what JVM/Robolectric tests cannot prove: real Bitmap memory, the real
 * MediaStore, and the real H.264 encoder. Runs on an emulator in CI (`device-tests` job).
 * Each test logs its measurements under the tag [TAG] so the CI log shows the numbers.
 */
@RunWith(AndroidJUnit4::class)
class DeviceStorageAndMediaTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val workDir = File(context.filesDir, "device-test").apply { mkdirs() }
    private val createdMedia = mutableListOf<android.net.Uri>()

    @After
    fun cleanUp() {
        createdMedia.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
        workDir.deleteRecursively()
    }

    // ------------------------------------------------------------------------------- helpers
    private fun addLayer(c: DrawingEngineController, id: String, name: String) {
        c.execute(
            DocumentCommand.AddLayer(
                sequenceId = c.nextSeq(),
                timestampMs = SystemClock.uptimeMillis(),
                layerId = id,
                layerType = LayerType.RASTER,
                props = LayerProps(name = name),
                insertIndex = c.state.value.layers.size,
            ),
        )
    }

    /** A wavy, realistic-length stroke (about [points] points) across the canvas. */
    private fun drawStroke(c: DrawingEngineController, layerId: String, i: Int, points: Int = 60, sizePx: Float = 12f) {
        val w = c.state.value.widthPx.toFloat()
        val h = c.state.value.heightPx.toFloat()
        val y0 = (i * 37 % 97) / 97f * h
        val pts = (0 until points).map { k ->
            val t = k / (points - 1f)
            Vec2(t * w, (y0 + sin(t * 9f + i) * h * 0.08f + cos(t * 3f) * h * 0.03f).coerceIn(0f, h - 1f))
        }
        val brush = DefaultBrushes.byType(if (i % 2 == 0) BrushType.INK_PEN else BrushType.PENCIL)
        val color = 0xFF000000L or ((i * 2654435761L) and 0x00FFFFFFL)
        c.execute(
            DocumentCommand.AddStroke(
                sequenceId = c.nextSeq(),
                timestampMs = SystemClock.uptimeMillis(),
                layerId = layerId,
                stroke = StrokeRecord(
                    strokeId = "s$i",
                    layerId = layerId,
                    rawPoints = emptyList(),
                    renderedPoints = pts,
                    style = brush.toStrokeStyle(color, sizePx = sizePx),
                    createdAtMs = SystemClock.uptimeMillis(),
                ),
            ),
        )
    }

    private fun nativeMb() = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
    private fun pct(sorted: List<Double>, p: Double) = sorted[((sorted.size - 1) * p).toInt()]

    // ------------------------------------------------------------------- 1. save / reopen
    /**
     * Draw on three layers, save the .artium file the way the studio does, drop the controller
     * (as when the app process ends), load the file into a new controller and compare every pixel.
     */
    @Test
    fun liveTiles_penAndEraserMatchCommitUndoAndReopen() {
        val c = DrawingEngineController(widthPx = 519, heightPx = 513)
        drawStroke(c, c.state.value.activeLayerId, 1)
        addLayer(c, "ink", "Ink")
        c.selectLayer("ink")
        val live = LiveStrokeComposite(519, 513)
        val preview = LiveStrokePreview(519, 513)
        val file = File(workDir, "live.artium")
        for (erase in listOf(false, true)) {
            val before = c.renderComposite()
            assertThat(c.beginLiveStroke(live, before)).isTrue()
            val id = if (erase) "erase" else "pen"
            val style = DefaultBrushes.byId("brush_ink_gpen")
                .toStrokeStyle(0xff000000L, sizePx = 12f).copy(isEraser = erase)
            preview.begin(style, 25, strokeId = id, target = live.strokeTarget)
            for (i in 230..282 step 2) {
                val x = if (erase) 256f else i.toFloat()
                val y = if (erase) i.toFloat() else 256f
                preview.add(listOf(RawStylusPoint(x, y, i.toLong(), 0.8f, 0.3f, 0.2f, StylusToolType.STYLUS)))
                live.update(preview.dirtyRects)
            }
            preview.finish()
            live.update(preview.dirtyRects)
            assertThat(live.backdropTileCount).isEqualTo(4)
            assertThat(preview.overlayAllocated).isFalse()
            assertThat(live.bitmap.sameAs(before)).isFalse()
            val stroke = StrokeRecord(id, "ink", preview.committedRawPoints,
                preview.committedRenderedPoints, style, createdAtMs = 1)
            c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1, layerId = "ink", stroke = stroke))
            assertThat(c.renderComposite().sameAs(live.bitmap)).isTrue()
            assertThat(c.undo()).isTrue()
            assertThat(c.renderComposite().sameAs(before)).isTrue()
            assertThat(c.redo()).isTrue()
            assertThat(c.renderComposite().sameAs(live.bitmap)).isTrue()
            c.saveAtomic(file)
            c.loadDocument(ArtiumDocumentCodec.load(file))
            assertThat(c.renderComposite().sameAs(live.bitmap)).isTrue()
            Log.i(TAG, "liveTiles[$id] tiles=4 overlay=false commit/undo/redo/reopen pixelIdentical=true")
            live.end()
            preview.clear()
        }
    }

    @Test
    fun savedArtwork_reopensPixelIdentical_afterTheControllerIsGone() {
        val file = File(workDir, "reopen.artium")
        val expected: Bitmap
        run {
            val c = DrawingEngineController(projectName = "재열기 시험", widthPx = 1080, heightPx = 1080)
            val base = c.state.value.layers.first().id
            addLayer(c, "line", "선화")
            addLayer(c, "color", "채색")
            repeat(90) { i -> drawStroke(c, listOf(base, "line", "color")[i % 3], i) }
            c.saveAtomic(file, nowMs = System.currentTimeMillis())
            expected = c.renderComposite()
        }
        Runtime.getRuntime().gc()
        assertThat(file.length()).isGreaterThan(0L)
        assertThat(workDir.listFiles()!!.none { it.name.endsWith(".tmp") }).isTrue()

        val reopened = DrawingEngineController(widthPx = 16, heightPx = 16)
        reopened.loadDocument(ArtiumDocumentCodec.load(file))
        val st = reopened.state.value
        assertThat(st.projectName).isEqualTo("재열기 시험")
        assertThat(st.layers.map { it.props.name }).containsAtLeast("선화", "채색")
        val actual = reopened.renderComposite()
        assertThat(actual.sameAs(expected)).isTrue()
        Log.i(TAG, "reopen: file=${file.length() / 1024}KB layers=${st.layers.size} pixelIdentical=true")
    }

    /** Saving again over an existing file (what autosave does every few seconds) keeps it loadable and current. */
    @Test
    fun repeatedAutosaves_overwriteAtomically_andTheLastOneWins() {
        val file = File(workDir, "autosave.artium")
        val c = DrawingEngineController(projectName = "자동 저장 시험", widthPx = 1080, heightPx = 1080)
        val base = c.state.value.layers.first().id
        repeat(5) { round ->
            repeat(10) { i -> drawStroke(c, base, round * 10 + i) }
            c.saveAtomic(file, nowMs = System.currentTimeMillis())
            val loaded = DrawingEngineController(widthPx = 16, heightPx = 16).apply { loadDocument(ArtiumDocumentCodec.load(file)) }
            assertThat(loaded.renderComposite().sameAs(c.renderComposite())).isTrue()
        }
        assertThat(workDir.listFiles()!!.none { it.name.endsWith(".tmp") }).isTrue()
        Log.i(TAG, "autosave: 5 overwrites, each reloaded pixel-identical")
    }

    // ------------------------------------------------------------------- 2. PNG to the gallery
    @Test
    fun pngExport_landsInPicturesArtium_andDecodesToTheSameImage() {
        val c = DrawingEngineController(projectName = "PNG 시험", widthPx = 1200, heightPx = 900)
        val base = c.state.value.layers.first().id
        repeat(40) { i -> drawStroke(c, base, i) }
        val bmp = c.renderComposite(excludePrivateAndRef = true)

        val res = GalleryMediaStoreExporter.exportPngToGallery(context, bmp, "PNG 시험").getOrThrow()
        createdMedia += res.uri
        assertThat(res.bytesWritten).isGreaterThan(0L)

        val cols = arrayOf(MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.RELATIVE_PATH, MediaStore.Images.Media.IS_PENDING, MediaStore.Images.Media.SIZE)
        context.contentResolver.query(res.uri, cols, null, null, null)!!.use { cur ->
            assertThat(cur.moveToFirst()).isTrue()
            assertThat(cur.getString(0)).endsWith(".png")
            assertThat(cur.getString(1)).startsWith("Pictures/Artium")
            assertThat(cur.getInt(2)).isEqualTo(0) // visible in the gallery, not left pending
            assertThat(cur.getLong(3)).isGreaterThan(0L)
        }
        val decoded = context.contentResolver.openInputStream(res.uri)!!.use { BitmapFactory.decodeStream(it) }
        assertThat(decoded.width).isEqualTo(1200)
        assertThat(decoded.height).isEqualTo(900)
        var diff = 0
        for (y in 0 until 900 step 7) for (x in 0 until 1200 step 7) if (decoded.getPixel(x, y) != bmp.getPixel(x, y)) diff++
        assertThat(diff).isEqualTo(0)
        Log.i(TAG, "png: ${res.relativePath}${res.displayName} ${res.bytesWritten / 1024}KB 1200x900 pixelIdentical=true")
    }

    // ------------------------------------------------------------------- 3. large canvas, many layers
    private fun longSession(w: Int, h: Int, layers: Int, strokes: Int, label: String) {
        val before = nativeMb()
        val c = DrawingEngineController(projectName = label, widthPx = w, heightPx = h)
        val ids = mutableListOf(c.state.value.layers.first().id)
        for (k in 1 until layers) addLayer(c, "L$k", "레이어 $k").also { ids += "L$k" }
        val times = ArrayList<Double>(strokes)
        var peak = nativeMb()
        for (i in 0 until strokes) {
            val t0 = SystemClock.elapsedRealtimeNanos()
            drawStroke(c, ids[i % ids.size], i, points = 80, sizePx = 18f)
            times += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            if (i % 25 == 0) peak = maxOf(peak, nativeMb())
        }
        // Undo/redo a stretch of history, then save, as in a real session.
        repeat(30) { c.undo() }
        repeat(30) { c.redo() }
        val file = File(workDir, "$label.artium")
        val s0 = SystemClock.elapsedRealtime()
        c.saveAtomic(file, nowMs = System.currentTimeMillis())
        val saveMs = SystemClock.elapsedRealtime() - s0
        peak = maxOf(peak, nativeMb())
        // Reopen the saved file, as after the app was closed: the big layers must load back pixel-identical.
        val expected = c.renderComposite()
        val r0 = SystemClock.elapsedRealtime()
        val reopened = DrawingEngineController(widthPx = 16, heightPx = 16).apply { loadDocument(ArtiumDocumentCodec.load(file)) }
        val reopenMs = SystemClock.elapsedRealtime() - r0
        assertThat(reopened.state.value.layers).hasSize(layers)
        assertThat(reopened.renderComposite().sameAs(expected)).isTrue()
        peak = maxOf(peak, nativeMb())
        val sorted = times.sorted()
        val avg = times.average()
        val firstQuarter = times.take(strokes / 4).average()
        val lastQuarter = times.takeLast(strokes / 4).average()
        Log.i(
            TAG,
            "large[$label] ${w}x$h layers=$layers strokes=$strokes avg=${"%.1f".format(avg)}ms p95=${"%.1f".format(pct(sorted, 0.95))}ms " +
                "max=${"%.1f".format(sorted.last())}ms first25%=${"%.1f".format(firstQuarter)}ms last25%=${"%.1f".format(lastQuarter)}ms " +
                "nativeHeap ${"%.0f".format(before)}->${"%.0f".format(peak)}MB save=${saveMs}ms reopen=${reopenMs}ms file=${file.length() / 1024}KB pixelIdentical=true",
        )
        // No crash or out-of-memory is the first requirement; the timings are reported, and a session
        // must not get steadily slower (a leak or an ever-growing history would show up here).
        assertThat(lastQuarter).isLessThan(firstQuarter * 3 + 20)
        assertThat(file.length()).isGreaterThan(0L)
    }

    @Test
    fun longSession_a4At300dpi_tenLayers() = longSession(2480, 3508, layers = 10, strokes = 400, label = "A4_300dpi")

    @Test
    fun longSession_maximumCanvas_fourLayers() = longSession(4096, 4096, layers = 4, strokes = 300, label = "max_4096")

    // ------------------------------------------------------------------- 4. timelapse MP4
    private fun timelapse(res: TimelapseResolution) {
        val c = DrawingEngineController(projectName = "타임랩스 시험", widthPx = 1080, heightPx = 1350)
        val base = c.state.value.layers.first().id
        addLayer(c, "line", "선화")
        repeat(150) { i -> drawStroke(c, if (i % 2 == 0) base else "line", i) }
        val out = File(workDir, "tl_${res.name}.mp4")
        val t0 = SystemClock.elapsedRealtime()
        val export = TimelapseMp4Exporter.export(
            canvasWidthPx = 1080,
            canvasHeightPx = 1350,
            commands = c.getCommandHistory(),
            config = TimelapseExportConfig(resolution = res, fps = 30, targetDurationSeconds = 6),
            outputFile = out,
        )
        val encodeMs = SystemClock.elapsedRealtime() - t0
        val report = Mp4VideoValidator.validate(out)
        assertThat(report.errorMessage).isNull()
        assertThat(report.isValid).isTrue()
        assertThat(report.hasVideoTrack).isTrue()
        assertThat(report.mimeType).isEqualTo("video/avc")
        assertThat(report.hasSamples).isTrue()
        assertThat(report.durationMs).isAtLeast(6_000L)

        // Decode the last frame (inside the final hold): it must show the finished drawing, not a blank frame.
        val frame = MediaMetadataRetriever().run {
            try {
                setDataSource(out.absolutePath)
                getFrameAtTime((report.durationMs - 300) * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
            } finally {
                release()
            }
        }
        assertThat(frame).isNotNull()
        var dark = 0
        for (y in 0 until frame!!.height step 9) for (x in 0 until frame.width step 9) {
            val p = frame.getPixel(x, y)
            if (Color.red(p) + Color.green(p) + Color.blue(p) < 600) dark++
        }
        assertThat(dark).isGreaterThan(50)

        val gallery = GalleryMediaStoreExporter.exportMp4ToGallery(context, out, "타임랩스 시험").getOrThrow()
        createdMedia += gallery.uri
        context.contentResolver.query(gallery.uri, arrayOf(MediaStore.Video.Media.IS_PENDING, MediaStore.Video.Media.SIZE), null, null, null)!!.use { cur ->
            assertThat(cur.moveToFirst()).isTrue()
            assertThat(cur.getInt(0)).isEqualTo(0)
            assertThat(cur.getLong(1)).isGreaterThan(0L)
        }
        Log.i(
            TAG,
            "timelapse[${res.name}] ${report.widthPx}x${report.heightPx} ${report.mimeType} ${report.durationMs}ms " +
                "frames=${export.renderedFrames} hold=${export.finalHoldFrames} encode=${encodeMs}ms file=${out.length() / 1024}KB " +
                "lastFrameInk=$dark gallery=${gallery.relativePath}${gallery.displayName}",
        )
    }

    @Test
    fun timelapse720p_encodesPlayableMp4_andReachesTheGallery() = timelapse(TimelapseResolution.HD_720P)

    @Test
    fun timelapse1080p_encodesPlayableMp4_andReachesTheGallery() = timelapse(TimelapseResolution.FHD_1080P)

    private companion object {
        const val TAG = "ArtiumDeviceTest"
    }
}
