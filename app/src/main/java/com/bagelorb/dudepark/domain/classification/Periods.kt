package com.bagelorb.dudepark.domain.classification

import java.util.PriorityQueue

/**
 * Successive units of one class with no untracked piece between, from unit [first] to unit [last]: a period in the making, linked to
 * its tracked neighbours.
 */
internal class Run(val first: Int, var last: Int, var classIndex: Int, val scores: DoubleArray) {
    var previous: Run? = null
    var next: Run? = null

    /** Raised at every change, so that what the queue knows of a run can be told to be outdated. */
    var version = 0
}

private class Queued(val run: Run, val millis: Long) {
    val version = run.version
}

/**
 * Gives each run shorter than [minMillis] (and each of no length) that has a neighbour the class of the neighbour that explains its
 * evidence best, the shortest first and the earlier of equals, and joins it with the neighbours of that class. O(n log n).
 */
internal fun absorbShortRuns(runs: List<Run>, units: Units, minMillis: Long, checkCancelled: () -> Unit) {
    fun length(run: Run) = units.end[run.last] - units.start[run.first]

    val queue = PriorityQueue<Queued>(compareBy<Queued> { it.millis }.thenBy { it.run.first })

    fun offer(run: Run) {
        val millis = length(run)
        if (millis < maxOf(minMillis, 1) && (run.previous != null || run.next != null)) queue.add(Queued(run, millis))
    }

    runs.forEach(::offer)
    while (queue.isNotEmpty()) {
        checkCancelled()
        val queued = queue.remove()
        var run = queued.run
        if (queued.version != run.version) continue
        run.classIndex = listOfNotNull(run.previous, run.next)
            .map { it.classIndex }
            .sorted()
            .maxBy { run.scores[it] }
        run.previous?.takeIf { it.classIndex == run.classIndex }?.let {
            join(it, run)
            run = it
        }
        run.next?.takeIf { it.classIndex == run.classIndex }?.let { join(run, it) }
        run.version++
        offer(run)
    }
}

/** Makes [run] take in [after], the run that follows it, which drops out. */
private fun join(run: Run, after: Run) {
    run.last = after.last
    run.scores.add(after.scores)
    run.next = after.next
    after.next?.previous = run
    after.version++
}
