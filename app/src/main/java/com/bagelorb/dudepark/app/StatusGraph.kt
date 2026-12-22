package com.bagelorb.dudepark.app

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.bagelorb.dudepark.feature.tracking.GpsCheckScreen
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingScreen
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel

/** The Status tab: status and the GPS check. */
fun NavGraphBuilder.statusGraph(container: AppContainer, navController: NavController) {
    navigation(startDestination = Routes.STATUS, route = AppTab.Status.graphRoute) {
        composable(Routes.STATUS) {
            val viewModel: TrackingViewModel = viewModel { container.trackingViewModel() }
            TrackingScreen(viewModel, onOpenGpsCheck = { navController.navigate(Routes.GPS_CHECK) })
        }
        composable(Routes.GPS_CHECK) {
            val viewModel: GpsCheckViewModel = viewModel { container.gpsCheckViewModel() }
            GpsCheckScreen(viewModel)
        }
    }
}
