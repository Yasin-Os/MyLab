package com.yasin.mylab.editor.undo

import com.yasin.mylab.editor.model.PainterProject

class UndoRedoManager(private val maxHistory: Int = 40) {

    private val undoStack = ArrayDeque<PainterProject>()
    private val redoStack = ArrayDeque<PainterProject>()

    fun reset(project: PainterProject) {
        undoStack.clear()
        redoStack.clear()
    }

    fun pushSnapshot(currentProjectBeforeChange: PainterProject) {
        undoStack.addLast(currentProjectBeforeChange.deepCopy())
        while (undoStack.size > maxHistory) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(currentProject: PainterProject): PainterProject? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(currentProject.deepCopy())
        return undoStack.removeLast().deepCopy()
    }

    fun redo(currentProject: PainterProject): PainterProject? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(currentProject.deepCopy())
        return redoStack.removeLast().deepCopy()
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()
}
