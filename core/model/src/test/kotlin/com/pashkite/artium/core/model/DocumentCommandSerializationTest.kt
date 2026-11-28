package com.pashkite.artium.core.model

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import org.junit.Test

class DocumentCommandSerializationTest {

    private fun sampleStroke(): StrokeRecord = StrokeRecord(
        strokeId = "stroke-001",
        layerId = "layer-001",
        rawPoints = listOf(
            RawStylusPoint(
                x = 10.5f,
                y = 20.25f,
                t = 1000L,
                pressure = 0.72f,
                tilt = 0.35f,
                orientation = 1.2f,
                toolType = StylusToolType.STYLUS,
            ),
            RawStylusPoint(
                x = 42.0f,
                y = 58.75f,
                t = 1016L,
                pressure = 0.85f,
                tilt = 0.31f,
                orientation = 1.25f,
                toolType = StylusToolType.STYLUS,
            ),
        ),
        renderedPoints = listOf(Vec2(10.5f, 20.25f), Vec2(26.25f, 39.5f), Vec2(42.0f, 58.75f)),
        style = StrokeStyle(
            brushId = "brush-pencil-hb",
            brushType = BrushType.PENCIL,
            brushVersion = 2,
            colorArgb = 0xFF222222,
            sizePx = 6.5f,
            opacity = 0.9f,
            stabilization = 40,
            pressureSensitivity = 1.1f,
        ),
        isAutoCorrected = false,
        isVector = true,
        vectorWidths = listOf(4.2f, 5.1f, 6.0f),
        createdAtMs = 1_700_000_000_000L,
    )

