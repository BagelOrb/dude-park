package com.bagelorb.dudepark.feature.timeline

/** A stretch of time `[startMillis, endMillis)`. */
data class Stretch(val startMillis: Long, val endMillis: Long)

/** The times with nothing recorded for longer than [maxGapMillis], from the sorted times of everything that was recorded. */
fun recordingGaps(sortedTimes: LongArray, maxGapMillis: Long): List<Stretch> {
    val gaps = ArrayList<Stretch>()
    for (i in 1 until sortedTimes.size) {
        if (sortedTimes[i] - sortedTimes[i - 1] > maxGapMillis) gaps += Stretch(sortedTimes[i - 1], sortedTimes[i])
    }
    return gaps
}

/** The stretches that overlap `(fromMillis, toMillis)`, by binary search: the stretches are in time order and don't overlap. */
fun List<Stretch>.visibleStretches(fromMillis: Long, toMillis: Long): List<Stretch> {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].endMillis > fromMillis) high = mid else low = mid + 1
    }
    val first = low
    high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].startMillis >= toMillis) high = mid else low = mid + 1
    }
    return subList(first, low)
}
