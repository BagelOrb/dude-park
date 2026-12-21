package com.bagelorb.dudepark.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bagelorb.dudepark.core.ui.DudeParkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as DudeParkApplication).container
        setContent {
            DudeParkTheme {
                AppNavigation(container)
            }
        }
    }
}
