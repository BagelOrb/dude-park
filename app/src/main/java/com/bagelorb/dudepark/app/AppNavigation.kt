package com.bagelorb.dudepark.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.feature.account.ImportBanner
import com.bagelorb.dudepark.feature.account.ImportBannerViewModel

/**
 * The app's screens and how they link: a bottom bar with one tab per [AppTab], each tab a nested graph with its own
 * back stack (`statusGraph`, `mapGraph`, `timelineGraph`, `accountGraph`). Feature packages don't know each other: they
 * expose callbacks, which the graphs wire together. This also switches to the Map when an export is opened.
 * Each ViewModel lives as long as its back stack entry (kept while the tab is away, thanks to `saveState`).
 */
@Composable
fun AppNavigation(container: AppContainer, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val selected = tabForRoute(backStackEntry?.destination?.route)
    val bannerViewModel: ImportBannerViewModel = viewModel { container.importBannerViewModel() }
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
        bottomBar = { BottomBar(navController, selected) },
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
                    statusGraph(container, navController)
                    mapGraph(container, navController)
                    timelineGraph(container, navController)
                    accountGraph(container, navController)
                }
            }
        }
    }
}
