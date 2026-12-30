package com.bagelorb.dudepark.app

import android.content.Context
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.feature.account.SettingsPage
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
                "home", "add-vehicle", "history", "history/{vehicle}", "spot/{source}", "settings", "tracking", "data", "about", "gps-check", "battery", "raw-map", "raw-timeline",
                "settings-parking", "settings-tracking", "settings-backup", "settings-map", "settings-advanced",
            ),
            navController.graph.map { it.route }.toSet(),
        )
    }

    @Test
    fun backGoesUpOneLevelAtATime() {
        navController.navigate(Routes.parking(ParkingSource.Pin(3)))
        navController.navigate(Routes.settingsPage(SettingsPage.PARKING))

        navController.popBackStack()
        assertEquals("spot/{source}", route)
        navController.popBackStack()
        assertEquals("home", route)
    }

    @Test
    fun theHistoryIsOfOneVehicleOrOfAll() {
        fun vehicleAfter(id: Long?): String? {
            navController.navigate(Routes.history(id))
            return navController.currentBackStackEntry?.arguments?.getString("vehicle")
        }

        assertEquals("7", vehicleAfter(7))
        assertEquals("history/{vehicle}", route)
        assertEquals(null, vehicleAfter(null))
        assertEquals("history", route)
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
    fun aParkingSurvivesTheWayThroughItsRoute() {
        val sources = listOf(
            ParkingSource.Pin(3), ParkingSource.Mark(4), ParkingSource.RideEnd(Transport.BICYCLE, 1_767_261_600_000, Place(-0.00001, -5.25)),
            ParkingSource.RideEnd(Transport.VEHICLE, 5, Place(52.0, 5.0, 12.3f)),
        )

        assertEquals(sources, sources.map { parkingSourceOf(parkingArgument(it)) })
        navController.navigate(Routes.parking(sources[2]))
        assertEquals(sources[2], parkingSourceOf(checkNotNull(navController.currentBackStackEntry?.arguments?.getString("source"))))
    }

    @Test
    fun theRawDataOpenedFromSettingsAreDrawnAndBackReturnsThere() {
        val container = (context as DudeParkApplication).container
        container.settingsRepository.set(SettingKeys.MAP_SHOW_RAW_DATA, false)
        navController.navigate(Routes.SETTINGS)
        navController.navigate(Routes.settingsPage(SettingsPage.ADVANCED))

        openRawData(container, navController)

        assertEquals("raw-map", route)
        assertTrue(container.settingsRepository.settings.value[SettingKeys.MAP_SHOW_RAW_DATA])
        navController.popBackStack()
        assertEquals("settings-advanced", route)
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
