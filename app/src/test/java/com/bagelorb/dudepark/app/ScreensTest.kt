package com.bagelorb.dudepark.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.feature.account.SettingsPage
import com.bagelorb.dudepark.feature.map.parkings.OpenParking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screens without a map, in the app's own navigation: each can be reached by pressing, and leads back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class ScreensTest {
    private val container = (ApplicationProvider.getApplicationContext<Context>() as DudeParkApplication).container
    private lateinit var navController: NavHostController

    @Composable
    private fun App(start: String) {
        navController = rememberNavController()
        TestTheme {
            NavHost(navController, startDestination = start) {
                homeGraph(container, navController)
                settingsGraph(container, navController)
                rawDataGraph(container, navController)
            }
        }
    }

    private fun host(start: String = Routes.SETTINGS) = ComposeHost { App(start) }

    private fun ComposeHost.texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun ComposeHost.press(label: String) {
        val node = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        generateSequence(node) { it.parent }.first { SemanticsActions.OnClick in it.config }.config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }

    @Test
    fun everyEntryOfTheSettingsMenuOpensItsScreenAndLeadsBack() {
        val host = host()
        host.shoot("settings")
        val entries = mapOf(
            "Detection settings" to Routes.settingsPage(SettingsPage.PARKING), "Tracking" to Routes.TRACKING,
            "Data & storage" to Routes.DATA, "Advanced" to Routes.settingsPage(SettingsPage.ADVANCED), "About" to Routes.ABOUT,
        )
        entries.forEach { (label, route) ->
            host.press(label)
            assertEquals(route, navController.currentDestination?.route)
            host.shoot(route)
            host.press("Back")
            assertEquals(Routes.SETTINGS, navController.currentDestination?.route)
        }
    }

    @Test
    fun theWaysToTheRawDataShowInDeveloperModeOnly() {
        val host = host(Routes.settingsPage(SettingsPage.ADVANCED))
        assertFalse("GPS check" in host.texts())

        container.settingsRepository.set(SettingKeys.DEVELOPER_MODE, true)
        host.idle()
        host.shoot("advanced-developer")

        assertTrue(host.texts().containsAll(listOf("Raw data", "GPS check")))
        host.press("Battery use")
        host.idleUntil { "Last 24 hours" in host.texts() } // counted in the database
        host.shoot("battery")
        assertTrue(host.texts().containsAll(listOf("Last 24 hours", "4500 mAh")))
        navController.popBackStack()
        host.idle()
        host.press("Raw map display")
        assertEquals(Routes.settingsPage(SettingsPage.MAP), navController.currentDestination?.route)
    }

    @Test
    fun aNotificationAboutAParkingLeadsBackToHomeFromAnyScreen() {
        val toOpen = mutableStateOf<OpenParking?>(null)
        val host = ComposeHost {
            navController = rememberNavController()
            NavHost(navController, startDestination = Routes.HOME) {
                composable(Routes.HOME) {} // the real one has a map
                settingsGraph(container, navController)
            }
            GoesHomeFor(toOpen.value, navController)
        }
        navController.navigate(Routes.SETTINGS)
        navController.navigate(Routes.ABOUT)
        host.idle()
        assertEquals(Routes.ABOUT, navController.currentDestination?.route)

        toOpen.value = OpenParking(1, changesLocation = true)
        host.idle()

        assertEquals(Routes.HOME, navController.currentDestination?.route)
    }

    @Test
    fun aNotificationAboutTrackingOpensItsScreenFromAnyOtherAndLeadsBackToHome() {
        val isAsked = mutableStateOf(false)
        val host = ComposeHost {
            navController = rememberNavController()
            NavHost(navController, startDestination = Routes.HOME) {
                composable(Routes.HOME) {} // the real one has a map
                settingsGraph(container, navController)
            }
            GoesToTrackingWhen(isAsked.value, navController, onOpened = { isAsked.value = false })
        }
        navController.navigate(Routes.SETTINGS)
        navController.navigate(Routes.ABOUT)
        host.idle()

        repeat(2) {
            isAsked.value = true
            host.idle()

            assertEquals(Routes.TRACKING, navController.currentDestination?.route)
            assertFalse(isAsked.value)
        }
        navController.popBackStack()
        assertEquals(Routes.HOME, navController.currentDestination?.route)
    }

    @Test
    fun theTimelineIsOneOfTheTwoViewsOfTheRawData() {
        val host = host(Routes.RAW_TIMELINE)
        host.shoot("raw-timeline")

        assertTrue(host.texts().containsAll(listOf("Raw data", "Map", "Timeline")))
    }
}
