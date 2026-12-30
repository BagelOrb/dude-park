package com.bagelorb.dudepark.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.SubScreen
import com.bagelorb.dudepark.feature.account.AboutScreen
import com.bagelorb.dudepark.feature.account.AboutViewModel
import com.bagelorb.dudepark.feature.account.BatteryScreen
import com.bagelorb.dudepark.feature.account.BatteryViewModel
import com.bagelorb.dudepark.feature.account.DataScreen
import com.bagelorb.dudepark.feature.account.DataViewModel
import com.bagelorb.dudepark.feature.account.DeveloperEntries
import com.bagelorb.dudepark.feature.account.DeveloperLinks
import com.bagelorb.dudepark.feature.account.SettingsMenuLinks
import com.bagelorb.dudepark.feature.account.SettingsMenuScreen
import com.bagelorb.dudepark.feature.account.SettingsPage
import com.bagelorb.dudepark.feature.account.SettingsScreen
import com.bagelorb.dudepark.feature.account.SettingsViewModel
import com.bagelorb.dudepark.feature.tracking.GpsCheckScreen
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingScreen
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel

/** The settings menu, its pages, and the screens behind them. */
fun NavGraphBuilder.settingsGraph(container: AppContainer, navController: NavController) {
    fun open(page: SettingsPage) = navController.navigate(Routes.settingsPage(page))
    composable(Routes.SETTINGS) {
        val viewModel: SettingsViewModel = viewModel { container.settingsViewModel(page = null) }
        val links = SettingsMenuLinks(
            onParking = { open(SettingsPage.PARKING) },
            onTracking = { navController.navigate(Routes.TRACKING) },
            onData = { navController.navigate(Routes.DATA) },
            onAdvanced = { open(SettingsPage.ADVANCED) },
            onAbout = { navController.navigate(Routes.ABOUT) },
        )
        SettingsMenuScreen(viewModel, links, navController::navigateUp)
    }
    SettingsPage.entries.forEach { page ->
        composable(Routes.settingsPage(page)) {
            val viewModel: SettingsViewModel = viewModel { container.settingsViewModel(page) }
            SubScreen(stringResource(page.title), navController::navigateUp) {
                SettingsScreen(viewModel) { state ->
                    // Only the page with the switch of developer mode finds it on.
                    val links = DeveloperLinks(
                        onRawData = { openRawData(container, navController) },
                        onMapSettings = { open(SettingsPage.MAP) },
                        onGpsCheck = { navController.navigate(Routes.GPS_CHECK) },
                        onBattery = { navController.navigate(Routes.BATTERY) },
                    )
                    DeveloperEntries(state, links)
                }
            }
        }
    }
    composable(Routes.TRACKING) {
        val viewModel: TrackingViewModel = viewModel { container.trackingViewModel() }
        SubScreen(stringResource(R.string.settings_page_tracking), navController::navigateUp) {
            TrackingScreen(viewModel, onOpenSettings = { open(SettingsPage.TRACKING) })
        }
    }
    composable(Routes.DATA) {
        DataPage(viewModel { container.dataViewModel() }, navController, onOpenBackupSettings = { open(SettingsPage.BACKUP) })
    }
    composable(Routes.RESTORE) {
        val viewModel: DataViewModel = viewModel { container.dataViewModel() }
        LaunchedEffect(viewModel) { container.backupState.damage.value?.let { viewModel.onOpenedToRestore(it.lastCopy?.uri) } }
        DataPage(viewModel, navController, onOpenBackupSettings = { open(SettingsPage.BACKUP) })
    }
    composable(Routes.ABOUT) {
        val viewModel: AboutViewModel = viewModel { container.aboutViewModel() }
        SubScreen(stringResource(R.string.account_menu_about), navController::navigateUp) { AboutScreen(viewModel) }
    }
    composable(Routes.BATTERY) {
        val viewModel: BatteryViewModel = viewModel { container.batteryViewModel() }
        SubScreen(stringResource(R.string.battery_title), navController::navigateUp) { BatteryScreen(viewModel) }
    }
    composable(Routes.GPS_CHECK) {
        val viewModel: GpsCheckViewModel = viewModel { container.gpsCheckViewModel() }
        SubScreen(stringResource(R.string.home_open_gps_check), navController::navigateUp) { GpsCheckScreen(viewModel) }
    }
}

@Composable
private fun DataPage(viewModel: DataViewModel, navController: NavController, onOpenBackupSettings: () -> Unit) =
    SubScreen(stringResource(R.string.settings_page_data), navController::navigateUp) { DataScreen(viewModel, onOpenBackupSettings) }
