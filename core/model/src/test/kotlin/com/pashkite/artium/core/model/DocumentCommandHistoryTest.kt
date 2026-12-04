package com.pashkite.artium.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DocumentCommandHistoryTest {

    private var seq = 0L

    private fun cmd(layer: String): DocumentCommand =
        DocumentCommand.DeleteLayer(sequenceId = ++seq, timestampMs = seq, layerId = layer)

    private fun undo(): DocumentCommand =
        DocumentCommand.UndoMarker(sequenceId = ++seq, timestampMs = seq, layerId = "", targetSequenceId = 0L)

    private fun redo(): DocumentCommand =
        DocumentCommand.RedoMarker(sequenceId = ++seq, timestampMs = seq, layerId = "", targetSequenceId = 0L)

    private fun List<DocumentCommand>.ids() = map { it.layerId }

    @Test
    fun undoneCommandsAreDropped_redoneCommandsKeptInOrder() {
        val log = listOf(cmd("a"), cmd("b"), cmd("c"), undo(), undo(), redo())
        assertThat(DocumentCommandHistory.effectiveCommands(log).ids()).containsExactly("a", "b").inOrder()
    }

    @Test
    fun newCommandAfterUndo_discardsTheRedoBranch() {
        val log = listOf(cmd("a"), cmd("b"), undo(), cmd("c"), redo())
        // "b" can no longer be redone once "c" was drawn; the stray redo marker is ignored.
        assertThat(DocumentCommandHistory.effectiveCommands(log).ids()).containsExactly("a", "c").inOrder()
    }

    @Test
    fun markersWithNothingToActOn_areIgnored() {
        val log = listOf(redo(), cmd("a"), undo(), undo(), redo(), redo())
        assertThat(DocumentCommandHistory.effectiveCommands(log).ids()).containsExactly("a")
    }

    @Test
    fun markersOnly_resolveByOrder_notByTargetSequenceId() {
        // Older builds wrote targetSequenceId = the previous log entry (possibly another marker).
        val a = cmd("a")
        val b = cmd("b")
        val u1 = DocumentCommand.UndoMarker(sequenceId = ++seq, timestampMs = seq, layerId = "", targetSequenceId = b.sequenceId)
        val u2 = DocumentCommand.UndoMarker(sequenceId = ++seq, timestampMs = seq, layerId = "", targetSequenceId = u1.sequenceId)
        assertThat(DocumentCommandHistory.effectiveCommands(listOf(a, b, u1, u2))).isEmpty()
    }

    @Test
    fun logWithoutMarkers_isUnchanged() {
        val log = listOf(cmd("a"), cmd("b"), cmd("c"))
        assertThat(DocumentCommandHistory.effectiveCommands(log)).isEqualTo(log)
    }

    @Test
    fun newCommands_roundTripThroughJson() {
        val cmds: List<DocumentCommand> = listOf(
            DocumentCommand.DuplicateLayer(1, 1, layerId = "a", newLayerId = "b", newName = "복사", insertIndex = 2),
            DocumentCommand.ClearLayer(2, 1, layerId = "a"),
            DocumentCommand.PlaceImage(3, 1, layerId = "i", name = "사진", pngBase64 = "AAAA", matrix = Matrix2D.IDENTITY, insertIndex = 0),
            DocumentCommand.ApplyFilter(4, 1, layerId = "a", filter = LayerFilterType.GAUSSIAN_BLUR, amount = 3f, selectionPolygon = listOf(Vec2(1f, 2f))),
            DocumentCommand.FillGradient(5, 1, layerId = "a", start = Vec2(0f, 0f), end = Vec2(5f, 5f), startColorArgb = 1, endColorArgb = 2, radial = true),
            DocumentCommand.SetText(6, 1, layerId = "t", text = TextSpec("안녕", Vec2(1f, 1f), 20f, 0xFF000000)),
        )
        for (c in cmds) {
            val json = ArtiumJson.encodeToString(DocumentCommand.serializer(), c)
            assertThat(ArtiumJson.decodeFromString(DocumentCommand.serializer(), json)).isEqualTo(c)
        }
    }
}
