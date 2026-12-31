package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.core.track.readTrackLog
import com.bagelorb.dudepark.core.track.tuningOf
import com.bagelorb.dudepark.domain.history.HistoryEntry
import com.bagelorb.dudepark.domain.history.HistoryFilter
import com.bagelorb.dudepark.domain.history.HistoryItem
import com.bagelorb.dudepark.domain.history.OfVehicle
import com.bagelorb.dudepark.domain.history.historyEntries
import com.bagelorb.dudepark.domain.history.historyItems
import com.bagelorb.dudepark.domain.history.joined
import com.bagelorb.dudepark.domain.pins.tripsOf
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The [entries] found so far, the newest first; [isDone] when no more are being looked for, [isAll] when there are no more. */
data class HistoryPage(val entries: List<HistoryEntry>, val isDone: Boolean, val isAll: Boolean)

/**
 * The trips in my [own] log, up to when it was made: the way back through the log is analysed a day at a time, and only as far as it is
 * asked for, as all of it would take minutes. A day is analysed once; which vehicle its trips were with follows the [parkPins].
 */
class TripHistory(
    private val own: OwnData,
    private val parkPins: ParkPinRepository,
    clock: Clock,
    private val dispatcher: CoroutineDispatcher,
) {
    private val now = clock.instant()
    private val settings = own.settings.settings.value
    private val rules = parkPinRulesOf(settings)
    private val days = mutableMapOf<Long, List<HistoryItem>>()
    private val reading = Mutex()

    /** What [filter] asks for, at least [wanted] of it if there is that much. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun read(filter: HistoryFilter, wanted: Int): Flow<HistoryPage> = parkPins.observeAll().distinctUntilChanged().transformLatest { pins ->
        val oldest = own.locs.observeOldest().first()?.time ?: now
        val found = mutableListOf<HistoryItem>()
        var day = 0L
        var page: HistoryPage
        do {
            val isRead = needs(day, filter, pins)
            val isNew = isRead && day !in days
            if (isRead) found += itemsOf(day)
            val cuts = (0..day).map { startOf(it).toEpochMilli() }.toSet()
            val entries = historyEntries(joined(found, cuts), pins, filter, rules)
            val isAll = startOf(day) <= oldest
            day++
            page = HistoryPage(entries, isDone = isAll || entries.size >= wanted, isAll)
            // What was found before is there at once as a whole, or a list of it would shrink and grow again.
            if (page.isDone || isNew) emit(page)
        } while (!page.isDone)
    }.distinctUntilChanged().flowOn(dispatcher)

    /** Whether [day] can hold something for the [filter]. That it does for a vehicle is known by its pins. */
    private fun needs(day: Long, filter: HistoryFilter, pins: List<ParkPin>): Boolean {
        val of = filter.of as? OfVehicle.One
        if (of == null || filter.also.isNotEmpty() || day in days) return true
        val from = startOf(day).minus(rules.minStop).toEpochMilli()
        val to = endOf(day).plus(rules.minStop).toEpochMilli()
        return pins.any { it.vehicle?.id == of.id && it.timeMillis in from..to }
    }

    private suspend fun itemsOf(day: Long): List<HistoryItem> = reading.withLock { days[day] ?: analyse(day).also { days[day] = it } }

    private suspend fun analyse(day: Long): List<HistoryItem> {
        val from = startOf(day).toEpochMilli()
        val to = endOf(day).toEpochMilli()
        // Stops are merged as for the pins, whatever the raw map shows.
        val tuning = tuningOf(settings).copy(mergeStationary = true)
        val context = currentCoroutineContext()
        var before = rules.lookback
        while (true) {
            val start = from - before.toMillis()
            val window = TimeWindow(start, if (day == 0L) null else to + rules.lookback.toMillis())
            val log = readTrackLog(own, window, tuning)
            if (log.locs.isEmpty()) return emptyList()
            val track = analyseTrack(log, tuning, checkCancelled = { context.ensureActive() })
            val trips = tripsOf(track.ridden(), rules, if (day == 0L) now else Instant.ofEpochMilli(checkNotNull(window.toMillis)))
            // One that had begun before what was read is to be read as a whole.
            val isCut = trips.any { it.endMillis in from until to && it.startMillis < start + rules.minStop.toMillis() }
            if (!isCut || before > LONGEST_TRIP) {
                return historyItems(trips, track.periods, track.points.map { it.point }, from, if (day == 0L) Long.MAX_VALUE else to)
            }
            before += DAY
        }
    }

    private fun endOf(day: Long): Instant = now - DAY.multipliedBy(day)

    private fun startOf(day: Long): Instant = endOf(day + 1)

    private companion object {
        /** How much is analysed at a time: little enough to show something soon, and much more than what is read double around it. */
        val DAY: Duration = Duration.ofDays(1)

        /** A longer one is shown from there on. */
        val LONGEST_TRIP: Duration = Duration.ofDays(2)
    }
}
