package com.bagelorb.dudepark.app

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.SubScreen
import com.bagelorb.dudepark.feature.account.SettingsPage
import com.bagelorb.dudepark.feature.map.spots.DetailsViewModel
import com.bagelorb.dudepark.feature.map.spots.HistoryScreen
import com.bagelorb.dudepark.feature.map.spots.HistoryViewModel
import com.bagelorb.dudepark.feature.map.spots.HomeLinks
import com.bagelorb.dudepark.feature.map.spots.HomeScreen
import com.bagelorb.dudepark.feature.map.spots.HomeViewModel
import com.bagelorb.dudepark.feature.map.spots.SpotLinks
import com.bagelorb.dudepark.feature.map.spots.SpotScreen
import com.bagelorb.dudepark.feature.map.spots.SpotViewModel
import com.bagelorb.dudepark.feature.map.spots.VehicleScreen
import com.bagelorb.dudepark.feature.map.spots.VehicleViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingBanner
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel
import kotlinx.coroutines.launch

/** The answer and what lies right behind it: the home screen, the history, the details of a spot and its vehicle. */
fun NavGraphBuilder.homeGraph(container: AppContainer, navController: NavController) {
    composable(Routes.HOME) {
        val viewModel: HomeViewModel = viewModel { container.homeViewModel() }
        val tracking: TrackingViewModel = viewModel { container.trackingViewModel() }
        val links = HomeLinks(
            onSpot = { navController.navigate(Routes.spot(it)) },
            onHistory = { navController.navigate(Routes.HISTORY) },
            onSettings = { navController.navigate(Routes.SETTINGS) },
        )
        HomeScreen(viewModel, links) { TrackingBanner(tracking, onDetails = { navController.navigate(Routes.TRACKING) }) }
    }
    composable(Routes.HISTORY) {
        val viewModel: HistoryViewModel = viewModel { container.historyViewModel() }
        SubScreen(stringResource(R.string.history_title), navController::navigateUp) {
            HistoryScreen(viewModel, onSpot = { navController.navigate(Routes.spot(it)) })
        }
    }
    composable(Routes.SPOT) { entry ->
        val source = spotSourceOf(checkNotNull(entry.arguments?.getString(Routes.SPOT_ARGUMENT)))
        val scope = rememberCoroutineScope()
        val viewModel: SpotViewModel = viewModel { container.spotViewModel(source) }
        val details: DetailsViewModel = viewModel { container.detailsViewModel(source) }
        val links = SpotLinks(
            onAdjustDetection = { navController.navigate(Routes.settingsPage(SettingsPage.PARKING)) },
            onVehicle = { navController.navigate(Routes.vehicle(it)) },
            onRawData = { spot ->
                scope.launch {
                    container.dataSource.close() // the spot is in my own data, not in an opened export
                    openRawData(container, navController, spot)
                }
            },
        )
        SubScreen(stringResource(R.string.spot_details_title), navController::navigateUp) { SpotScreen(viewModel, details, links) }
    }
    composable(Routes.VEHICLE) { entry ->
        val pinId = checkNotNull(entry.arguments?.getString(Routes.PIN_ARGUMENT)).toLong()
        val viewModel: VehicleViewModel = viewModel { container.vehicleViewModel(pinId) }
        SubScreen(stringResource(R.string.vehicle_title), navController::navigateUp) { VehicleScreen(viewModel) }
    }
}
