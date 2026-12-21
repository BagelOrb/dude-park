package com.bagelorb.dudepark.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bagelorb.dudepark.core.ui.DudeParkTheme
import com.bagelorb.dudepark.feature.tracking.GpsCheckScreen
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingScreen
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as DudeParkApplication).container
        setContent {
            DudeParkTheme {
                // Two screens only: Navigation Compose arrives with the map (T3).
                var showGpsCheck by rememberSaveable { mutableStateOf(false) }
                if (showGpsCheck) {
                    BackHandler { showGpsCheck = false }
                    val viewModel: GpsCheckViewModel = viewModel(
                        factory = GpsCheckViewModel.factory(container.locationSource, container.clock),
                    )
                    GpsCheckScreen(viewModel)
                } else {
                    val viewModel: TrackingViewModel = viewModel(
                        factory = TrackingViewModel.factory(
                            container.locationFixRepository,
                            container.trackingState,
                            container.trackingController,
                            container.locationPrerequisites,
                        ),
                    )
                    TrackingScreen(viewModel, onOpenGpsCheck = { showGpsCheck = true })
                }
            }
        }
    }
}
