package com.bagelorb.dudepark.app

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.bagelorb.dudepark.feature.timeline.TimelineScreen
import com.bagelorb.dudepark.feature.timeline.TimelineViewModel

/** The Timeline tab. */
fun NavGraphBuilder.timelineGraph(container: AppContainer, navController: NavController) {
    navigation(startDestination = Routes.TIMELINE, route = AppTab.Timeline.graphRoute) {
        composable(Routes.TIMELINE) {
            val viewModel: TimelineViewModel = viewModel { container.timelineViewModel() }
            TimelineScreen(
                viewModel,
                onShowOnMap = { onTabClicked(navController, AppTab.Map, alreadySelected = false) },
            )
        }
    }
}
