package com.bagelorb.dudepark.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.feature.map.LocalBasemapServer
import com.bagelorb.dudepark.feature.map.parkings.OpenParking

/**
 * The app's screens and how they link. There is one stack: the home screen with the answer, and on top of it whatever one digs into, a
 * level at a time (`homeGraph`, `settingsGraph`, `rawDataGraph`); back always goes up a level. Feature packages don't know each other:
 * they expose callbacks, which the graphs wire together. This also opens the raw data when an export is opened. Each ViewModel lives as
 * long as its back stack entry.
 */
@Composable
fun AppNavigation(container: AppContainer, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    CompositionLocalProvider(LocalBasemapServer provides container.basemapServer) {
        NavHost(navController, startDestination = Routes.HOME, modifier = modifier.fillMaxSize()) {
            homeGraph(container, navController)
            settingsGraph(container, navController)
            rawDataGraph(container, navController)
        }
    }

    val toOpen by container.parkingToOpen.collectAsStateWithLifecycle()
    GoesHomeFor(toOpen, navController)
    val isTrackingAsked by container.isTrackingAsked.collectAsStateWithLifecycle()
    GoesToTrackingWhen(isTrackingAsked, navController, onOpened = { container.isTrackingAsked.value = false })

    val view by container.dataSource.view.collectAsStateWithLifecycle()
    val log = (view as? DataView.Imported)?.log
    // An export was just opened (from Data & storage or from another app): show it. Not again after a recreation (rotation) with the
    // export already open: then the first log seen is the one that is open.
    var seenLog by remember { mutableStateOf(log) }
    LaunchedEffect(log) {
        if (log === seenLog) return@LaunchedEffect
        seenLog = log
        if (log != null) openRawData(container, navController)
    }
}

/** The tracking screen opens on Home when a notification [asks for it][isAsked], so that back leads to the answer. */
@Composable
internal fun GoesToTrackingWhen(isAsked: Boolean, navController: NavController, onOpened: () -> Unit) {
    LaunchedEffect(isAsked) {
        if (!isAsked) return@LaunchedEffect
        navController.navigate(Routes.TRACKING) { popUpTo(Routes.HOME) }
        onOpened()
    }
}

/** Home, which every screen lies on, opens the parking that a notification was [about]. */
@Composable
internal fun GoesHomeFor(about: OpenParking?, navController: NavController) {
    LaunchedEffect(about) {
        if (about != null) navController.popBackStack(Routes.HOME, inclusive = false)
    }
}
