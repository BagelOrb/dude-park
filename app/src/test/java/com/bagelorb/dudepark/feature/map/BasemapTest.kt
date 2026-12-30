package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.feature.map.Basemap.Shown
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class BasemapTest {
    private val settings = testSettingsRepository().apply {
        set(SettingKeys.MAP_STREETS_PATIENCE_SECONDS.name, 4)
        set(SettingKeys.MAP_STREETS_BRIEF_PATIENCE_SECONDS.name, 1)
        set(SettingKeys.MAP_STREETS_RETRY_SECONDS.name, 30)
    }
    private val networkChanges = MutableSharedFlow<Unit>()

    /** What the server answers, and when it was asked. */
    private var answer: String? = null
    private var isHanging = false
    private var isOnline = true
    private val askedAt = mutableListOf<Long>()

    private var server: BasemapServer? = null

    private fun TestScope.bring(map: Basemap) = launch {
        val asked = server ?: BasemapServer(networkChanges, settings, { isOnline }) {
            askedAt += currentTime
            if (isHanging) awaitCancellation()
            answer
        }.also { server = it }
        bringStreets(map, asked)
    }

    /** [onLoad] is what the first load does; a style can be read when it is [STYLE]. */
    private class FakeBasemap(private val onLoad: suspend FakeBasemap.() -> Unit) : Basemap {
        val history = mutableListOf<Shown>()
        override val shown get() = history.lastOrNull()

        override suspend fun load() = onLoad()

        override fun showEmpty() {
            history += Shown.EMPTY
        }

        override fun show(style: String): Boolean = (style == STYLE).also { if (it) history += Shown.STREETS }
    }

    @Test
    fun streetsThatLoadAreAllThereIs() = runTest {
        val map = FakeBasemap { history += Shown.STREETS }

        bring(map).join()

        assertEquals(listOf(Shown.STREETS), map.history)
        assertEquals(emptyList<Long>(), askedAt)
    }

    @Test
    fun whenTheStreetsFailTheMapIsEmptyAtOnce() = runTest {
        val map = FakeBasemap {}

        val job = bring(map)
        runCurrent()

        assertEquals(listOf(Shown.EMPTY), map.history)
        job.cancel()
    }

    @Test
    fun aServerThatDoesNotAnswerLeavesTheMapBlankNoLongerThanThePatience() = runTest {
        val map = FakeBasemap { awaitCancellation() }

        val job = bring(map)
        advanceTimeBy(4_000)
        assertEquals(null, map.shown)
        runCurrent()

        assertEquals(Shown.EMPTY, map.shown)
        job.cancel()
    }

    @Test
    fun withoutANetworkOnlyTheStreetsThePhoneKeptAreWaitedFor() = runTest {
        isOnline = false
        val map = FakeBasemap { awaitCancellation() }

        val job = bring(map)
        advanceTimeBy(1_000)
        assertEquals(null, map.shown)
        runCurrent()

        assertEquals(Shown.EMPTY, map.shown)
        job.cancel()

        isOnline = true
        val next = FakeBasemap { awaitCancellation() }
        val again = bring(next)
        advanceTimeBy(4_000)
        assertEquals("that says nothing about the server", null, next.shown)
        again.cancel()
    }

    @Test
    fun afterAServerThatDidNotAnswerTheNextMapsWaitBrieflyUntilStreetsHaveComeAgain() = runTest {
        val first = bring(FakeBasemap { awaitCancellation() })
        advanceTimeBy(4_001)
        first.cancel()

        val next = FakeBasemap { awaitCancellation() }
        val job = bring(next)
        advanceTimeBy(1_001)
        assertEquals(Shown.EMPTY, next.shown)

        answer = STYLE
        networkChanges.emit(Unit)
        job.join()
        val last = FakeBasemap { awaitCancellation() }
        val again = bring(last)
        advanceTimeBy(4_000)
        assertEquals(null, last.shown)
        again.cancel()
    }

    @Test
    fun anotherNetworkEndsAnAttemptThatHangs() = runTest {
        val map = FakeBasemap {}
        isHanging = true
        val job = bring(map)
        advanceTimeBy(5_000)

        isHanging = false
        answer = STYLE
        networkChanges.emit(Unit)
        runCurrent()

        assertEquals(Shown.STREETS, map.shown)
        assertEquals(listOf(0L, 5_000L), askedAt)
        job.cancel()
    }

    @Test
    fun theStreetsComeWithTheNetwork() = runTest {
        val map = FakeBasemap {}
        val job = bring(map)
        advanceTimeBy(10_000)

        answer = STYLE
        networkChanges.emit(Unit)
        runCurrent()

        assertEquals(listOf(Shown.EMPTY, Shown.STREETS), map.history)
        assertEquals(true, job.isCompleted)
    }

    @Test
    fun aServerThatIsDownIsAskedOncePerInterval() = runTest {
        val map = FakeBasemap {}

        val job = bring(map)
        advanceTimeBy(90_001)

        assertEquals(listOf(0L, 30_000L, 60_000L, 90_000L), askedAt)
        assertEquals("nothing was drawn anew meanwhile", listOf(Shown.EMPTY), map.history)
        job.cancel()
    }

    @Test
    fun anAnswerThatIsNoStyleLeavesTheMapEmptyUntilTheNextAttempt() = runTest {
        val map = FakeBasemap {}
        answer = "<html>Log in to this Wi-Fi</html>"

        val job = bring(map)
        runCurrent()
        assertEquals(Shown.EMPTY, map.shown)
        assertEquals(listOf(0L), askedAt)
        answer = STYLE
        advanceTimeBy(30_001)

        assertEquals(Shown.STREETS, map.shown)
        assertEquals(true, job.isCompleted)
    }

    @Test
    fun aMapThatIsEmptyIsNotLoadedAgainButAsksTheServerAtOnce() = runTest {
        val map = FakeBasemap { error("would take away what is drawn") }
        map.showEmpty()
        answer = STYLE

        bring(map).join()

        assertEquals(listOf(Shown.EMPTY, Shown.STREETS), map.history)
        assertEquals(listOf(0L), askedAt)
    }

    @Test
    fun aMapThatHasItsStreetsKeepsThem() = runTest {
        val map = FakeBasemap { error("would take away what is drawn") }
        map.show(STYLE)

        bring(map).join()

        assertEquals(listOf(Shown.STREETS), map.history)
        assertEquals(emptyList<Long>(), askedAt)
    }

    private companion object {
        const val STYLE = "streets"
    }
}
