package com.bagelorb.dudepark.app

import android.content.Context
import com.bagelorb.dudepark.R
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppTabsTest {
    @Test
    fun theBarHasStatusMapTimelineAndAccountInThatOrder() {
        assertEquals(listOf(AppTab.Status, AppTab.Map, AppTab.Timeline, AppTab.Account), AppTab.entries)
    }

    @Test
    fun theTimelineTabHasItsOwnGraphAndIcon() {
        assertEquals("timeline-graph", AppTab.Timeline.graphRoute)
        assertEquals("timeline", AppTab.Timeline.startRoute)
        assertEquals(R.drawable.ic_tab_timeline, AppTab.Timeline.icon)
    }

    @Test
    fun theTimelineRouteSelectsTheTimelineTab() {
        assertEquals(AppTab.Timeline, tabForRoute("timeline"))
    }

    /** A controller on a graph with the four tabs' graphs, each with its start route, switched with the function the bar uses. */
    private fun controller(): NavHostController {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return NavHostController(context).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
            graph = createGraph(startDestination = AppTab.START.graphRoute) {
                AppTab.entries.forEach { tab ->
                    navigation(startDestination = tab.startRoute, route = tab.graphRoute) { composable(tab.startRoute) {} }
                }
            }
        }
    }

    @Test
    fun eachTabNavigatesToItsStartRoute() {
        val navController = controller()

        AppTab.entries.forEach { tab ->
            onTabClicked(navController, tab, alreadySelected = tabForRoute(navController.currentDestination?.route) == tab)

            assertEquals(tab, tabForRoute(navController.currentDestination?.route))
        }
    }

    @Test
    fun backFromTimelineReturnsToStatusAndBackFromStatusLeavesTheApp() {
        val navController = controller()
        onTabClicked(navController, AppTab.Timeline, alreadySelected = false)

        assertEquals(true, navController.popBackStack())
        assertEquals(AppTab.Status, tabForRoute(navController.currentDestination?.route))
        assertFalse(navController.popBackStack())
    }

    @Test
    fun backFromTimelineAfterVisitingTheMapStillReturnsToStatus() {
        val navController = controller()
        onTabClicked(navController, AppTab.Map, alreadySelected = false)
        onTabClicked(navController, AppTab.Timeline, alreadySelected = false)

        navController.popBackStack()

        assertEquals(AppTab.Status, tabForRoute(navController.currentDestination?.route))
    }

    @Test
    fun theAppStartsOnStatus() {
        assertEquals(AppTab.Status, AppTab.START)
    }

    @Test
    fun eachTabIsSelectedOnItsOwnDestination() {
        assertEquals(AppTab.Status, tabForRoute("status"))
        assertEquals(AppTab.Map, tabForRoute("map"))
        assertEquals(AppTab.Account, tabForRoute("account-menu"))
    }

    @Test
    fun theGpsCheckBelongsToTheStatusTab() {
        assertEquals(AppTab.Status, tabForRoute("gps-check"))
    }

    @Test
    fun theAboutScreenBelongsToTheAccountTab() {
        assertEquals(AppTab.Account, tabForRoute("about"))
    }

    @Test
    fun theSettingsScreenBelongsToTheAccountTab() {
        assertEquals(AppTab.Account, tabForRoute("settings"))
    }

    @Test
    fun theDataScreenBelongsToTheAccountTab() {
        assertEquals(AppTab.Account, tabForRoute("data"))
    }

    @Test
    fun theMapAndTheTimelineShowTheDataOfAnOpenedExport() {
        assertEquals(listOf(AppTab.Map, AppTab.Timeline), AppTab.entries.filter { it.showsImportedData })
    }

    @Test
    fun unknownOrMissingRoutesSelectNoTab() {
        assertNull(tabForRoute(null))
        assertNull(tabForRoute("nowhere"))
    }

    @Test
    fun everyTabHasItsOwnGraphRoute() {
        assertEquals(AppTab.entries.size, AppTab.entries.map { it.graphRoute }.toSet().size)
    }
}
