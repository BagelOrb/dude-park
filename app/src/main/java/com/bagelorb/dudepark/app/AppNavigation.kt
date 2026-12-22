package com.bagelorb.dudepark.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.feature.account.AboutScreen
import com.bagelorb.dudepark.feature.account.AboutViewModel
import com.bagelorb.dudepark.feature.account.AccountMenuScreen
import com.bagelorb.dudepark.feature.account.DataScreen
import com.bagelorb.dudepark.feature.account.DataViewModel
import com.bagelorb.dudepark.feature.account.ImportBanner
import com.bagelorb.dudepark.feature.account.ImportBannerViewModel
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

    val bannerViewModel: ImportBannerViewModel = viewModel(factory = ImportBannerViewModel.factory(container.dataSource))
    val dataView by bannerViewModel.view.collectAsStateWithLifecycle()
    val imported = dataView as? DataView.Imported

    // An export was just opened (from Account › Data or from another app): show it on the map. Not again after a recreation
    // (rotation) with the export already open: then the first log seen is the one that is open.
    var seenLog by remember { mutableStateOf(imported?.log) }
    LaunchedEffect(imported?.log) {
        if (imported?.log === seenLog) return@LaunchedEffect
        seenLog = imported?.log
        if (imported != null && selected != AppTab.Map) onTabClicked(navController, AppTab.Map, alreadySelected = false)
    }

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
        // The banner of an opened export sits above the tabs that show its data; it takes the status bar inset, so the screen
        // below it doesn't leave room for it again. The structure is the same with and without the banner (the map isn't recreated).
        val showBanner = imported != null && selected?.showsImportedData == true
        Column(Modifier.padding(bottom = innerPadding.calculateBottomPadding())) {
            if (showBanner && imported != null) {
                ImportBanner(imported, bannerViewModel::onUseMySettingsChanged, bannerViewModel::onCloseClicked)
            }
            Box(Modifier.weight(1f).then(if (showBanner) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
                NavHost(
                    navController,
                    startDestination = AppTab.START.graphRoute,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    navigation(startDestination = Routes.STATUS, route = AppTab.Status.graphRoute) {
                        composable(Routes.STATUS) {
                            val viewModel: TrackingViewModel = viewModel(
                                factory = TrackingViewModel.factory(
                                    container.locRepository,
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
                                    factory = MapViewModel.factory(
                                        container.dataSource.locs, container.dataSource.estimates,
                                        container.dataSource.settings, container.mapSources,
                                    ),
                                )
                            MapScreen(
                                viewModel,
                                focus = mapFocus,
                                onFocusShown = { mapFocus = null },
                                onShowInTimeline = {
                                    container.selectionStore.requestTimeline()
                                    onTabClicked(navController, AppTab.Timeline, alreadySelected = false)
                                },
                            )
                        }
                    }
                    navigation(startDestination = Routes.TIMELINE, route = AppTab.Timeline.graphRoute) {
                        composable(Routes.TIMELINE) {
                            val viewModel: TimelineViewModel = viewModel(
                                factory = TimelineViewModel.factory(
                                    container.dataSource.locs,
                                    container.dataSource.estimates,
                                    container.dataSource.settings,
                                    container.locationPrerequisites,
                                    container.selectionStore,
                                    container.timelineSources,
                                ),
                            )
                            TimelineScreen(
                                viewModel,
                                onShowOnMap = { focus ->
                                    mapFocus = focus
                                    onTabClicked(navController, AppTab.Map, alreadySelected = false)
                                },
                                onShowSelectionOnMap = { onTabClicked(navController, AppTab.Map, alreadySelected = false) },
                            )
                        }
                    }
                    navigation(startDestination = Routes.ACCOUNT_MENU, route = AppTab.Account.graphRoute) {
                        composable(Routes.ACCOUNT_MENU) {
                            AccountMenuScreen(
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                onOpenData = { navController.navigate(Routes.DATA) },
                                onOpenAbout = { navController.navigate(Routes.ABOUT) },
                            )
                        }
                        composable(Routes.SETTINGS) {
                            val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container.settingsRepository))
                            SettingsScreen(viewModel)
                        }
                        composable(Routes.DATA) {
                            val viewModel: DataViewModel = viewModel(
                                factory = DataViewModel.factory(
                                    container.databaseRestore, container.backupAvailable, container.dataSource, container.dataExporter, container.settingsRepository,
                                ),
                            )
                            DataScreen(viewModel)
                        }
                        composable(Routes.ABOUT) {
                            val viewModel: AboutViewModel = viewModel(
                                factory = AboutViewModel.factory(
                                    container.locRepository,
                                    container.activityEstimateRepository,
                                    container.labelRepository,
                                    container.parkingMarkRepository,
                                    container.locationPrerequisites,
                                    container.appVersion,
                                    container.settingsRepository,
                                    container.backupState,
                                    container.deviceEnvironment,
                                    container.importedFileName,
                                ),
                            )
                            AboutScreen(viewModel)
                        }
                    }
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
