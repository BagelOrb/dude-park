package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass

/**
 * What an edit needs besides the labels: the time, the first id it may give to a new row (a new row takes this and the ids after
 * it), and `detection.maxGapMinutes` in millis.
 */
data class EditContext(val nowMillis: Long, val firstFreeId: Long, val maxGapMillis: Long)

enum class MergeDirection { PREVIOUS, NEXT }

/**
 * The edit operations on labels as pure functions (docs/specs/labels-and-dashboard.md). Each takes the labels that are relevant
 * to it (sorted or not, never overlapping) and returns the [LabelDiff] that keeps them non-overlapping and none shorter than
 * [MIN_LENGTH_MILLIS]. A null result means the edit is refused; an empty diff means it changes nothing.
 *
 * Internally an edit builds the labels as they should be afterwards (rows that are not stored yet have id 0) and [finish] turns
 * that into a diff: ids for the new rows, the update time for rows whose content changed, no change for rows that are the same.
 */
object LabelEdits {
    /** A label is never shorter than this: a trim leaving less drops the remnant. The spec fixes it; it is not a setting. */
    const val MIN_LENGTH_MILLIS = 10_000L

    /**
     * [startMillis, endMillis) gets [labelClass]; the parts of other labels it overlaps are trimmed or split, then the new label is
     * joined with the labels of the same class and note that it overlaps or that touch it: never further than those, so the parts
     * of a split elsewhere stay apart. A range already inside such a label changes nothing. Refused under the minimum length.
     */
    fun assign(
        labels: List<Label>,
        startMillis: Long,
        endMillis: Long,
        labelClass: LabelClass,
        note: String?,
        context: EditContext,
    ): LabelDiff? {
        if (endMillis - startMillis < MIN_LENGTH_MILLIS) return null
        val created = Label(NEW, startMillis, endMillis, labelClass, note.orNone(), context.nowMillis, context.nowMillis)
        val alreadySo = labels.any { it.startMillis <= startMillis && it.endMillis >= endMillis && it.sameKind(created) }
        if (alreadySo) return LabelDiff()
        return place(labels, labels, created, joinAtStart = true, joinAtEnd = true, context)
    }

    /** The range loses its labels: overlapping ones are trimmed or split, nothing is joined. */
    fun clear(labels: List<Label>, startMillis: Long, endMillis: Long, context: EditContext): LabelDiff {
        if (endMillis <= startMillis) return LabelDiff()
        return finish(labels, cut(labels, startMillis, endMillis, context), context)
    }

    /** One label becomes two at [atMillis], both keeping class and note; refused when a part would be under the minimum. */
    fun split(labels: List<Label>, label: Label, atMillis: Long, context: EditContext): LabelDiff? {
        if (atMillis - label.startMillis < MIN_LENGTH_MILLIS || label.endMillis - atMillis < MIN_LENGTH_MILLIS) return null
        val right = label.copy(id = NEW, startMillis = atMillis, createdMillis = context.nowMillis, updatedMillis = context.nowMillis)
        return finish(labels, labels.filter { it.id != label.id } + label.copy(endMillis = atMillis) + right, context)
    }

    /**
     * [label] and its previous or next adjacent label (the nearest one, with a gap of at most `maxGap`) become one spanning both and
     * the gap. The result takes the class, note and id of the longer one (the earlier on a tie). Refused without such a neighbour.
     */
    fun merge(labels: List<Label>, label: Label, direction: MergeDirection, context: EditContext): LabelDiff? {
        val others = labels.filter { it.id != label.id }
        val neighbour = when (direction) {
            MergeDirection.PREVIOUS -> others.filter { it.endMillis <= label.startMillis }.maxByOrNull { it.endMillis }
            MergeDirection.NEXT -> others.filter { it.startMillis >= label.endMillis }.minByOrNull { it.startMillis }
        } ?: return null
        val (first, second) = if (direction == MergeDirection.PREVIOUS) neighbour to label else label to neighbour
        if (second.startMillis - first.endMillis > context.maxGapMillis) return null
        val survivor = if (second.lengthMillis > first.lengthMillis) second else first
        val merged = survivor.copy(startMillis = first.startMillis, endMillis = second.endMillis)
        return finish(labels, labels.filter { it.id != first.id && it.id != second.id } + merged, context)
    }

    fun setClass(label: Label, labelClass: LabelClass, context: EditContext): LabelDiff =
        change(label, label.copy(labelClass = labelClass), context)

    /** A blank [note] clears it. */
    fun setNote(label: Label, note: String?, context: EditContext): LabelDiff = change(label, label.copy(note = note.orNone()), context)

    fun delete(label: Label) = LabelDiff(deleted = listOf(label))

