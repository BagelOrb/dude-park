package com.bagelorb.dudepark.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.bagelorb.dudepark.feature.map.MapScreen
import com.bagelorb.dudepark.feature.map.MapViewModel
import com.bagelorb.dudepark.feature.tracking.GpsCheckScreen
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingScreen
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel

private object Routes {
    const val HOME = "home"
    const val GPS_CHECK = "gps-check"
    const val MAP = "map"
}

/**
 * The app's screens and how they link. Feature packages don't know each other: they expose callbacks and
 * this is where they are wired together. Each ViewModel lives as long as its back stack entry.
 */
@Composable
fun AppNavigation(container: AppContainer, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    NavHost(navController, startDestination = Routes.HOME, modifier = modifier) {
        composable(Routes.HOME) {
            val viewModel: TrackingViewModel = viewModel(
                factory = TrackingViewModel.factory(
                    container.locationFixRepository,
                    container.activityEstimateRepository,
                    container.trackingState,
                    container.trackingController,
                    container.locationPrerequisites,
                    container.databaseRestore,
                    container.appVersion,
                ),
            )
            TrackingScreen(
                viewModel,
                onOpenGpsCheck = { navController.navigate(Routes.GPS_CHECK) },
                onOpenMap = { navController.navigate(Routes.MAP) },
            )
        }
        composable(Routes.GPS_CHECK) {
            val viewModel: GpsCheckViewModel = viewModel(
                factory = GpsCheckViewModel.factory(container.locationSource, container.clock),
            )
            GpsCheckScreen(viewModel)
        }
        composable(Routes.MAP) {
            val viewModel: MapViewModel = viewModel(factory = MapViewModel.factory(container.locationFixRepository, container.activityEstimateRepository))
            MapScreen(viewModel)
        }
    }
}
