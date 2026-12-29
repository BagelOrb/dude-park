package com.bagelorb.dudepark.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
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
import com.bagelorb.dudepark.feature.map.spots.HistoryScreen
import com.bagelorb.dudepark.feature.map.spots.HistoryViewModel
import com.bagelorb.dudepark.feature.map.spots.HomeLinks
import com.bagelorb.dudepark.feature.map.spots.HomeScreen
import com.bagelorb.dudepark.feature.map.spots.HomeViewModel
import com.bagelorb.dudepark.feature.map.spots.MyLocationViewModel
import com.bagelorb.dudepark.feature.map.spots.PlaceSearchViewModel
import com.bagelorb.dudepark.feature.map.spots.SpotLinks
import com.bagelorb.dudepark.feature.map.spots.SpotScreen
import com.bagelorb.dudepark.feature.map.spots.SpotViewModels
import com.bagelorb.dudepark.feature.tracking.TrackingBanner
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel
import kotlinx.coroutines.launch

/** The answer and what lies right behind it: the home screen, the history, the details of a spot. */
fun NavGraphBuilder.homeGraph(container: AppContainer, navController: NavController) {
    composable(Routes.HOME) {
        val viewModel: HomeViewModel = viewModel { container.homeViewModel(createSavedStateHandle()) }
        val myLocation: MyLocationViewModel = viewModel { container.myLocationViewModel() }
        val tracking: TrackingViewModel = viewModel { container.trackingViewModel() }
        val trackingState by tracking.uiState.collectAsStateWithLifecycle()
        val links = HomeLinks(
            onSpot = { navController.navigate(Routes.spot(it)) },
            onAdd = { navController.navigate(Routes.ADD_VEHICLE) },
            onHistory = { navController.navigate(Routes.HISTORY) },
            onSettings = { navController.navigate(Routes.SETTINGS) },
            onFind = tracking::onStartClicked.takeIf { trackingState.isLoaded && !trackingState.isTracking },
            spot = spotLinks(container, navController),
        )
        HomeScreen(viewModel, myLocation, links, viewModelsOf = { container.spotViewModels(it, myLocation) }) { isFirst ->
            TrackingBanner(tracking, onDetails = { navController.navigate(Routes.TRACKING) }, isOffered = isFirst)
        }
    }
    composable(Routes.ADD_VEHICLE) {
        val viewModel: AddVehicleViewModel = viewModel { container.addVehicleViewModel() }
        val myLocation: MyLocationViewModel = viewModel { container.myLocationViewModel() }
        val search: PlaceSearchViewModel = viewModel { container.placeSearchViewModel() }
        SubScreen(stringResource(R.string.add_title), navController::navigateUp) {
            AddVehicleScreen(viewModel, myLocation, search, onDone = navController::navigateUp)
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
        val myLocation: MyLocationViewModel = viewModel { container.myLocationViewModel() }
        SubScreen(stringResource(R.string.spot_details_title), navController::navigateUp) {
            SpotScreen(container.spotViewModels(source, myLocation), spotLinks(container, navController))
        }
    }
}

/** What the details of the spot at [source] are shown from. Home shows one after the other, so each has its own. */
@Composable
private fun AppContainer.spotViewModels(source: SpotSource, myLocation: MyLocationViewModel): SpotViewModels {
    val key = spotArgument(source)
    return SpotViewModels(
        spot = viewModel(key = "spot_$key") { spotViewModel(source) },
        details = viewModel(key = "details_$key") { detailsViewModel(source) },
        vehicle = (source as? SpotSource.Pin)?.let { pin -> viewModel(key = "vehicle_$key") { vehicleViewModel(pin.id) } },
        myLocation,
    )
}

@Composable
private fun spotLinks(container: AppContainer, navController: NavController): SpotLinks {
    val scope = rememberCoroutineScope()
    return SpotLinks(
        onAdjustDetection = { navController.navigate(Routes.settingsPage(SettingsPage.PARKING)) },
        onRawData = { spot ->
            scope.launch {
                container.dataSource.close() // the spot is in my own data, not in an opened export
                openRawData(container, navController, spot)
            }
        },
    )
}
