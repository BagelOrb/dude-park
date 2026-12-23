package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Random edit sequences: the invariant holds after every edit, and every diff's inverse restores the rows and their ids. */
class LabelEditsPropertyTest {
    private val second = 1_000L
    private val maxGap = 300 * second

    @Suppress("CyclomaticComplexMethod") // one branch per kind of edit
    private fun randomEdit(random: Random, labels: List<Label>, nowMillis: Long): LabelDiff? {
        val context = EditContext(nowMillis, (labels.maxOfOrNull { it.id } ?: 0) + 1, maxGap)
        fun time() = random.nextLong(0, 2_000) * second // a 2000 s world: collisions and short remnants are common
        fun span(): Pair<Long, Long> = listOf(time(), time()).sorted().let { it[0] to it[1] }
        val cls = LabelClass.entries[random.nextInt(LabelClass.entries.size)]
        val note = listOf(null, "a", "b")[random.nextInt(3)]
        val label = labels.takeIf { it.isNotEmpty() }?.random(random)
        return when (random.nextInt(8)) {
            0, 1 -> span().let { (s, e) -> LabelEdits.assign(labels, s, e, cls, note, context) }
            2 -> span().let { (s, e) -> LabelEdits.clear(labels, s, e, context) }
            3 -> label?.let { LabelEdits.split(labels, it, time(), context) }
            4 -> label?.let { LabelEdits.merge(labels, it, MergeDirection.entries[random.nextInt(2)], context) }
            5 -> label?.let { LabelEdits.resize(labels, it, span().first, span().second, context) }
            6 -> label?.let { LabelEdits.setClass(it, cls, context) }
            else -> label?.let { LabelEdits.delete(it) }
        }
    }

    @Test
    fun labelsNeverOverlapAndNoneIsShorterThanTheMinimumAfterAnyEditSequence() {
        repeat(300) { seed ->
            val random = Random(seed)
            var labels = emptyList<Label>()
            repeat(60) { step ->
                val diff = randomEdit(random, labels, 5_000_000L + step) ?: return@repeat
                labels = diff.applyTo(labels)
                labels.zipWithNext().forEach { (a, b) -> assertTrue("overlap (seed $seed step $step): $a $b", a.endMillis <= b.startMillis) }
                labels.forEach { assertTrue("too short (seed $seed step $step): $it", it.lengthMillis >= LabelEdits.MIN_LENGTH_MILLIS) }
                assertEquals("ids unique (seed $seed step $step)", labels.size, labels.map { it.id }.toSet().size)
            }
        }
    }

    @Test
    fun theInverseOfEveryDiffRestoresTheRowsAndTheirIds() {
        repeat(300) { seed ->
            val random = Random(seed)
            var labels = emptyList<Label>()
            repeat(60) { step ->
                val diff = randomEdit(random, labels, 5_000_000L + step) ?: return@repeat
                val after = diff.applyTo(labels)
                assertEquals("undo (seed $seed step $step)", labels.sortedBy { it.id }, diff.inverse().applyTo(after).sortedBy { it.id })
                assertEquals("redo (seed $seed step $step)", after, diff.inverse().inverse().applyTo(labels))
                labels = after
            }
        }
    }

    /** The editor loads only the labels near the edit: an assign must give the same diff from those as from all of them. */
    @Test
    fun anAssignDoesNotDependOnHowManyFurtherLabelsWereLoaded() {
        repeat(300) { seed ->
            val random = Random(seed)
            var labels = emptyList<Label>()
            repeat(60) { step ->
                val context = EditContext(5_000_000L + step, 1_000L + step * 10, maxGap)
                val start = random.nextLong(0, 2_000) * second
                val end = start + random.nextLong(10, 400) * second
                val cls = LabelClass.entries[random.nextInt(2)]
                val touching = labels.filter { it.startMillis <= end && it.endMillis >= start }
                assertEquals("seed $seed step $step", LabelEdits.assign(labels, start, end, cls, null, context), LabelEdits.assign(touching, start, end, cls, null, context))
                labels = (randomEdit(random, labels, 5_000_000L + step) ?: return@repeat).applyTo(labels)
            }
        }
    }
}
