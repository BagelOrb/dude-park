package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label

/** The Restore merge rule for labels: live labels win. */
object LabelRestore {
    /**
     * The pieces of the [backup] labels to add: each is clipped to the time no live label covers (and none of the pieces added
     * before it covers), and pieces shorter than [LabelEdits.MIN_LENGTH_MILLIS] are dropped. The pieces keep the class, note and
     * times of creation and update, and get id 0 (the database gives the ids). Never joins pieces.
     */
    fun piecesToAdd(live: List<Label>, backup: List<Label>): List<Label> {
        val covered = live.map { it.startMillis to it.endMillis }.toMutableList()
        val added = mutableListOf<Label>()
        for (label in backup.sortedBy { it.startMillis }) {
            var free = listOf(label.startMillis to label.endMillis)
            for ((coveredStart, coveredEnd) in covered) {
                free = free.flatMap { (start, end) ->
                    if (coveredEnd <= start || coveredStart >= end) {
                        listOf(start to end)
                    } else {
                        val before = (start to coveredStart).takeIf { start < coveredStart }
                        val after = (coveredEnd to end).takeIf { coveredEnd < end }
                        listOfNotNull(before, after)
                    }
                }
            }
            for ((start, end) in free) {
                if (end - start < LabelEdits.MIN_LENGTH_MILLIS) continue
                added += label.copy(id = 0, startMillis = start, endMillis = end)
                covered += start to end
            }
        }
        return added
    }
}
