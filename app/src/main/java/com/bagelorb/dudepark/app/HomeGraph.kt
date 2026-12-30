package com.bagelorb.dudepark.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.SubScreen
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.feature.account.DamageBanner
import com.bagelorb.dudepark.feature.account.DamageNotice
import com.bagelorb.dudepark.feature.account.DamageSnackbar
import com.bagelorb.dudepark.feature.account.DamageViewModel
import com.bagelorb.dudepark.feature.account.damageActionsOf
import com.bagelorb.dudepark.feature.map.parkings.AddVehicleScreen
import com.bagelorb.dudepark.feature.map.parkings.AddVehicleViewModel
import com.bagelorb.dudepark.feature.map.parkings.ChooserViewModels
import com.bagelorb.dudepark.feature.map.parkings.HistoryScreen
import com.bagelorb.dudepark.feature.map.parkings.HistoryViewModel
import com.bagelorb.dudepark.feature.map.parkings.HomeLinks
import com.bagelorb.dudepark.feature.map.parkings.HomeScreen
import com.bagelorb.dudepark.feature.map.parkings.HomeViewModel
import com.bagelorb.dudepark.feature.map.parkings.MyLocationViewModel
import com.bagelorb.dudepark.feature.map.parkings.ParkingScreen
import com.bagelorb.dudepark.feature.map.parkings.ParkingViewModels
import com.bagelorb.dudepark.feature.map.parkings.PlaceSearchViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingBanner
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel

/** The answer and what lies right behind it: the home screen, the history, the details of a parking. */
fun NavGraphBuilder.homeGraph(container: AppContainer, navController: NavController) {
    composable(Routes.HOME) {
        val viewModel: HomeViewModel = viewModel { container.homeViewModel(createSavedStateHandle()) }
        val choosing = container.chooserViewModels()
        val tracking: TrackingViewModel = viewModel { container.trackingViewModel() }
        val trackingState by tracking.uiState.collectAsStateWithLifecycle()
        val links = HomeLinks(
            onAdd = { navController.navigate(Routes.ADD_VEHICLE) },
            onHistory = { navController.navigate(Routes.history(it)) },
            onSettings = { navController.navigate(Routes.SETTINGS) },
            onFind = tracking::onStartClicked.takeIf { trackingState.isLoaded && !trackingState.isTracking },
        )
        val toOpen by container.parkingToOpen.collectAsStateWithLifecycle()
        val damageViewModel: DamageViewModel = viewModel { container.damageViewModel() }
        val damage by damageViewModel.uiState.collectAsStateWithLifecycle()
        val onDamage = damageActionsOf(damageViewModel, damage, container.backupAvailable)
        val snackbar = remember { SnackbarHostState() }
        DamageSnackbar(damageViewModel, snackbar)
        // With a copy to restore that is what an empty Home is about: a vehicle added now would be there twice after it.
        val inSheet = damage?.takeIf { it.damage.lastCopy != null && container.backupAvailable }
        HomeScreen(
            viewModel, choosing, links, viewModelsOf = { container.parkingViewModels(it, choosing) },
            toOpen, onOpened = { container.parkingToOpen.compareAndSet(it, null) }, snackbar = snackbar,
            insteadOfNoParking = inSheet?.let { { DamageNotice(it, onDamage) } },
        ) { isFirst ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                damage?.let { if (!isFirst || inSheet == null) DamageBanner(it, onDamage) }
                TrackingBanner(
                    tracking, onDetails = { navController.navigate(Routes.TRACKING) }, isOffered = isFirst && inSheet == null,
                )
            }
        }
    }
    composable(Routes.ADD_VEHICLE) {
        val viewModel: AddVehicleViewModel = viewModel { container.addVehicleViewModel() }
        val choosing = container.chooserViewModels()
        SubScreen(stringResource(R.string.add_title), navController::navigateUp) {
            AddVehicleScreen(viewModel, choosing, onDone = navController::navigateUp)
        }
    }
    composable(Routes.HISTORY) { History(container, navController, vehicleId = null) }
    composable(Routes.VEHICLE_HISTORY) { entry ->
        History(container, navController, entry.arguments?.getString(Routes.VEHICLE_ARGUMENT)?.toLong())
    }
    composable(Routes.PARKING) { entry ->
        val source = parkingSourceOf(checkNotNull(entry.arguments?.getString(Routes.PARKING_ARGUMENT)))
        val choosing = container.chooserViewModels()
        SubScreen(stringResource(R.string.parking_details_title), navController::navigateUp) {
            ParkingScreen(container.parkingViewModels(source, choosing))
        }
    }
}

/** The trips of the vehicle with [vehicleId], or all when it is null. */
@Composable
private fun History(container: AppContainer, navController: NavController, vehicleId: Long?) {
    val viewModel: HistoryViewModel = viewModel { container.historyViewModel(vehicleId) }
    val snackbar = remember { SnackbarHostState() }
    SubScreen(stringResource(R.string.history_title), navController::navigateUp, snackbarHost = { SnackbarHost(snackbar) }) {
        HistoryScreen(viewModel, snackbar, onParking = { navController.navigate(Routes.parking(ParkingSource.Pin(it))) })
    }
}

@Composable
private fun AppContainer.chooserViewModels() =
    ChooserViewModels(viewModel<MyLocationViewModel> { myLocationViewModel() }, viewModel<PlaceSearchViewModel> { placeSearchViewModel() })

/** What the details of the parking at [source] are shown from. Home shows one after the other, so each has its own. */
@Composable
private fun AppContainer.parkingViewModels(source: ParkingSource, choosing: ChooserViewModels): ParkingViewModels {
    val key = parkingArgument(source)
    return ParkingViewModels(
        parking = viewModel(key = "parking_$key") { parkingViewModel(source) },
        details = viewModel(key = "details_$key") { detailsViewModel(source) },
        vehicle = (source as? ParkingSource.Pin)?.let { pin -> viewModel(key = "vehicle_$key") { vehicleViewModel(pin.id) } },
        choosing,
    )
}
