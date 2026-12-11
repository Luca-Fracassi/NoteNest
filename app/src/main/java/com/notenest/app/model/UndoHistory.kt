package com.notenest.app.model

/**
 * Undo / redo stack of immutable states. [record] a state after each change;
 * [undo] and [redo] move through the recorded states.
 */
class UndoHistory<T>(private val limit: Int = 100) {
    private val past = ArrayDeque<T>()
    private val future = ArrayDeque<T>()

    var current: T? = null
        private set

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Starts a new history whose only state is [state]. */
    fun reset(state: T) {
        past.clear()
        future.clear()
        current = state
    }

    /** Records [state] as the latest one. Returns false (and changes nothing) if it equals the current state. */
    fun record(state: T): Boolean {
        if (state == current) return false
        current?.let {
            past.addLast(it)
            if (past.size > limit) past.removeFirst()
        }
        future.clear()
        current = state
        return true
    }

    /** Goes back one state and returns it, or null if there is nothing to undo. */
    fun undo(): T? {
        val previous = past.removeLastOrNull() ?: return null
        current?.let { future.addLast(it) }
        current = previous
        return previous
    }

    /** Goes forward one state and returns it, or null if there is nothing to redo. */
    fun redo(): T? {
        val next = future.removeLastOrNull() ?: return null
        current?.let { past.addLast(it) }
        current = next
        return next
    }
}
