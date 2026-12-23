package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label

/** One updated row: the values before ([old]) and after ([new]); both have the same id. */
data class LabelUpdate(val old: Label, val new: Label)

/**
 * The change one edit makes to the stored labels: the unit of storage (one transaction) and of undo ([inverse]). Ids are kept: an
 * inserted row carries the id it will have, a deleted row the id it had.
 */
data class LabelDiff(
    val inserted: List<Label> = emptyList(),
    val deleted: List<Label> = emptyList(),
    val updated: List<LabelUpdate> = emptyList(),
) {
    val isEmpty: Boolean get() = inserted.isEmpty() && deleted.isEmpty() && updated.isEmpty()

    /** The diff that undoes this one: restores the deleted rows (with their ids), removes the inserted, reverts the updates. */
    fun inverse() = LabelDiff(inserted = deleted, deleted = inserted, updated = updated.map { LabelUpdate(it.new, it.old) })

    /** [labels] after this diff, by id, sorted by start. */
    fun applyTo(labels: List<Label>): List<Label> {
        val removed = deleted.mapTo(HashSet()) { it.id }
        val changed = updated.associate { it.new.id to it.new }
        return (labels.filter { it.id !in removed }.map { changed[it.id] ?: it } + inserted).sortedBy { it.startMillis }
    }

    companion object {
        /** The diff from [before] to [after], matched by id. */
        fun between(before: List<Label>, after: List<Label>): LabelDiff {
            val old = before.associateBy { it.id }
            val new = after.associateBy { it.id }
            return LabelDiff(
                inserted = after.filter { it.id !in old }.sortedBy { it.startMillis },
                deleted = before.filter { it.id !in new }.sortedBy { it.startMillis },
                updated = after.mapNotNull { n -> old[n.id]?.takeIf { it != n }?.let { LabelUpdate(it, n) } }
                    .sortedBy { it.new.startMillis },
            )
        }
    }
}
