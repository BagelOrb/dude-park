package com.bagelorb.dudepark.app

import android.content.Context
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.SpotSource
import java.time.Duration
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which screens there are and how one gets from one to another. Screens are only registered here, never composed. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class RoutesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val navController = NavHostController(context).apply {
        navigatorProvider.addNavigator(ComposeNavigator())
        val container = (context as DudeParkApplication).container
        graph = createGraph(startDestination = Routes.HOME) {
            homeGraph(container, this@apply)
            settingsGraph(container, this@apply)
            rawDataGraph(container, this@apply)
        }
    }

    private val route get() = navController.currentDestination?.route

    @Test
    fun theAppStartsOnTheAnswerAndBackLeavesIt() {
        assertEquals("home", route)
        assertFalse(navController.popBackStack())
    }

    @Test
    fun everyScreenIsThere() {
        assertEquals(
            setOf(
                "home", "add-vehicle", "history", "spot/{source}", "settings", "tracking", "data", "about", "gps-check", "raw-map", "raw-timeline",
                "settings-parking", "settings-tracking", "settings-backup", "settings-map", "settings-advanced",
            ),
            navController.graph.map { it.route }.toSet(),
        )
    }

    @Test
    fun backGoesUpOneLevelAtATime() {
        navController.navigate(Routes.spot(SpotSource.Pin(3)))
        switchRawData(navController, Routes.RAW_MAP)

        navController.popBackStack()
        assertEquals("spot/{source}", route)
        navController.popBackStack()
        assertEquals("home", route)
    }

    @Test
    fun theViewsOfTheRawDataTakeEachOthersPlace() {
        navController.navigate(Routes.SETTINGS)
        switchRawData(navController, Routes.RAW_MAP)
        switchRawData(navController, Routes.RAW_TIMELINE)
        assertEquals("raw-timeline", route)
        switchRawData(navController, Routes.RAW_MAP)
        assertEquals("raw-map", route)
        switchRawData(navController, Routes.RAW_TIMELINE)

        navController.popBackStack()
        assertEquals("settings", route)
    }

    @Test
    fun aSpotSurvivesTheWayThroughItsRoute() {
        val sources = listOf(
            SpotSource.Pin(3), SpotSource.Mark(4), SpotSource.RideEnd(Transport.BICYCLE, 1_767_261_600_000, Place(-0.00001, -5.25)),
        )

        assertEquals(sources, sources.map { spotSourceOf(spotArgument(it)) })
        navController.navigate(Routes.spot(sources[2]))
        assertEquals(sources[2], spotSourceOf(checkNotNull(navController.currentBackStackEntry?.arguments?.getString("source"))))
    }

    @Test
    fun theRawDataReachBackToTheDayOfAnOldSpotAndKeepARangeThatHoldsIt() {
        val clock = TestClock()
        val now = clock.instant()
        val settings = testSettingsRepository(overrides = mapOf(SettingKeys.MAP_SHOW_RAW_DATA.name to false))

        settings.update(rawDataSettings(settings.settings.value, now.minus(Duration.ofHours(2)).toEpochMilli(), clock))
        assertEquals(TimeFilter.Last24Hours, timeFilterOf(settings.settings.value))
        assertTrue(settings.settings.value[SettingKeys.MAP_SHOW_RAW_DATA])

        settings.update(rawDataSettings(settings.settings.value, now.minus(Duration.ofDays(3)).toEpochMilli(), clock))
        val day = LocalDate.parse("2025-12-29")
        assertEquals(TimeFilter.Custom(day, day), timeFilterOf(settings.settings.value))
    }

    @Test
    fun rawDataThatAreOpenedAgainStartAnew() {
        switchRawData(navController, Routes.RAW_MAP)
        switchRawData(navController, Routes.RAW_TIMELINE)
        navController.popBackStack()

        switchRawData(navController, Routes.RAW_MAP)
        val opened = navController.currentBackStackEntry?.id
        switchRawData(navController, Routes.RAW_TIMELINE)
        switchRawData(navController, Routes.RAW_MAP)

        assertEquals(opened, navController.currentBackStackEntry?.id)
    }
}
