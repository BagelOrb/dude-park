package com.bagelorb.dudepark.core.labels

import androidx.room.withTransaction
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.domain.labels.EditContext
import com.bagelorb.dudepark.domain.labels.LabelDiff
import com.bagelorb.dudepark.domain.labels.LabelEdits
import com.bagelorb.dudepark.domain.labels.MergeDirection
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Applies label edits ([LabelEdits]) to the database, each in one transaction, and keeps an in-memory undo and redo stack of up to
 * [HISTORY_LIMIT] edits (per app session: Restore and opening or closing an import call [clearHistory]).
 *
 * Every edit loads the labels that matter to it from the database by time, not from what a screen shows: those overlapping the
 * edit's span widened by `detection.maxGapMinutes` ([maxGap]) on each side. An edit returns the applied [LabelDiff] (empty: it
 * changed nothing and is not on the stack), or null when it was refused, or when the label it names no longer exists. While
 * [readOnly] (an import is being viewed) every edit, undo and redo is refused.
 */
class LabelEditor(
    private val database: DudeParkDatabase,
    private val clock: Clock,
    private val readOnly: () -> Boolean,
    private val maxGap: () -> Duration,
) {
    private val dao = database.labelDao()
    private val mutex = Mutex()
    private val undoStack = ArrayDeque<LabelDiff>()
    private val redoStack = ArrayDeque<LabelDiff>()

    val undoDepth: Int get() = undoStack.size
    val redoDepth: Int get() = redoStack.size

    suspend fun assign(startMillis: Long, endMillis: Long, labelClass: LabelClass, note: String? = null): LabelDiff? =
        edit(startMillis, endMillis) { labels, context -> LabelEdits.assign(labels, startMillis, endMillis, labelClass, note, context) }

    suspend fun clear(startMillis: Long, endMillis: Long): LabelDiff? =
        edit(startMillis, endMillis) { labels, context -> LabelEdits.clear(labels, startMillis, endMillis, context) }

    suspend fun split(labelId: Long, atMillis: Long): LabelDiff? =
        editLabel(labelId) { label, labels, context -> LabelEdits.split(labels, label, atMillis, context) }

    suspend fun merge(labelId: Long, direction: MergeDirection): LabelDiff? =
        editLabel(labelId) { label, labels, context -> LabelEdits.merge(labels, label, direction, context) }

    suspend fun setClass(labelId: Long, labelClass: LabelClass): LabelDiff? =
        editLabel(labelId) { label, _, context -> LabelEdits.setClass(label, labelClass, context) }

    suspend fun setNote(labelId: Long, note: String?): LabelDiff? =
        editLabel(labelId) { label, _, context -> LabelEdits.setNote(label, note, context) }

    suspend fun delete(labelId: Long): LabelDiff? = editLabel(labelId) { label, _, _ -> LabelEdits.delete(label) }

    suspend fun resize(labelId: Long, newStartMillis: Long, newEndMillis: Long): LabelDiff? =
        editLabel(labelId, newStartMillis, newEndMillis) { label, labels, context ->
            LabelEdits.resize(labels, label, newStartMillis, newEndMillis, context)
        }

    /** Moves the shared edge of two touching labels; refused when [rightId] is not there. */
    suspend fun moveBoundary(leftId: Long, rightId: Long, atMillis: Long): LabelDiff? =
        editLabel(leftId, atMillis, atMillis) { left, labels, context ->
            labels.firstOrNull { it.id == rightId }?.let { LabelEdits.moveBoundary(labels, left, it, atMillis, context) }
        }

    /** Reverts the newest edit; null when there is none. */
    suspend fun undo(): LabelDiff? = mutex.withLock {
        if (readOnly()) return null
        val diff = undoStack.lastOrNull() ?: return null
        database.withTransaction { apply(diff.inverse()) }
        undoStack.removeLast()
        redoStack.addLast(diff)
        diff.inverse()
    }

    /** Repeats the newest undone edit; null when there is none. */
    suspend fun redo(): LabelDiff? = mutex.withLock {
        if (readOnly()) return null
        val diff = redoStack.lastOrNull() ?: return null
        database.withTransaction { apply(diff) }
        redoStack.removeLast()
        undoStack.addLast(diff)
        diff
    }

    /** Empties both stacks, after any edit that is still being applied. */
    suspend fun clearHistory() = mutex.withLock { dropHistory() }

    /**
     * Runs [block], which changes the labels from outside the editor (a restore's merge), with no edit in between, then drops the
     * history: its diffs no longer fit the data. A [block] that fails (and so changed nothing) keeps it.
     */
    suspend fun replaceData(block: suspend () -> Unit) = mutex.withLock {
        block()
        dropHistory()
    }

    private fun dropHistory() {
        undoStack.clear()
        redoStack.clear()
    }

    private suspend fun edit(
        startMillis: Long,
        endMillis: Long,
        operation: (List<Label>, EditContext) -> LabelDiff?,
    ): LabelDiff? = mutex.withLock {
        if (readOnly()) return null
        record(database.withTransaction { run(startMillis, endMillis, operation) })
    }

    private suspend fun editLabel(
        labelId: Long,
        otherStartMillis: Long? = null,
        otherEndMillis: Long? = null,
        operation: (Label, List<Label>, EditContext) -> LabelDiff?,
    ): LabelDiff? = mutex.withLock {
        if (readOnly()) return null
        record(
            database.withTransaction {
                val label = dao.get(labelId)?.toModel() ?: return@withTransaction null
                val from = minOf(label.startMillis, otherStartMillis ?: label.startMillis)
                val to = maxOf(label.endMillis, otherEndMillis ?: label.endMillis)
                run(from, to) { labels, context ->
                    operation(label, labels, context)
                }
            },
        )
    }

    /** Inside a transaction: loads the labels near the span, runs the [operation] and writes its diff. */
    private suspend fun run(startMillis: Long, endMillis: Long, operation: (List<Label>, EditContext) -> LabelDiff?): LabelDiff? {
        val gap = maxGap().toMillis()
        // +1: the gap is allowed to be exactly maxGap, and the query's bounds are exclusive
        val relevant = dao.overlapping(startMillis - gap - 1, endMillis + gap + 1).map { it.toModel() }
        return operation(relevant, EditContext(clock.millis(), dao.maxId() + 1, gap))?.also { apply(it) }
    }

    private fun record(diff: LabelDiff?): LabelDiff? {
        if (diff != null && !diff.isEmpty) {
            undoStack.addLast(diff)
            while (undoStack.size > HISTORY_LIMIT) undoStack.removeFirst()
            redoStack.clear()
        }
        return diff
    }

    private suspend fun apply(diff: LabelDiff) {
        // In chunks: SQLite on older Android takes at most 999 bound values in one statement.
        diff.deleted.map { it.id }.chunked(DELETE_CHUNK).forEach { dao.deleteByIds(it) }
        diff.updated.forEach { dao.update(it.new.toEntity()) }
        dao.insertAll(diff.inserted.map { it.toEntity() })
    }

    companion object {
        const val HISTORY_LIMIT = 50

        private const val DELETE_CHUNK = 900
    }
}