    private fun all16Commands(): List<DocumentCommand> {
        val stroke = sampleStroke()
        val props = LayerProps(
            name = "선화 레이어",
            visible = true,
            opacity = 0.85f,
            blendMode = BlendModeType.MULTIPLY,
            alphaLock = true,
            clippingMask = false,
            hasLayerMask = true,
            isReferenceLayer = true,
            isLocked = false,
            parentGroupId = "group-1",
        )
        return listOf(
            DocumentCommand.AddStroke(
                sequenceId = 1L,
                timestampMs = 1001L,
                brushVersion = 2,
                prngSeed = 111L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                stroke = stroke,
            ),
            DocumentCommand.EraseStroke(
                sequenceId = 2L,
                timestampMs = 1002L,
                brushVersion = 2,
                prngSeed = 112L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                targetStrokeId = "stroke-001",
                eraseMode = EraseMode.INTERSECTION,
                eraserPath = listOf(Vec2(12f, 14f), Vec2(18f, 22f)),
                eraserRadiusPx = 12f,
                resultingSegments = listOf(stroke.copy(strokeId = "stroke-001-seg1")),
            ),
            DocumentCommand.EditVectorControlPoint(
                sequenceId = 3L,
                timestampMs = 1003L,
                brushVersion = 2,
                prngSeed = 113L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                strokeId = "stroke-001",
                pointIndex = 1,
                newPosition = Vec2(28f, 41f),
                newWidth = 5.5f,
                newColorArgb = 0xFF111111,
            ),
            DocumentCommand.FloodFill(
                sequenceId = 4L,
                timestampMs = 1004L,
                brushVersion = 1,
                prngSeed = 114L,
                layerId = "layer-2",
                isPrivateOrReference = false,
                seedPoint = Vec2(120f, 180f),
                colorArgb = 0xFF3F51B5,
                tolerance = 24,
                gapClosePx = 4,
                expandPx = 2,
                referenceMode = FillReferenceMode.REFERENCE_LAYER,
                lassoPolygon = listOf(Vec2(0f, 0f), Vec2(200f, 0f), Vec2(200f, 200f)),
                affectedTileHash = "sha256-fill-tile",
            ),
            DocumentCommand.AddLayer(
                sequenceId = 5L,
                timestampMs = 1005L,
                brushVersion = 1,
                prngSeed = 115L,
                layerId = "layer-ref",
                isPrivateOrReference = true,
                layerType = LayerType.REFERENCE,
                props = props,
                insertIndex = 0,
            ),
            DocumentCommand.DeleteLayer(
                sequenceId = 6L,
                timestampMs = 1006L,
                brushVersion = 1,
                prngSeed = 116L,
                layerId = "layer-temp",
                isPrivateOrReference = false,
                deletedLayerSnapshotHash = "sha256-deleted",
            ),
            DocumentCommand.ReorderLayer(
                sequenceId = 7L,
                timestampMs = 1007L,
                brushVersion = 1,
                prngSeed = 117L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                fromIndex = 1,
                toIndex = 3,
                newParentGroupId = "group-2",
            ),
            DocumentCommand.UpdateLayerProps(
                sequenceId = 8L,
                timestampMs = 1008L,
                brushVersion = 1,
                prngSeed = 118L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                props = props.copy(opacity = 0.6f),
            ),
            DocumentCommand.MergeLayers(
                sequenceId = 9L,
                timestampMs = 1009L,
                brushVersion = 1,
                prngSeed = 119L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                sourceLayerIds = listOf("layer-1", "layer-2"),
                targetLayerId = "layer-merged",
                mergedTileHash = "sha256-merged",
            ),
            DocumentCommand.TransformSelection(
                sequenceId = 10L,
                timestampMs = 1010L,
                brushVersion = 1,
                prngSeed = 120L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                selectionPolygon = listOf(Vec2(10f, 10f), Vec2(90f, 10f), Vec2(90f, 90f), Vec2(10f, 90f)),
                matrix = Matrix2D(listOf(1.2f, 0f, 5f, 0f, 1.2f, -3f, 0f, 0f, 1f)),
                cropBounds = RectFModel(0f, 0f, 1024f, 1024f),
                affectedTileHash = "sha256-transform",
            ),
            DocumentCommand.LiquifyPush(
                sequenceId = 11L,
                timestampMs = 1011L,
                brushVersion = 1,
                prngSeed = 121L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                points = listOf(Vec2(50f, 50f), Vec2(65f, 52f)),
                radiusPx = 40f,
                strength = 0.6f,
                affectedTileHash = "sha256-liquify",
            ),
            DocumentCommand.MeshWarp(
                sequenceId = 12L,
                timestampMs = 1012L,
                brushVersion = 1,
                prngSeed = 122L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                gridCols = 2,
                gridRows = 2,
                controlPoints = listOf(Vec2(0f, 0f), Vec2(100f, 5f), Vec2(0f, 100f), Vec2(105f, 98f)),
                affectedTileHash = "sha256-mesh",
            ),
            DocumentCommand.ColorAdjust(
                sequenceId = 13L,
                timestampMs = 1013L,
                brushVersion = 1,
                prngSeed = 123L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                hueDelta = 12f,
                saturationDelta = 0.15f,
                brightnessDelta = -0.05f,
                levelsBlack = 0.05f,
                levelsMid = 0.52f,
                levelsWhite = 0.95f,
                useSelectionMask = true,
            ),
            DocumentCommand.CheckpointMarker(
                sequenceId = 14L,
                timestampMs = 1014L,
                brushVersion = 1,
                prngSeed = 124L,
                layerId = "document",
                isPrivateOrReference = false,
                checkpointId = "cp-001",
                label = "선화 완료",
                isManualPin = true,
                snapshotPath = "checkpoints/cp-001.bin",
                snapshotSha256 = "abcdef0123456789",
                excludesPrivateOrReference = true,
            ),
            DocumentCommand.UndoMarker(
                sequenceId = 15L,
                timestampMs = 1015L,
                brushVersion = 1,
                prngSeed = 125L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                targetSequenceId = 13L,
            ),
            DocumentCommand.RedoMarker(
                sequenceId = 16L,
                timestampMs = 1016L,
                brushVersion = 1,
                prngSeed = 126L,
                layerId = "layer-1",
                isPrivateOrReference = false,
                targetSequenceId = 13L,
            ),
        )
    }

    @Test
    fun all16DocumentCommands_roundTripIndividually_preservingAllJournalMetadata() {
        val commands = all16Commands()
        assertThat(commands).hasSize(16)

        commands.forEach { command ->
            val encoded = ArtiumJson.encodeToString(DocumentCommand.serializer(), command)
            val decoded = ArtiumJson.decodeFromString(DocumentCommand.serializer(), encoded)
            assertThat(decoded).isEqualTo(command)
            assertThat(decoded.sequenceId).isEqualTo(command.sequenceId)
            assertThat(decoded.timestampMs).isEqualTo(command.timestampMs)
            assertThat(decoded.brushVersion).isEqualTo(command.brushVersion)
            assertThat(decoded.prngSeed).isEqualTo(command.prngSeed)
            assertThat(decoded.layerId).isEqualTo(command.layerId)
            assertThat(decoded.isPrivateOrReference).isEqualTo(command.isPrivateOrReference)
        }
    }

    @Test
    fun polymorphicCommandJournalList_roundTripsCleanly() {
        val commands = all16Commands()
        val listSerializer = ListSerializer(DocumentCommand.serializer())

        val json = ArtiumJson.encodeToString(listSerializer, commands)
        val decoded = ArtiumJson.decodeFromString(listSerializer, json)

        assertThat(decoded).isEqualTo(commands)
        assertThat(decoded.map { it::class }).containsNoDuplicates()
    }
}
