package com.bagelorb.dudepark.app

import android.content.Context
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The graph of each tab holds that tab's screens. Screens are only registered here, never composed. */
@RunWith(RobolectricTestRunner::class)
class AppGraphsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun appGraph(): NavGraph {
        val container = (context as DudeParkApplication).container
        val navController = NavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
        return navController.createGraph(startDestination = AppTab.START.graphRoute) {
            statusGraph(container, navController)
            mapGraph(container, navController)
            timelineGraph(container, navController)
            accountGraph(container, navController)
        }
    }

    private fun routesByGraph(): Map<String?, List<String?>> =
        appGraph().associate { tab -> tab.route to (tab as NavGraph).map { it.route } }

    @Test
    fun eachTabGraphHoldsItsScreens() {
        assertEquals(
            mapOf(
                "status-graph" to listOf("status", "gps-check"),
                "map-graph" to listOf("map"),
                "timeline-graph" to listOf("timeline"),
                "account-graph" to listOf("account-menu", "settings", "data", "about"),
            ),
            routesByGraph().mapValues { (_, routes) -> routes.sortedBy { screenOrder.indexOf(it) } },
        )
    }

    @Test
    fun eachTabGraphStartsAtItsRoot() {
        assertEquals(
            AppTab.entries.associate { it.graphRoute to it.startRoute },
            appGraph().associate { tab -> tab.route to (tab as NavGraph).startDestinationRoute },
        )
    }

    private val screenOrder = listOf("status", "gps-check", "map", "timeline", "account-menu", "settings", "data", "about")
}
