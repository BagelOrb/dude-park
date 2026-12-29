package com.bagelorb.dudepark.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.SubScreen
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.account.SettingsPage
import com.bagelorb.dudepark.feature.map.spots.AddVehicleScreen
import com.bagelorb.dudepark.feature.map.spots.AddVehicleViewModel
import com.bagelorb.dudepark.feature.map.spots.DetailsViewModel
import com.bagelorb.dudepark.feature.map.spots.HistoryScreen
import com.bagelorb.dudepark.feature.map.spots.HistoryViewModel
import com.bagelorb.dudepark.feature.map.spots.HomeLinks
import com.bagelorb.dudepark.feature.map.spots.HomeScreen
import com.bagelorb.dudepark.feature.map.spots.HomeViewModel
import com.bagelorb.dudepark.feature.map.spots.MyLocationViewModel
import com.bagelorb.dudepark.feature.map.spots.SpotLinks
import com.bagelorb.dudepark.feature.map.spots.SpotScreen
import com.bagelorb.dudepark.feature.map.spots.SpotViewModel
import com.bagelorb.dudepark.feature.map.spots.SpotViewModels
import com.bagelorb.dudepark.feature.map.spots.VehicleViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingBanner
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel
import kotlinx.coroutines.launch

/** The answer and what lies right behind it: the home screen, the history, the details of a spot. */
fun NavGraphBuilder.homeGraph(container: AppContainer, navController: NavController) {
    composable(Routes.HOME) {
        val viewModel: HomeViewModel = viewModel { container.homeViewModel() }
        val myLocation: MyLocationViewModel = viewModel { container.myLocationViewModel() }
        val tracking: TrackingViewModel = viewModel { container.trackingViewModel() }
        val trackingState by tracking.uiState.collectAsStateWithLifecycle()
        val links = HomeLinks(
            onSpot = { navController.navigate(Routes.spot(it)) },
            onAdd = { navController.navigate(Routes.ADD_VEHICLE) },
            onHistory = { navController.navigate(Routes.HISTORY) },
            onSettings = { navController.navigate(Routes.SETTINGS) },
            onFind = tracking::onStartClicked.takeIf { trackingState.isLoaded && !trackingState.isTracking },
        )
        HomeScreen(viewModel, myLocation, links) { isFirst ->
            TrackingBanner(tracking, onDetails = { navController.navigate(Routes.TRACKING) }, isOffered = isFirst)
        }
    }
    composable(Routes.ADD_VEHICLE) {
        val viewModel: AddVehicleViewModel = viewModel { container.addVehicleViewModel() }
        val myLocation: MyLocationViewModel = viewModel { container.myLocationViewModel() }
        SubScreen(stringResource(R.string.add_title), navController::navigateUp) {
            AddVehicleScreen(viewModel, myLocation, onDone = navController::navigateUp)
        }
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
        val vehicle: VehicleViewModel? = (source as? SpotSource.Pin)?.let { pin -> viewModel { container.vehicleViewModel(pin.id) } }
        val myLocation: MyLocationViewModel = viewModel { container.myLocationViewModel() }
        val links = SpotLinks(
            onAdjustDetection = { navController.navigate(Routes.settingsPage(SettingsPage.PARKING)) },
            onRawData = { spot ->
                scope.launch {
                    container.dataSource.close() // the spot is in my own data, not in an opened export
                    openRawData(container, navController, spot)
                }
            },
        )
        SubScreen(stringResource(R.string.spot_details_title), navController::navigateUp) {
            SpotScreen(SpotViewModels(viewModel, details, vehicle, myLocation), links)
        }
    }
}
