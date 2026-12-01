package com.pashkite.artium.core.drawing

import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.timelapse.Mp4VideoValidator
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class GalleryExportAndPersistenceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun multiLayerArtiumDocument_roundTripsAllLayerMetadataAndThumbnail() {
        val controller = DrawingEngineController(projectName = "다중 레이어 작품", widthPx = 64, heightPx = 64)
        controller.execute(
            DocumentCommand.AddLayer(
                sequenceId = controller.nextSeq(),
                timestampMs = 10L,
                layerId = "layer_lineart",
                layerType = LayerType.VECTOR,
                props = LayerProps(name = "선화 레이어", visible = true, opacity = 0.85f, blendMode = BlendModeType.MULTIPLY),
                insertIndex = 1,
            ),
        )
        controller.execute(
            DocumentCommand.AddLayer(
                sequenceId = controller.nextSeq(),
                timestampMs = 20L,
                layerId = "layer_hidden",
                layerType = LayerType.RASTER,
                props = LayerProps(name = "숨김 레이어", visible = false, opacity = 0.5f),
                insertIndex = 2,
            ),
        )

        val file = File(tempFolder.root, "multi.artium")
        controller.saveAtomic(file, nowMs = 9999L)

        val thumb = File(tempFolder.root, "multi.thumb.png")
        controller.exportThumbnail(thumb, maxDimPx = 32)
        assertThat(thumb.exists()).isTrue()
        assertThat(thumb.length()).isGreaterThan(0L)

        // Load into a brand-new controller and verify full metadata & layer order preservation
        val loaded = ArtiumDocumentCodec.load(file)
        val restored = DrawingEngineController(widthPx = 32, heightPx = 32)
        restored.loadDocument(loaded)

        val st = restored.state.value
        assertThat(st.projectName).isEqualTo("다중 레이어 작품")
        assertThat(st.widthPx).isEqualTo(64)
        assertThat(st.heightPx).isEqualTo(64)
        assertThat(st.layers).hasSize(3)
        assertThat(st.layers[1].props.name).isEqualTo("선화 레이어")
        assertThat(st.layers[1].props.blendMode).isEqualTo(BlendModeType.MULTIPLY)
        assertThat(st.layers[1].props.opacity).isWithin(0.01f).of(0.85f)
        assertThat(st.layers[2].props.visible).isFalse()

        // Transparent PNG composite vs opaque white composite
        val transparentBmp = restored.renderComposite(excludePrivateAndRef = true, transparentBackground = true)
        val opaqueBmp = restored.renderComposite(excludePrivateAndRef = true, transparentBackground = false)
        assertThat(Color.alpha(transparentBmp.getPixel(0, 0))).isEqualTo(0)
        assertThat(opaqueBmp.width).isEqualTo(64)
        assertThat(opaqueBmp.height).isEqualTo(64)
    }

    @Test
    fun mp4VideoValidator_rejectsMissingZeroByteAndCorruptFiles() {
        val missing = File(tempFolder.root, "missing.mp4")
        assertThat(Mp4VideoValidator.validate(missing).isValid).isFalse()

        val empty = File(tempFolder.root, "empty.mp4").apply { createNewFile() }
        assertThat(Mp4VideoValidator.validate(empty).isValid).isFalse()

        val corrupt = File(tempFolder.root, "corrupt.mp4").apply { writeText("not-a-valid-mp4-container") }
        assertThat(Mp4VideoValidator.validate(corrupt).isValid).isFalse()
    }
}
