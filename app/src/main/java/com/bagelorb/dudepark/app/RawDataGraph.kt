package com.bagelorb.dudepark.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.ui.SubScreen
import com.bagelorb.dudepark.feature.account.ImportBanner
import com.bagelorb.dudepark.feature.account.ImportBannerViewModel
import com.bagelorb.dudepark.feature.map.MapScreen
import com.bagelorb.dudepark.feature.map.MapViewModel
import com.bagelorb.dudepark.feature.map.parkings.MyLocationViewModel
import com.bagelorb.dudepark.feature.timeline.TimelineScreen
import com.bagelorb.dudepark.feature.timeline.TimelineViewModel

/** The raw data: every loc and activity estimate of the own log or of an opened export, on a map and on a timeline. */
fun NavGraphBuilder.rawDataGraph(container: AppContainer, navController: NavController) {
    composable(Routes.RAW_MAP) {
        val viewModel: MapViewModel = viewModel { container.mapViewModel() }
        val myLocation: MyLocationViewModel = viewModel(key = "my_location") { container.myLocationViewModel() }
        RawDataFrame(container, navController, Routes.RAW_MAP) {
            MapScreen(
                viewModel,
                myLocation,
                onShowInTimeline = {
                    container.selectionStore.requestTimeline()
                    switchRawData(navController, Routes.RAW_TIMELINE)
                },
            )
        }
    }
    composable(Routes.RAW_TIMELINE) {
        val viewModel: TimelineViewModel = viewModel { container.timelineViewModel() }
        RawDataFrame(container, navController, Routes.RAW_TIMELINE) {
            TimelineScreen(viewModel, onShowOnMap = { switchRawData(navController, Routes.RAW_MAP) })
        }
    }
}

/** The way back, the switch between the two views, and above an opened export the banner that says so. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RawDataFrame(container: AppContainer, navController: NavController, route: String, content: @Composable () -> Unit) {
    val bannerViewModel: ImportBannerViewModel = viewModel(key = "banner") { container.importBannerViewModel() }
    val view by bannerViewModel.view.collectAsStateWithLifecycle()
    SubScreen(stringResource(R.string.settings_open_raw_data), navController::navigateUp) {
        Column {
            PrimaryTabRow(selectedTabIndex = Routes.RAW_DATA.indexOf(route)) {
                Routes.RAW_DATA.forEach { other ->
                    val label = if (other == Routes.RAW_MAP) R.string.tab_map else R.string.tab_timeline
                    Tab(
                        selected = other == route,
                        onClick = { switchRawData(navController, other) },
                        text = { Text(stringResource(label)) },
                    )
                }
            }
            (view as? DataView.Imported)?.let {
                ImportBanner(it, bannerViewModel::onUseMySettingsChanged, bannerViewModel::onCloseClicked)
            }
            Box(Modifier.fillMaxSize()) { content() }
        }
    }
}

/**
 * Shows the raw data at [to] in place of the other view of them, which keeps its state for when one switches back. From any other
 * screen it is opened on top of that, anew: what an earlier visit left behind is forgotten.
 */
internal fun switchRawData(navController: NavController, to: String) {
    val from = navController.currentDestination?.route
    if (from == to) return
    if (from !in Routes.RAW_DATA) Routes.RAW_DATA.forEach { navController.clearBackStack(it) }
    navController.navigate(to) {
        launchSingleTop = true
        if (from != null && from in Routes.RAW_DATA) {
            popUpTo(from) {
                inclusive = true
                saveState = true
            }
            restoreState = true
        }
    }
}

/** Opens the raw data on the map, drawn there also when they were switched off before. */
internal fun openRawData(container: AppContainer, navController: NavController) {
    container.dataSource.settings.set(SettingKeys.MAP_SHOW_RAW_DATA, true)
    switchRawData(navController, Routes.RAW_MAP)
}
