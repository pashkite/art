package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.codec.ExportImageFormat
import com.pashkite.artium.core.drawing.codec.ImageExchangeCodec
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.media.AnimationTimelineController
import com.pashkite.artium.core.drawing.media.ScreentonePattern
import com.pashkite.artium.core.drawing.media.SpeechBubble
import com.pashkite.artium.core.drawing.media.WebtoonDocument
import com.pashkite.artium.core.drawing.media.WebtoonEngine
import com.pashkite.artium.core.drawing.media.WebtoonPanel
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportConfig
import com.pashkite.artium.core.drawing.timelapse.TimelapseMp4Exporter
import com.pashkite.artium.core.drawing.timelapse.TimelapsePlayer
import com.pashkite.artium.core.drawing.timelapse.TimelapseRecorder
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.drawing.timelapse.VideoFrameSink
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.RectFModel
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class CodecTimelapseAndMediaTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun replaceDocument_preservesPreviousArchiveOnFailure_andReopensLatestSuccess() {
        val controller = DrawingEngineController(projectName = "first", widthPx = 48, heightPx = 48)
        val file = File(tempFolder.root, "saved.artium")
        controller.saveAtomic(file, nowMs = 1)
        val first = file.readBytes()
        val loaded = ArtiumDocumentCodec.load(file)
        val failed = runCatching {
            ArtiumDocumentCodec.saveAtomic(file, loaded.manifest, loaded.layers, loaded.commands,
                extras = mapOf("../bad" to byteArrayOf(1)))
        }
        assertThat(failed.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(file.readBytes()).isEqualTo(first)
        assertThat(ArtiumDocumentCodec.load(file).manifest.name).isEqualTo("first")
        controller.renameProject("second")
        controller.saveAtomic(file, nowMs = 2)
        assertThat(ArtiumDocumentCodec.load(file).manifest.name).isEqualTo("second")
        assertThat(tempFolder.root.listFiles()!!.toList()).containsExactly(file)
    }

    @Test
    fun artiumCodec_roundTrip_and_rejectsZipSlip() {
        val controller = DrawingEngineController(projectName = "테스트 작품", widthPx = 48, heightPx = 48)
        val file = File(tempFolder.root, "sample.artium")
        controller.saveAtomic(file, nowMs = 123456L)

        val loaded = ArtiumDocumentCodec.load(file)
        assertThat(loaded.manifest.name).isEqualTo("테스트 작품")
        assertThat(loaded.manifest.widthPx).isEqualTo(48)
        assertThat(loaded.layers).hasSize(1)

        // Zip-Slip archive must be rejected
        val evilZip = File(tempFolder.root, "evil.artium")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../escaped.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
        }
        val thrown = runCatching { ArtiumDocumentCodec.load(evilZip) }.exceptionOrNull()
        assertThat(thrown).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun artiumCodec_rejectsAnEntryOmittedFromChecksums() {
        val source = File(tempFolder.root, "valid.artium")
        DrawingEngineController(projectName = "original", widthPx = 48, heightPx = 48).saveAtomic(source)
        val changed = File(tempFolder.root, "unchecked.artium")
        java.util.zip.ZipFile(source).use { zip ->
            ZipOutputStream(FileOutputStream(changed)).use { out ->
                zip.entries().asSequence().forEach { entry ->
                    out.putNextEntry(ZipEntry(entry.name))
                    zip.getInputStream(entry).use { it.copyTo(out) }
                    out.closeEntry()
                }
                out.putNextEntry(ZipEntry("extras/unchecked.txt"))
                out.write(byteArrayOf(1, 2, 3))
                out.closeEntry()
            }
        }
        val error = runCatching { ArtiumDocumentCodec.load(changed) }.exceptionOrNull()
        assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(error!!.message).contains("Unchecksummed")
        assertThat(ArtiumDocumentCodec.load(source).manifest.name).isEqualTo("original")
    }

    @Test
    fun resourceLimitsRejectOversizedMetadataAndWrongPngDimensionsBeforeDecode() {
        val c = DrawingEngineController(widthPx = 48, heightPx = 48)
        val valid = File(tempFolder.root, "ordinary.artium")
        c.saveAtomic(valid)
        val doc = ArtiumDocumentCodec.load(valid)
        assertThat(ArtiumDocumentCodec.layerCount(valid)).isEqualTo(1)
        val huge = File(tempFolder.root, "huge.artium")
        ArtiumDocumentCodec.saveAtomic(huge, doc.manifest.copy(widthPx = 40_000), doc.layers, doc.commands)
        assertThat(runCatching { ArtiumDocumentCodec.load(huge) }.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        val escaped = File(tempFolder.root, "escaped.artium")
        ArtiumDocumentCodec.saveAtomic(escaped, doc.manifest.copy(projectId = "../other"), doc.layers, doc.commands)
        assertThat(runCatching { ArtiumDocumentCodec.load(escaped) }.exceptionOrNull()!!.message).contains("식별자")
        val wrong = File(tempFolder.root, "wrong-dimensions.artium")
        ArtiumDocumentCodec.saveAtomic(wrong, doc.manifest.copy(widthPx = 64), doc.layers, doc.commands)
        assertThat(runCatching { ArtiumDocumentCodec.load(wrong) }.exceptionOrNull()!!.message).contains("PNG 크기")
        assertThat(runCatching { ArtiumDocumentCodec.load(valid, ArtiumDocumentCodec.ReadBudget(metadataBytes = 32, bitmapBytes = 1024 * 1024)) }.isFailure).isTrue()
        assertThat(runCatching { ArtiumDocumentCodec.load(valid, ArtiumDocumentCodec.ReadBudget(metadataBytes = 1024 * 1024, bitmapBytes = 100)) }.isFailure).isTrue()
        // Non-raster layers still count in the gallery.
        c.execute(DocumentCommand.AddLayer(sequenceId = c.nextSeq(), timestampMs = 1, layerId = "vector", layerType = LayerType.VECTOR, props = LayerProps("vector"), insertIndex = 1))
        c.saveAtomic(valid)
        assertThat(ArtiumDocumentCodec.layerCount(valid)).isEqualTo(2)
        assertThat(ArtiumDocumentCodec.load(valid).layers).hasSize(2)
    }

    @Test
    fun cyclicGroupAndOversizeAnimationAreRejected() {
        val c = DrawingEngineController(widthPx = 48, heightPx = 48)
        val file = File(tempFolder.root, "cyclic.artium")
        c.saveAtomic(file)
        val doc = ArtiumDocumentCodec.load(file)
        val a = com.pashkite.artium.core.drawing.layer.DrawingLayer("a", LayerType.GROUP, LayerProps("a", parentGroupId = "b"))
        val b = com.pashkite.artium.core.drawing.layer.DrawingLayer("b", LayerType.GROUP, LayerProps("b", parentGroupId = "a"))
        ArtiumDocumentCodec.saveAtomic(file, doc.manifest.copy(layerCount = 2), listOf(a, b), doc.commands)
        assertThat(runCatching { ArtiumDocumentCodec.load(file) }.exceptionOrNull()!!.message).contains("순환")
        val meta = com.pashkite.artium.core.drawing.media.SavedAnimationMeta(4096, 4096, 12, true,
            List(240) { com.pashkite.artium.core.drawing.media.SavedAnimationFrame("frame$it", "") })
        ArtiumDocumentCodec.saveAtomic(file, doc.manifest, doc.layers, doc.commands, extras = mapOf("animation.json" to com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.encodeAnimation(meta)))
        assertThat(runCatching { ArtiumDocumentCodec.load(file) }.exceptionOrNull()!!.message).contains("메모리")
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun animationPreparationRejectsUndecodablePngAndRestoresValidPixels() {
        val meta = com.pashkite.artium.core.drawing.media.SavedAnimationMeta(12, 12, 18, true,
            listOf(com.pashkite.artium.core.drawing.media.SavedAnimationFrame("f1", "first")))
        val codec = com.pashkite.artium.core.drawing.media.DocumentExtrasCodec
        val image = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val png = java.io.ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        image.recycle()
        val extras = mapOf("animation.json" to codec.encodeAnimation(meta), "animation/f1.png" to png)
        val ready = codec.prepareAnimation(extras, 12, 12)
        assertThat(ready.frames.single().bitmap.getPixel(0, 0)).isEqualTo(Color.RED)
        ready.frames.single().bitmap.recycle()
        assertThat(runCatching {
            codec.prepareAnimation(extras + ("animation/f1.png" to png.copyOf(24)), 12, 12)
        }.isFailure).isTrue()
    }

    @Test
    fun autosaveDuringPreviewStoresCommittedLayersAndMatchingLog() {
        val c = DrawingEngineController(widthPx = 48, heightPx = 48)
        val initial = c.state.value.layers.single()
        c.execute(DocumentCommand.UpdateLayerProps(c.nextSeq(), 1, layerId = initial.id, props = initial.props.copy(opacity = 0.7f)))
        val committed = c.captureArtworkSnapshot()
        c.previewLayerProps(initial.id, initial.props.copy(opacity = 0.2f))
        assertThat(c.state.value.layers.single().props.opacity).isEqualTo(0.2f)
        val saved = File(tempFolder.root, "preview.artium")
        c.saveAtomic(saved)
        val loaded = ArtiumDocumentCodec.load(saved)
        assertThat(loaded.layers.single().props.opacity).isEqualTo(0.7f)
        assertThat(loaded.commands).isEqualTo(committed.commands)
        c.endPreview()
        c.execute(DocumentCommand.UpdateLayerProps(c.nextSeq(), 2, layerId = initial.id, props = initial.props.copy(opacity = 0.4f)))
        assertThat(committed.commands).hasSize(2)
        assertThat(committed.state.layers.single().props.opacity).isEqualTo(0.7f)
        val beforeRename = c.state.value.revision
        c.renameProject("변경")
        assertThat(c.state.value.revision).isGreaterThan(beforeRename)
        c.resetNewDocument("new", newWidthPx = 48, newHeightPx = 48)
        assertThat(committed.commands).hasSize(2)
        assertThat(c.captureArtworkSnapshot().commands).hasSize(1)
    }

    @Test
    fun backgroundSnapshotsKeepCommandAndLayerRevisionTogether() {
        val c = DrawingEngineController(widthPx = 8, heightPx = 8)
        val initial = c.state.value.layers.single()
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val started = java.util.concurrent.CountDownLatch(1)
        try {
            val reader = executor.submit<Boolean> {
                started.countDown()
                do {
                    val snap = c.captureArtworkSnapshot()
                    if (snap.state.commandCount != snap.commands.size) return@submit false
                    val last = snap.commands.last()
                    if (last is DocumentCommand.UpdateLayerProps && last.props != snap.state.layers.single().props) return@submit false
                } while (running.get())
                true
            }
            assertThat(started.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue()
            repeat(1500) { i ->
                c.execute(DocumentCommand.UpdateLayerProps(c.nextSeq(), i.toLong(), layerId = initial.id,
                    props = initial.props.copy(name = "layer-$i")))
            }
            running.set(false)
            assertThat(reader.get(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue()
            assertThat(c.captureArtworkSnapshot().commands).hasSize(1501)
        } finally {
            running.set(false)
            executor.shutdownNow()
        }
    }

    @Test
    fun extrasSnapshotOlderThanSaveKeepsDocumentDirty() {
        val c = DrawingEngineController(widthPx = 48, heightPx = 48)
        val oldRevision = c.state.value.revision
        c.markDocumentExtrasDirty()
        val file = File(tempFolder.root, "revision.artium")
        c.saveAtomic(file, extrasRevision = oldRevision)
        assertThat(c.state.value.isDirty).isTrue()
        c.saveAtomic(file, extrasRevision = c.state.value.revision)
        assertThat(c.state.value.isDirty).isFalse()
        c.documentExtras = mapOf("note.txt" to byteArrayOf(1, 2, 3))
        c.markDocumentExtrasDirty()
        val savedAt = c.state.value.lastSavedAtMs
        val checkpoint = c.createCheckpoint(tempFolder.root, label = "with extras")
        assertThat(c.state.value.isDirty).isTrue()
        assertThat(c.state.value.lastSavedAtMs).isEqualTo(savedAt)
        val restored = c.restoreCheckpointAsCopy(checkpoint)
        assertThat(restored.documentExtras.getValue("note.txt")).isEqualTo(byteArrayOf(1, 2, 3))
        assertThat(restored.nextSeq()).isGreaterThan(c.getCommandHistory().maxOf { it.sequenceId })
    }

    @Test
    fun psdAndImageExchange_roundTripWorks() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(40, 120, 200))
        }
        val pngFile = File(tempFolder.root, "out.png")
        ImageExchangeCodec.exportImage(bmp, pngFile, ExportImageFormat.PNG)
        assertThat(pngFile.length()).isGreaterThan(0L)

        val psdFile = File(tempFolder.root, "out.psd")
        ImageExchangeCodec.exportBasicPsd(bmp, psdFile)
        val imported = ImageExchangeCodec.importBasicPsd(psdFile)
        assertThat(imported.widthPx).isEqualTo(16)
        assertThat(imported.heightPx).isEqualTo(16)
        val px = imported.compositeBitmap.getPixel(8, 8)
        assertThat(Color.red(px)).isEqualTo(40)
        assertThat(Color.green(px)).isEqualTo(120)
        assertThat(Color.blue(px)).isEqualTo(200)
    }

    @Test
    fun timelapse_enforcesPrivacy_storageBudget_and_finalHold() {
        val logFile = File(tempFolder.root, "timelapse.jsonl")
        val recorder = TimelapseRecorder(logFile = logFile, storageBudgetBytes = 4096L)
        val controller = DrawingEngineController(widthPx = 64, heightPx = 64, timelapseRecorder = recorder)

        // Add a private reference layer with bright green stroke -> MUST NOT appear in timelapse!
        val refLayerId = "ref_layer_1"
        controller.execute(
            DocumentCommand.AddLayer(
                sequenceId = controller.nextSeq(),
                timestampMs = 10L,
                layerId = refLayerId,
                isPrivateOrReference = true,
                layerType = LayerType.REFERENCE,
                props = LayerProps(name = "참고 이미지", isReferenceLayer = true),
                insertIndex = 1,
            ),
        )
        val greenStroke = StrokeRecord(
            strokeId = "ref_s",
            layerId = refLayerId,
            rawPoints = emptyList(),
            renderedPoints = listOf(Vec2(10f, 10f), Vec2(50f, 50f)),
            style = DefaultBrushes.byType(BrushType.ROUND_BRUSH).toStrokeStyle(0xFF00FF00, sizePx = 20f),
            createdAtMs = 11L,
        )
        controller.execute(
            DocumentCommand.AddStroke(
                sequenceId = controller.nextSeq(),
                timestampMs = 11L,
                layerId = refLayerId,
                isPrivateOrReference = true,
                stroke = greenStroke,
            ),
        )

        // Normal black stroke on canvas layer
        val baseLayerId = controller.state.value.layers.first().id
        val blackStroke = greenStroke.copy(
            strokeId = "draw_s",
            layerId = baseLayerId,
            renderedPoints = listOf(Vec2(5f, 32f), Vec2(58f, 32f)),
            style = DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xFF000000, sizePx = 8f),
        )
        controller.execute(
            DocumentCommand.AddStroke(
                sequenceId = controller.nextSeq(),
                timestampMs = 12L,
                layerId = baseLayerId,
                isPrivateOrReference = false,
                stroke = blackStroke,
            ),
        )

        val recorded = recorder.loadCommands()
        assertThat(recorded.none { it.isPrivateOrReference }).isTrue()

        val replayable = TimelapsePlayer.filterReplayableCommands(controller.getCommandHistory())
        assertThat(replayable.none { it.isPrivateOrReference }).isTrue()
        assertThat(replayable.none { it.layerId == refLayerId }).isTrue()

        val replayed = TimelapsePlayer.renderFrameAtStep(64, 64, controller.getCommandHistory(), 100)
        // Green reference stroke at (10,10) must NOT appear in clean timelapse replay
        assertThat(replayed.getPixel(10, 10)).isNotEqualTo(Color.GREEN)

        // Streaming export test with fake VideoFrameSink verifying >=1s final hold
        var capturedFrames = 0
        val fakeSinkFactory: (File, Int, Int, Int) -> VideoFrameSink = { _, _, _, _ ->
            object : VideoFrameSink {
                override fun writeFrame(frameBitmap: Bitmap, presentationTimeUs: Long) {
                    capturedFrames++
                }
                override fun finish() = Unit
                override fun close() = Unit
            }
        }
        val outMp4 = File(tempFolder.root, "timelapse.mp4")
        val exportRes = TimelapseMp4Exporter.export(
            canvasWidthPx = 64,
            canvasHeightPx = 64,
            commands = controller.getCommandHistory(),
            config = TimelapseExportConfig(
                resolution = TimelapseResolution.HD_720P,
                fps = 24,
                targetDurationSeconds = 5,
                finalHoldSeconds = 1.5f,
            ),
            outputFile = outMp4,
            sinkFactory = fakeSinkFactory,
        )
        assertThat(exportRes.finalHoldFrames).isAtLeast(24) // >= 1s at 24fps
        assertThat(exportRes.renderedFrames).isEqualTo(capturedFrames)
    }

    @Test
    fun webtoonAndAnimation_exportSlicesAndGif89a() {
        val doc = WebtoonDocument(
            widthPx = 200,
            heightPx = 500,
            sliceHeightPx = 200,
            panels = listOf(
                WebtoonPanel(bounds = RectFModel(10f, 10f, 190f, 220f), screentone = ScreentonePattern.DOT_GRID),
                WebtoonPanel(bounds = RectFModel(10f, 240f, 190f, 480f), screentone = ScreentonePattern.DIAGONAL_HATCH),
            ),
            bubbles = listOf(
                SpeechBubble(bounds = RectFModel(30f, 40f, 160f, 110f), tailTip = Vec2(120f, 140f), textKo = "안녕하세요!"),
            ),
        )
        val rendered = WebtoonEngine.renderOverlayToBitmap(doc)
        val slices = WebtoonEngine.exportVerticalSlices(rendered, tempFolder.newFolder("webtoon"), sliceHeightPx = 200)
        assertThat(slices).hasSize(3) // 200 + 200 + 100

        // Animation timeline (strictly separate from Timelapse)
        val anim = AnimationTimelineController(widthPx = 32, heightPx = 32, initialFrameCount = 1)
        repeat(24) { anim.addFrame() }
        assertThat(anim.state.value.frames).hasSize(25) // >= 24 frames supported
        anim.setFps(12)
        val onionBmp = anim.renderCurrentWithOnionSkin()
        assertThat(onionBmp.width).isEqualTo(32)

        val pngs = anim.exportPngSequence(tempFolder.newFolder("anim_pngs"))
        assertThat(pngs).hasSize(25)

        val gifFile = File(tempFolder.root, "anim.gif")
        anim.exportAnimatedGif(gifFile)
        val header = gifFile.readBytes().copyOfRange(0, 6).toString(Charsets.US_ASCII)
        assertThat(header).isEqualTo("GIF89a")
    }
}
