package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.codec.*
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile

class StreamingVectorArchiveTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun largeVectorMetadataAndJsonlRemainV1Compatible() {
        val style = StrokeStyle("round", BrushType.ROUND_BRUSH, colorArgb = 0xff123456, sizePx = 3f)
        val strokes = VectorStrokeList.from(List(12_000) { i ->
            StrokeRecord("s$i", "v", emptyList(), listOf(Vec2((i % 100).toFloat(), (i % 60).toFloat())), style,
                isVector = true, createdAtMs = i.toLong())
        })
        val props = LayerProps("벡터")
        val layer = DrawingLayer("v", LayerType.VECTOR, props, vectorStrokes = strokes)
        val commands = listOf(DocumentCommand.AddLayer(1, 1, layerId = "v", layerType = LayerType.VECTOR, props = props, insertIndex = 0),
            DocumentCommand.AddStroke(2, 2, layerId = "v", stroke = strokes.last()))
        val manifest = ArtiumArchiveManifest(projectId = "test", name = "Vector", widthPx = 128, heightPx = 128,
            createdAtMs = 1, updatedAtMs = 2, layerCount = 1, commandCount = commands.size)
        val f = folder.newFile("legacy.artium")
        ArtiumDocumentCodec.saveAtomic(f, manifest, listOf(layer), commands)
        // A pre-change format-v1 reader sees the same schema and the same records.
        ZipFile(f).use { zip ->
            val oldMetadata = zip.getInputStream(zip.getEntry("layers.json")).reader(Charsets.UTF_8).readText()
            assertEquals(strokes, ArtiumJson.decodeFromString<List<SerializedLayerMeta>>(oldMetadata).single().vectorStrokes)
            val lines = zip.getInputStream(zip.getEntry("commands.jsonl")).bufferedReader().readLines()
            assertEquals(commands, lines.map { ArtiumJson.decodeFromString(DocumentCommand.serializer(), it) })
        }
        val restored = ArtiumDocumentCodec.load(f)
        assertEquals(manifest, restored.manifest)
        assertEquals(commands, restored.commands)
        assertEquals(strokes, restored.layers.single().vectorStrokes)
    }
}
