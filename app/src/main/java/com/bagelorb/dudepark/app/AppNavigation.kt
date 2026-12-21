package com.bagelorb.dudepark.app

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.bagelorb.dudepark.core.model.MapFocus
import com.bagelorb.dudepark.feature.account.AboutScreen
import com.bagelorb.dudepark.feature.account.AccountMenuScreen
import com.bagelorb.dudepark.feature.account.AboutViewModel
import com.bagelorb.dudepark.feature.account.SettingsScreen
import com.bagelorb.dudepark.feature.account.SettingsViewModel
import com.bagelorb.dudepark.feature.map.MapScreen
import com.bagelorb.dudepark.feature.map.MapViewModel
import com.bagelorb.dudepark.feature.timeline.TimelineScreen
import com.bagelorb.dudepark.feature.timeline.TimelineViewModel
import com.bagelorb.dudepark.feature.tracking.GpsCheckScreen
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingScreen
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel

/**
 * The app's screens and how they link: a bottom bar with one tab per [AppTab], each tab a nested graph with its own
 * back stack. Feature packages don't know each other: they expose callbacks and this is where they are wired together.
 * Each ViewModel lives as long as its back stack entry (kept while the tab is away, thanks to `saveState`).
 */
@Composable
fun AppNavigation(container: AppContainer, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val selected = tabForRoute(backStackEntry?.destination?.route)
    // The place the Timeline asks the Map to show; the Map clears it once the camera is there.
    var mapFocus by remember { mutableStateOf<MapFocus?>(null) }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selected,
                        onClick = { onTabClicked(navController, tab, tab == selected) },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(stringResource(tab.label)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        // The scaffold's padding is the bar's height (system navigation bar included): the content ends above the bar,
        // so the map's attribution stays visible. The status bar inset is left to each screen.
        NavHost(
            navController,
            startDestination = AppTab.START.graphRoute,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            navigation(startDestination = Routes.STATUS, route = AppTab.Status.graphRoute) {
                composable(Routes.STATUS) {
                    val viewModel: TrackingViewModel = viewModel(
                        factory = TrackingViewModel.factory(
                            container.locationFixRepository,
                            container.activityEstimateRepository,
                            container.trackingState,
                            container.trackingController,
                            container.locationPrerequisites,
                        ),
                    )
                    TrackingScreen(viewModel, onOpenGpsCheck = { navController.navigate(Routes.GPS_CHECK) })
                }
                composable(Routes.GPS_CHECK) {
                    val viewModel: GpsCheckViewModel = viewModel(
                        factory = GpsCheckViewModel.factory(container.locationSource, container.clock, container.settingsRepository),
                    )
                    GpsCheckScreen(viewModel)
                }
            }
            navigation(startDestination = Routes.MAP, route = AppTab.Map.graphRoute) {
                composable(Routes.MAP) {
                    val viewModel: MapViewModel =
                        viewModel(
                            factory = MapViewModel.factory(container.locationFixRepository, container.activityEstimateRepository, container.settingsRepository),
                        )
                    MapScreen(viewModel, focus = mapFocus, onFocusShown = { mapFocus = null })
                }
            }
            navigation(startDestination = Routes.TIMELINE, route = AppTab.Timeline.graphRoute) {
                composable(Routes.TIMELINE) {
                    val viewModel: TimelineViewModel = viewModel(
                        factory = TimelineViewModel.factory(
                            container.locationFixRepository,
                            container.activityEstimateRepository,
                            container.settingsRepository,
                            container.locationPrerequisites,
                        ),
                    )
                    TimelineScreen(
                        viewModel,
                        onShowOnMap = { focus ->
                            mapFocus = focus
                            onTabClicked(navController, AppTab.Map, alreadySelected = false)
                        },
                    )
                }
            }
            navigation(startDestination = Routes.ACCOUNT_MENU, route = AppTab.Account.graphRoute) {
                composable(Routes.ACCOUNT_MENU) {
                    AccountMenuScreen(
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    )
                }
                composable(Routes.SETTINGS) {
                    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container.settingsRepository))
                    SettingsScreen(viewModel)
                }
                composable(Routes.ABOUT) {
                    val viewModel: AboutViewModel = viewModel(
                        factory = AboutViewModel.factory(
                            container.locationFixRepository,
                            container.activityEstimateRepository,
                            container.locationPrerequisites,
                            container.databaseRestore,
                            container.appVersion,
                            container.settingsRepository,
                            container.backupState,
                            container.deviceEnvironment,
                            container.backupAvailable,
                        ),
                    )
                    AboutScreen(viewModel)
                }
            }
        }
    }
}

/** Switches to [tab], keeping the state of the tab we leave; tapping the selected tab pops it to its root. */
internal fun onTabClicked(navController: NavController, tab: AppTab, alreadySelected: Boolean) {
    if (alreadySelected) {
        navController.popBackStack(tab.startRoute, inclusive = false)
        return
    }
    navController.navigate(tab.graphRoute) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
