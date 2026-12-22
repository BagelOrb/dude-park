package com.bagelorb.dudepark.app

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.bagelorb.dudepark.feature.map.MapScreen
import com.bagelorb.dudepark.feature.map.MapViewModel

/** The Map tab. */
fun NavGraphBuilder.mapGraph(container: AppContainer, navController: NavController) {
    navigation(startDestination = Routes.MAP, route = AppTab.Map.graphRoute) {
        composable(Routes.MAP) {
            val viewModel: MapViewModel = viewModel { container.mapViewModel() }
            MapScreen(
                viewModel,
                onShowInTimeline = {
                    container.selectionStore.requestTimeline()
                    onTabClicked(navController, AppTab.Timeline, alreadySelected = false)
                },
            )
        }
    }
}
