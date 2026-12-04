package com.pashkite.artium.core.model

/**
 * Resolves the edit log (which keeps every command plus [DocumentCommand.UndoMarker] /
 * [DocumentCommand.RedoMarker] entries) into the commands that actually shape the artwork.
 *
 * The log mirrors the editor's linear undo model exactly:
 * - every non-marker command is pushed on the applied stack and clears the redo stack;
 * - an undo marker moves the most recently applied command to the redo stack;
 * - a redo marker moves the most recently undone command back to the applied stack.
 *
 * The resolution relies only on marker order, never on `targetSequenceId`, so documents saved by
 * older builds (whose markers pointed at the previous log entry) resolve the same way.
 * Markers that have nothing to undo or redo (corrupt or truncated logs) are ignored.
 */
object DocumentCommandHistory {

    fun effectiveCommands(commands: List<DocumentCommand>): List<DocumentCommand> {
        val applied = ArrayList<DocumentCommand>(commands.size)
        val undone = ArrayList<DocumentCommand>()
        for (command in commands) {
            when (command) {
                is DocumentCommand.UndoMarker -> {
                    if (applied.isNotEmpty()) undone += applied.removeAt(applied.lastIndex)
                }
                is DocumentCommand.RedoMarker -> {
                    if (undone.isNotEmpty()) applied += undone.removeAt(undone.lastIndex)
                }
                else -> {
                    applied += command
                    undone.clear()
                }
            }
        }
        return applied
    }
}
