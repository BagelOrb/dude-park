package com.bagelorb.dudepark.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.bagelorb.dudepark.core.ui.DudeParkTheme
import com.bagelorb.dudepark.feature.account.openFailureText
import com.bagelorb.dudepark.feature.map.parkings.openParkingOf
import kotlinx.coroutines.launch

/**
 * The only activity. It is `singleTop`, so a data export shared or opened from another app while the app is running arrives in
 * [onNewIntent]; one that starts the app arrives in [onCreate]. Either way the file is handed to the [AppContainer.dataSource],
 * and the navigation shows the Map when it opened. The notification about a parking has it opened on Home in the same two ways.
 */
class MainActivity : ComponentActivity() {
    private val container get() = (application as DudeParkApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DudeParkTheme {
                AppNavigation(container)
            }
        }
        // Not again after a rotation or other recreation: that intent was handled when the activity first started.
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        openParkingOf(intent)?.let(container::openParking)
        openExportOf(intent)
    }

    private fun openExportOf(intent: Intent) {
        val uri = importUriOf(intent) ?: return
        lifecycleScope.launch {
            val failure = openFailureText(this@MainActivity, container.dataSource.open(uri))
            if (failure != null) Toast.makeText(this@MainActivity, failure, Toast.LENGTH_LONG).show()
        }
    }
}
