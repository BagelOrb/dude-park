package com.bagelorb.dudepark.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bagelorb.dudepark.core.ui.DudeParkTheme
import com.bagelorb.dudepark.feature.tracking.GpsCheckScreen
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as DudeParkApplication).container
        setContent {
            DudeParkTheme {
                val viewModel: GpsCheckViewModel = viewModel(
                    factory = GpsCheckViewModel.factory(container.locationSource, container.clock),
                )
                GpsCheckScreen(viewModel)
            }
        }
    }
}
