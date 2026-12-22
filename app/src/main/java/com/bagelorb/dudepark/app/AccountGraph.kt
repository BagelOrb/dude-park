package com.bagelorb.dudepark.app

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.bagelorb.dudepark.feature.account.AboutScreen
import com.bagelorb.dudepark.feature.account.AboutViewModel
import com.bagelorb.dudepark.feature.account.AccountMenuScreen
import com.bagelorb.dudepark.feature.account.DataScreen
import com.bagelorb.dudepark.feature.account.DataViewModel
import com.bagelorb.dudepark.feature.account.SettingsScreen
import com.bagelorb.dudepark.feature.account.SettingsViewModel

/** The Account tab: its menu and the Settings, Data and About screens. */
fun NavGraphBuilder.accountGraph(container: AppContainer, navController: NavController) {
    navigation(startDestination = Routes.ACCOUNT_MENU, route = AppTab.Account.graphRoute) {
        composable(Routes.ACCOUNT_MENU) {
            AccountMenuScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenData = { navController.navigate(Routes.DATA) },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
            )
        }
        composable(Routes.SETTINGS) {
            val viewModel: SettingsViewModel = viewModel { container.settingsViewModel() }
            SettingsScreen(viewModel)
        }
        composable(Routes.DATA) {
            val viewModel: DataViewModel = viewModel { container.dataViewModel() }
            DataScreen(viewModel)
        }
        composable(Routes.ABOUT) {
            val viewModel: AboutViewModel = viewModel { container.aboutViewModel() }
            AboutScreen(viewModel)
        }
    }
}
