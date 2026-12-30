package com.bagelorb.dudepark.core.track

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.datasource.Current
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.ViewedData
import com.bagelorb.dudepark.core.export.ExportRange
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.export.ExportWriter
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeImportStore
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import com.bagelorb.dudepark.core.testing.testTrackAnalysis
import com.bagelorb.dudepark.core.testing.testViewedData
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class TrackAnalysisTest {
    private val clock = Clock.fixed(Instant.parse("2026-01-10T12:00:00Z"), ZoneOffset.UTC)
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val marks = FakeParkingMarkRepository()
    private val corrections = FakeClassCorrectionRepository()
    private val settings = testSettingsRepository(overrides = TimeFilter.All.toSettingValues())
    private val data = testViewedData(locs, estimates, settings, marks, corrections)

    /** The logs and tunings of the runs, in order. */
    private val runs = CopyOnWriteArrayList<Pair<TrackLog, Tuning>>()

    private fun analysis(source: ViewedData = data, at: Clock = clock) = testTrackAnalysis(source, at) { log, tuning, previous, blocks, check ->
        runs += log to tuning
        analyseTrack(log, tuning, previous, blocks, check)
    }

    private val today = Instant.parse("2026-01-10T10:00:00Z")
    private val lastWeek = Instant.parse("2026-01-05T10:00:00Z")

    private suspend fun saveLocs(vararg times: Instant) = times.forEach { locs.save(aLoc(time = it)) }

    private val TrackView.times get() = track.log.locs.map { it.time }

    @Test
    fun aViewHoldsTheTrackOfTheTimeRangeWithItsMarks() = runTest {
        saveLocs(lastWeek, today, today.plusSeconds(60))
        marks.addMark(ParkingMark(1, today.toEpochMilli(), 52.0, 5.0, null, 0))
        settings.update(TimeFilter.Today.toSettingValues())

        val view = analysis().view.first { it != null }!!

        assertEquals(listOf(today, today.plusSeconds(60)), view.times)
        assertEquals(TimeFilter.Today, view.track.log.time)
        assertEquals(1, view.parkingMarks.size)
        assertEquals(false, view.logIsEmpty)
    }

    @Test
    fun anEmptyLogIsToldApartFromARangeWithoutLocs() = runTest {
        assertEquals(true, analysis().view.first { it != null }!!.logIsEmpty)

        saveLocs(lastWeek)
        settings.update(TimeFilter.Today.toSettingValues())
        val view = analysis().view.first { it != null }!!

        assertEquals(emptyList<Instant>(), view.times)
        assertEquals(false, view.logIsEmpty)
    }

    @Test
    fun theLogReachesTheDetectionSortedByTime() = runTest {
        val unsorted = object : ViewedData by data {
            override val locs = object : LocRepository by this@TrackAnalysisTest.locs {
                override fun observeBetween(window: TimeWindow) = this@TrackAnalysisTest.locs.observeBetween(window).map { it.reversed() }
            }
            override val estimates = object : ActivityEstimateRepository by this@TrackAnalysisTest.estimates {
                override fun observeBetween(window: TimeWindow, maxAge: Duration) =
                    this@TrackAnalysisTest.estimates.observeBetween(window, maxAge).map { it.reversed() }
            }
        }
        val times = (0..19L).map { today.plusSeconds(60 * it) }
        times.forEach {
            saveLocs(it)
            estimates.save(ActivityEstimate(it, mapOf(ActivityType.STILL to 90)))
        }

        val view = analysis(unsorted).view.first { it != null }!!

        assertEquals(times, view.times)
        val stop = view.track.points.single()
        assertEquals(ActivityClass.STILL, stop.activityClass)
        assertEquals(times.first(), stop.estimate?.time)
    }

    @Test
    fun aMarkOrLayerChangeKeepsTheTrack() = runTest {
        saveLocs(today, today.plusSeconds(60))
        analysis().view.test {
            val first = awaitView()

            settings.set(SettingKeys.MAP_SHOW_PARKING, false)
            val hidden = awaitView()
            marks.add(today.toEpochMilli(), LatLon(52.0, 5.0), null)
            val marked = awaitView()

            assertSame(first.track, hidden.track)
            assertSame(first.track, marked.track)
            assertEquals(1, marked.parkingMarks.size)
            assertEquals(1, runs.size)
        }
    }

    @Test
    fun aWriteThatLeavesTheWindowsDataUnchangedRunsNothing() = runTest {
        saveLocs(today)
        settings.update(TimeFilter.Today.toSettingValues())
        analysis().view.test {
            awaitView()

            saveLocs(lastWeek) // outside the window

            expectNoEvents()
            assertEquals(1, runs.size)
        }
    }

    @Test
    fun aNewLocOrDetectionSettingRunsAgain() = runTest {
        saveLocs(today)
        analysis().view.test {
            val first = awaitView()

            saveLocs(today.plusSeconds(60))
            val second = awaitView()
            settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
            val third = awaitView()

            assertNotSame(first.track, second.track)
            assertNotSame(second.track, third.track)
            assertEquals(false, third.track.tuning.mergeStationary)
            assertEquals(3, runs.size)
        }
    }

    @Test
    fun aChangeOfAClassificationSettingClassifiesTheSameDetectedTrackAgain() = runTest {
        saveLocs(today)
        analysis().view.test {
            val first = awaitView()

            settings.set(SettingKeys.ESTIMATE_WEIGHT_PERCENT, 0)
            val second = awaitView()

            assertEquals(0.0, second.track.tuning.classification.estimateWeight, 0.0)
            assertSame(first.track.points.single().point, second.track.points.single().point)
        }
    }

    @Test
    fun timeSettingsAndLogAreNeverMispaired() = runTest {
        saveLocs(lastWeek, today)
        val seen = mutableListOf<TrackView>()
        val job = analysis().view.onEach { view -> view?.let(seen::add) }.launchIn(CoroutineScope(Dispatchers.Unconfined))

        val asked = mutableSetOf(timeFilterOf(settings.settings.value) to tuningOf(settings.settings.value))
        // Each update changes the time range and the detection at once, the pair most likely to come apart.
        fun change(time: TimeFilter, detection: Pair<String, Any>) {
            settings.update(time.toSettingValues() + detection)
            asked += timeFilterOf(settings.settings.value) to tuningOf(settings.settings.value)
        }

        change(TimeFilter.Today, SettingKeys.MAP_MERGE_STATIONARY.name to false)
        change(TimeFilter.All, SettingKeys.ESTIMATE_MAX_AGE_MINUTES.name to 7)
        saveLocs(today.plusSeconds(60))
        change(TimeFilter.Today, SettingKeys.MAP_MERGE_STATIONARY.name to true)

        job.cancel()
        assertTrue(seen.size >= 4)
        seen.forEach { view ->
            assertEquals(tuningOf(view.settings), view.track.tuning)
            assertEquals(timeFilterOf(view.settings), view.track.log.time)
            assertTrue(view.times.all { view.track.log.time == TimeFilter.All || it >= today })
        }
        assertEquals(listOf(today, today.plusSeconds(60)), seen.last().times)
        // No run for a pair no settings ever asked for, such as the old range with the new detection.
        assertEquals(emptyList<Pair<TrackLog, Tuning>>(), runs.filterNot { (log, tuning) -> (log.time to tuning) in asked })
    }

    /** A detection that, on its first run, waits at its first check until [release] is counted down. */
    private inner class HeldUp {
        val running = CountDownLatch(1)
        val release = CountDownLatch(1)

        /** How each run ended: "done" or "cancelled". */
        val endings = CopyOnWriteArrayList<String>()

        val analyse: Analyse = { log, tuning, previous, blocks, check ->
            runs += log to tuning
            val first = runs.size == 1
            try {
                analyseTrack(log, tuning, previous, blocks) {
                    if (first && running.count > 0) {
                        running.countDown()
                        release.await(5, TimeUnit.SECONDS)
                    }
                    check()
                }.also { endings += "done" }
            } catch (e: CancellationException) {
                endings += "cancelled"
                throw e
            }
        }
    }

    private fun heldUpAnalysis(heldUp: HeldUp) =
        testTrackAnalysis(data, clock, CoroutineScope(SupervisorJob() + Dispatchers.Default), analyse = heldUp.analyse)

    @Test
    fun anOvertakenRunIsCancelledAndItsTrackNeverShown() = runTest {
        saveLocs(today, today.plusSeconds(60))
        val heldUp = HeldUp()
        heldUpAnalysis(heldUp).view.test {
            assertNull(awaitItem())
            assertTrue(heldUp.running.await(5, TimeUnit.SECONDS))

            settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
            Thread.sleep(SETTLE_MILLIS)
            heldUp.release.countDown()

            assertEquals(false, awaitItem()!!.track.tuning.mergeStationary)
            assertEquals(listOf("cancelled", "done"), heldUp.endings.toList())
            expectNoEvents()
        }
    }

    @Test
    fun aRunFinishesWhileLocsComeInAndTheNextTakesThemAllAtOnce() = runTest {
        saveLocs(today, today.plusSeconds(60))
        val heldUp = HeldUp()
        val firstIsSeen = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val analysis = testTrackAnalysis(data, clock, scope) { log, tuning, previous, blocks, check ->
            // The view holds only the newest track: without this wait, that of the second run could replace the first unseen.
            if (runs.isNotEmpty()) firstIsSeen.await(5, TimeUnit.SECONDS)
            heldUp.analyse(log, tuning, previous, blocks, check)
        }
        analysis.view.test {
            assertNull(awaitItem())
            assertTrue(heldUp.running.await(5, TimeUnit.SECONDS))

            saveLocs(today.plusSeconds(120))
            Thread.sleep(SETTLE_MILLIS)
            saveLocs(today.plusSeconds(180))
            Thread.sleep(SETTLE_MILLIS)
            heldUp.release.countDown()

            assertEquals(2, awaitItem()!!.times.size)
            firstIsSeen.countDown()
            assertEquals(4, awaitItem()!!.times.size)
            assertEquals(listOf("done", "done"), heldUp.endings.toList())
        }
    }

    @Test
    fun aNewTimeRangeCancelsARun() = runTest {
        saveLocs(lastWeek, today)
        val heldUp = HeldUp()
        heldUpAnalysis(heldUp).view.test {
            assertNull(awaitItem())
            assertTrue(heldUp.running.await(5, TimeUnit.SECONDS))

            settings.update(TimeFilter.Today.toSettingValues())
            Thread.sleep(SETTLE_MILLIS)
            heldUp.release.countDown()

            assertEquals(listOf(today), awaitItem()!!.times)
            assertEquals("cancelled", heldUp.endings.first())
        }
    }

    @Test
    fun aMarkAddedDuringARunDoesNotRestartIt() = runTest {
        saveLocs(today, today.plusSeconds(60))
        val heldUp = HeldUp()
        heldUpAnalysis(heldUp).view.test {
            assertNull(awaitItem())
            assertTrue(heldUp.running.await(5, TimeUnit.SECONDS))

            marks.add(today.toEpochMilli(), LatLon(52.0, 5.0), null)
            Thread.sleep(SETTLE_MILLIS)
            heldUp.release.countDown()

            var view = awaitItem()!!
            while (view.parkingMarks.isEmpty()) view = awaitItem()!!
            assertEquals(listOf("done"), heldUp.endings.toList())
        }
    }

    @Test
    fun whileARunGoesTheOldViewStaysAndNewSettingsAreNotPairedWithItsTrack() = runTest {
        saveLocs(lastWeek, today)
        val running = CountDownLatch(1)
        val release = CountDownLatch(1)
        val analysis = testTrackAnalysis(data, clock, CoroutineScope(SupervisorJob() + Dispatchers.Default)) { log, tuning, previous, blocks, check ->
            if (log.time == TimeFilter.Today) {
                running.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
            analyseTrack(log, tuning, previous, blocks, check)
        }
        analysis.view.test {
            var old = awaitItem()
            while (old == null) old = awaitItem()

            settings.update(TimeFilter.Today.toSettingValues())
            assertTrue(running.await(5, TimeUnit.SECONDS))
            settings.set(SettingKeys.MAP_SHOW_PARKING, false)
            Thread.sleep(SETTLE_MILLIS)

            expectNoEvents()
            release.countDown()
            val next = awaitItem()!!
            assertEquals(TimeFilter.Today, next.track.log.time)
            assertEquals(listOf(today), next.times)
            assertEquals(false, next.settings[SettingKeys.MAP_SHOW_PARKING])
        }
    }

    @Test
    fun twoCollectorsCauseOneRun() = runTest {
        saveLocs(today)
        val analysis = analysis()

        analysis.view.test {
            val first = awaitView()
            analysis.view.test {
                assertSame(first.track, awaitView().track)
            }
        }

        assertEquals(1, runs.size)
    }

    @Test
    fun itForgetsEverythingAfterTheLastCollectorHasLeft() = runTest {
        saveLocs(today)
        val analysis = analysis()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val one = analysis.view.onEach {}.launchIn(scope)
        val two = analysis.view.onEach {}.launchIn(scope)

        one.cancel()
        assertTrue(analysis.view.value != null)
        two.cancel()
        assertNull(analysis.view.value)

        saveLocs(today.plusSeconds(60))
        assertEquals(1, runs.size) // nobody watches, nothing runs
        assertEquals(2, analysis.view.first { it != null }!!.times.size)
        assertEquals(2, runs.size)
    }

    @Test
    fun theWindowIsTakenAgainWhenTheFirstCollectorReturns() = runTest {
        var now = Instant.parse("2026-01-10T12:00:00Z")
        val moving = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId) = this
            override fun instant() = now
        }
        saveLocs(today)
        settings.update(TimeFilter.Today.toSettingValues())
        val analysis = analysis(at = moving)
        assertEquals(listOf(today), analysis.view.first { it != null }!!.times)

        now = Instant.parse("2026-01-11T12:00:00Z")

        assertEquals(emptyList<Instant>(), analysis.view.first { it != null }!!.times)
    }

    /** Every view pairs a log with its own settings: mine shows *Today*, an export its whole range with the sender's settings. */
    private fun assertPaired(views: List<TrackView>) {
        val wrong = views.filterNot { view ->
            val mine = view.track.log.source == null
            view.track.log.time == (if (mine) TimeFilter.Today else TimeFilter.All) && view.times.all { it == if (mine) today else lastWeek }
        }
        assertEquals("of ${views.size} views", emptyList<String>(), wrong.map { "${it.track.log.source} ${it.track.log.time} ${it.times}" })
    }

    @Test
    fun itFollowsOpeningAndClosingAnExport() = runTest {
        val documents = FakeSettingsDocuments()
        val mine = testSettingsRepository(documents = documents, overrides = TimeFilter.Today.toSettingValues())
        saveLocs(today)
        val source = dataSource(documents, mine)
        documents.files["content://x/a.json"] = exportText(aLoc(latitude = 10.0, time = lastWeek))
        val seen = mutableListOf<TrackView>()
        val job = analysis(source).view.onEach { view -> view?.let(seen::add) }.launchIn(CoroutineScope(Dispatchers.Unconfined))
        assertNull(seen.last().track.log.source)

        source.open("content://x/a.json")

        assertEquals(listOf(lastWeek), seen.last().times)
        val firstImport = seen.last().track.log.source

        source.open("content://x/a.json") // the same file again is another log
        assertNotSame(firstImport, seen.last().track.log.source)

        source.close()
        job.cancel()

        assertEquals(listOf(today), seen.last().times)
        assertNull(seen.last().track.log.source)
        assertPaired(seen)
    }

    @Test
    fun openingAndClosingExportsOnRealThreadsNeverMispairsLogAndSettings() = runBlocking {
        val documents = FakeSettingsDocuments()
        val mine = testSettingsRepository(documents = documents, overrides = TimeFilter.Today.toSettingValues())
        saveLocs(today)
        documents.files["content://x/a.json"] = exportText(aLoc(latitude = 10.0, time = lastWeek))
        val source = DataSource(
            OwnData(locs, estimates, marks, mine, FakeClassCorrectionRepository()), FakeImportStore(), ExportReader(testSettingsSpec) {}, documents,
            displayName = { it }, log = {}, scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val analysis = testTrackAnalysis(source, clock, scope)
        val seen = CopyOnWriteArrayList<TrackView>()
        analysis.view.onEach { view -> view?.let(seen::add) }.launchIn(scope)

        withTimeout(60_000) {
            repeat(ROUNDS) {
                source.open("content://x/a.json")
                analysis.view.first { it?.track?.log?.source != null }
                source.close()
                analysis.view.first { it != null && it.track.log.source == null }
            }
        }
        scope.cancel()

        assertPaired(seen)
    }

    @Test
    fun rowsOfTheNextLogAreNotShownUnderThePreviousKey() = runTest {
        // As DataSource does: the key changes first, then the repositories' flows follow it.
        val current = MutableStateFlow(Current(null, settings.settings.value))
        val other = FakeLocRepository().also { it.save(aLoc(time = lastWeek)) }
        val switching = object : ViewedData by data {
            override val current: StateFlow<Current> = current
            override val locs = object : LocRepository by this@TrackAnalysisTest.locs {
                @OptIn(ExperimentalCoroutinesApi::class)
                override fun observeBetween(window: TimeWindow) = current
                    .flatMapLatest { if (it.logKey == null) this@TrackAnalysisTest.locs.observeBetween(window) else other.observeBetween(window) }
            }
        }
        saveLocs(today)
        val seen = mutableListOf<TrackView>()
        val job = analysis(switching).view.onEach { view -> view?.let(seen::add) }.launchIn(CoroutineScope(Dispatchers.Unconfined))

        current.value = current.value.copy(logKey = "export")
        current.value = current.value.copy(logKey = null)
        job.cancel()

        seen.forEach { assertEquals(if (it.track.log.source == null) listOf(today) else listOf(lastWeek), it.times) }
        assertEquals(listOf(today), seen.last().times)
    }

    private fun TestScope.dataSource(documents: FakeSettingsDocuments, mine: com.bagelorb.dudepark.core.settings.SettingsRepository) = DataSource(
        OwnData(locs, estimates, marks, mine, FakeClassCorrectionRepository()), FakeImportStore(), ExportReader(testSettingsSpec) {}, documents,
        displayName = { it }, log = {}, scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        dispatcher = UnconfinedTestDispatcher(testScheduler),
    )

    private suspend fun exportText(vararg theirs: com.bagelorb.dudepark.core.model.Loc): String {
        val log = FakeLocRepository().also { repo -> theirs.forEach { repo.save(it) } }
        return StringBuilder().also {
            ExportWriter(log, FakeActivityEstimateRepository(), FakeParkingMarkRepository(), FakeClassCorrectionRepository())
                .write(it, anExportHeader(range = ExportRange(null, null, "all")), Settings.defaults(testSettingsSpec), Duration.ZERO)
        }.toString()
    }

    private suspend fun ReceiveTurbine<TrackView?>.awaitView(): TrackView {
        while (true) awaitItem()?.let { return it }
    }

    @Test
    fun trackDataIsBuiltOncePerTrack() = runTest {
        saveLocs(today)
        val built = mutableListOf<AnalysedTrack>()
        val views = analysis().view.filterNotNull().withTrackData { built.add(it).let { built.size } }

        views.test {
            assertEquals(1, awaitItem().second)
            marks.add(today.toEpochMilli(), LatLon(52.0, 5.0), null)
            val marked = awaitItem()
            assertEquals(1, marked.second)
            assertEquals(1, marked.first.parkingMarks.size)
            saveLocs(today.plusSeconds(60))
            assertEquals(2, awaitItem().second)
        }
        assertEquals(2, built.size)
    }

    @Test
    fun anOvertakenBuildIsCancelledAndDataGoesOnlyWithItsOwnTrack() = runTest {
        saveLocs(today)
        val analysis = analysis()
        val first = analysis.view.first { it != null }!!
        saveLocs(today.plusSeconds(60))
        val second = analysis.view.first { it != null }!!
        val views = kotlinx.coroutines.flow.MutableStateFlow(first)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val cancelled = mutableListOf<AnalysedTrack>()
        val built = views.withTrackData { track ->
            try {
                if (track === first.track) gate.await()
                track
            } finally {
                if (!gate.isCompleted && track === first.track) cancelled += track
            }
        }
        val seen = mutableListOf<Pair<TrackView, AnalysedTrack>>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { built.collect { seen += it } }

        views.value = second
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        job.cancel()

        assertEquals(listOf(first.track), cancelled)
        assertEquals(listOf(second.track), seen.map { it.second })
        seen.forEach { assertSame(it.first.track, it.second) }
    }

    @Test
    fun aCorrectionShowsWithoutDetectingAgain() = runTest {
        saveLocs(today, today.plusSeconds(60))
        val analysis = analysis()
        val views = mutableListOf<TrackView>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { analysis.view.filterNotNull().collect { views += it } }
        val period = views.last().track.periods.single()

        corrections.add(period.startMillis, period.endMillis, ActivityClass.VEHICLE)

        assertEquals(listOf(period.copy(activityClass = ActivityClass.VEHICLE)), views.last().track.periods)
        assertSame(views.first().track.points.first().point, views.last().track.points.first().point)
    }
    private companion object {
        /** Long enough for a change to reach the running flow on the other threads. */
        const val SETTLE_MILLIS = 200L
        const val ROUNDS = 300
    }
}
