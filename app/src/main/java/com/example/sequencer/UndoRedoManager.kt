package com.example.sequencer

data class UndoSnapshot(
    val description: String,
    val state: ProjectState,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Pile Annuler / Rétablir avec descriptions lisibles en français.
 */
class UndoRedoManager(private val maxHistory: Int = Int.MAX_VALUE) {
    private val undoStack = ArrayDeque<UndoSnapshot>()
    private val redoStack = ArrayDeque<UndoSnapshot>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    val undoLabel: String? get() = undoStack.lastOrNull()?.description
    val redoLabel: String? get() = redoStack.lastOrNull()?.description

    /** Historique récent (du plus récent au plus ancien) pour l'affichage Diagnostic. */
    fun historyEntries(): List<String> = undoStack.asReversed().map { it.description }

    fun push(previousState: ProjectState, description: String) {
        undoStack.addLast(UndoSnapshot(description = description, state = previousState))
        if (maxHistory != Int.MAX_VALUE) {
            while (undoStack.size > maxHistory) {
                undoStack.removeFirst()
            }
        }
        redoStack.clear()
    }

    fun undo(currentState: ProjectState): Pair<ProjectState, String>? {
        val snap = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(UndoSnapshot(description = snap.description, state = currentState))
        return snap.state to snap.description
    }

    fun redo(currentState: ProjectState): Pair<ProjectState, String>? {
        val snap = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(UndoSnapshot(description = snap.description, state = currentState))
        return snap.state to snap.description
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
