package com.bagelorb.dudepark.app

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

/** One item per [AppTab], with [selected] highlighted; a tap goes through [onTabClicked]. */
@Composable
fun BottomBar(navController: NavController, selected: AppTab?) {
    NavigationBar {
        AppTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onTabClicked(navController, tab, tab == selected) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}

/** Switches to [tab], keeping the state of the tab we leave; tapping the selected tab pops it to its root. */
internal fun onTabClicked(navController: NavController, tab: AppTab, alreadySelected: Boolean) {
    if (alreadySelected) {
        navController.popBackStack(tab.startRoute, inclusive = false)
        return
    }
    navController.navigate(tab.graphRoute) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