    /**
     * [label] gets the new span; neighbours are trimmed as in [assign], then it is joined with the labels of the same class and
     * note that it now overlaps, or that touch an edge that moved. A neighbour at an edge that stayed (the other part of a split)
     * is left alone. Refused under the minimum length.
     */
    fun resize(labels: List<Label>, label: Label, newStartMillis: Long, newEndMillis: Long, context: EditContext): LabelDiff? {
        if (newEndMillis - newStartMillis < MIN_LENGTH_MILLIS) return null
        return place(
            labels, labels.filter { it.id != label.id }, label.copy(startMillis = newStartMillis, endMillis = newEndMillis),
            joinAtStart = newStartMillis != label.startMillis, joinAtEnd = newEndMillis != label.endMillis, context,
        )
    }

    /**
     * The boundary where [left] ends and [right] starts moves to [atMillis]: both labels follow, so neither class nor split changes and
     * nothing is joined. Refused when the two don't touch or a part would be under the minimum.
     */
    fun moveBoundary(labels: List<Label>, left: Label, right: Label, atMillis: Long, context: EditContext): LabelDiff? {
        if (left.endMillis != right.startMillis) return null
        if (atMillis - left.startMillis < MIN_LENGTH_MILLIS || right.endMillis - atMillis < MIN_LENGTH_MILLIS) return null
        val others = labels.filter { it.id != left.id && it.id != right.id }
        val moved = others + left.copy(endMillis = atMillis) + right.copy(startMillis = atMillis)
        return finish(labels, moved, context)
    }

    /**
     * The label a selection counts as, for the actions that need one (merge, split): the label containing the selection's start.
     * A selection that spans several labels thus acts on the first; one starting in no label has none.
     */
    fun selectedLabel(labels: List<Label>, selectionStartMillis: Long): Label? =
        labels.firstOrNull { selectionStartMillis >= it.startMillis && selectionStartMillis < it.endMillis }

    private const val NEW = 0L

    private fun String?.orNone() = this?.takeIf { it.isNotBlank() }

    private fun change(old: Label, new: Label, context: EditContext) =
        if (old == new) LabelDiff() else LabelDiff(updated = listOf(LabelUpdate(old, new.copy(updatedMillis = context.nowMillis))))

    /**
     * Puts [target] among [others]: the labels of its class and note that it overlaps, or touches at an edge to join at, become part
     * of it (whole, so no remnant of them is cut off first), and the rest is trimmed around it. The earliest of their ids survives.
     */
    private fun place(
        before: List<Label>,
        others: List<Label>,
        target: Label,
        joinAtStart: Boolean,
        joinAtEnd: Boolean,
        context: EditContext,
    ): LabelDiff {
        val absorbed = others.filter {
            it.sameKind(target) && (
                (it.startMillis < target.endMillis && it.endMillis > target.startMillis) ||
                    (joinAtStart && it.endMillis == target.startMillis) || (joinAtEnd && it.startMillis == target.endMillis)
                )
        }
        val group = (absorbed + target).sortedBy { it.startMillis }
        val survivor = group.firstOrNull { it.id != NEW } ?: target
        val joined = target.copy(
            id = survivor.id,
            startMillis = group.minOf { it.startMillis },
            endMillis = group.maxOf { it.endMillis },
            createdMillis = survivor.createdMillis,
        )
        return finish(before, cut(others - absorbed.toSet(), joined.startMillis, joined.endMillis, context) + joined, context)
    }

    private fun Label.sameKind(other: Label) = labelClass == other.labelClass && note == other.note

    /**
     * [labels] without the range: overlapping ones are trimmed or split; a part under the minimum is dropped. A split's right part is a
     * new row.
     */
    private fun cut(labels: List<Label>, startMillis: Long, endMillis: Long, context: EditContext): List<Label> = labels.flatMap { label ->
        if (label.endMillis <= startMillis || label.startMillis >= endMillis) return@flatMap listOf(label)
        val left = label.copy(endMillis = startMillis).takeIf { label.startMillis < startMillis && it.lengthMillis >= MIN_LENGTH_MILLIS }
        val rightRow = label.copy(startMillis = endMillis)
        val newRow = if (left != null) {
            rightRow.copy(id = NEW, createdMillis = context.nowMillis, updatedMillis = context.nowMillis)
        } else {
            rightRow
        }
        val right = newRow
            .takeIf { label.endMillis > endMillis && it.lengthMillis >= MIN_LENGTH_MILLIS }
        listOfNotNull(left, right)
    }

    /**
     * The diff from [before] to [working]: ids for the new rows (in time order), update time on rows whose content changed, nothing for
     * rows that didn't.
     */
    private fun finish(before: List<Label>, working: List<Label>, context: EditContext): LabelDiff {
        var nextId = context.firstFreeId
        val old = before.associateBy { it.id }
        val after = working.sortedBy { it.startMillis }.map { row ->
            val previous = old[row.id]
            when {
                row.id == NEW -> row.copy(id = nextId++)
                previous == null -> row
                row.sameContent(previous) -> previous
                else -> row.copy(updatedMillis = context.nowMillis)
            }
        }
        return LabelDiff.between(before, after)
    }

    private fun Label.sameContent(other: Label) =
        startMillis == other.startMillis && endMillis == other.endMillis && labelClass == other.labelClass && note == other.note
}
