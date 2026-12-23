package com.bagelorb.dudepark.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.bagelorb.dudepark.R

/**
 * The tabs of the bottom bar, in display order. Each tab is a nested graph ([graphRoute]) with its own back stack;
 * [startRoute] is its root destination. Which tab a destination belongs to is decided by [tabForRoute].
 */
enum class AppTab(
    val graphRoute: String,
    val startRoute: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    /**
     * Whether the tab shows the data of an opened export, and so the banner that says so (the Status tab and recording are not affected).
     */
    val showsImportedData: Boolean = false,
) {
    Status("status-graph", Routes.STATUS, R.string.tab_status, R.drawable.ic_tab_status),
    Map("map-graph", Routes.MAP, R.string.tab_map, R.drawable.ic_tab_map, showsImportedData = true),
    Timeline("timeline-graph", Routes.TIMELINE, R.string.tab_timeline, R.drawable.ic_tab_timeline, showsImportedData = true),
    Account("account-graph", Routes.ACCOUNT_MENU, R.string.tab_account, R.drawable.ic_tab_account),
    ;

    companion object {
        /** The tab the app opens on. */
        val START = Status
    }
}

object Routes {
    const val STATUS = "status"
    const val GPS_CHECK = "gps-check"
    const val MAP = "map"
    const val TIMELINE = "timeline"
    const val ACCOUNT_MENU = "account-menu"
    const val SETTINGS = "settings"
    const val DATA = "data"
    const val ABOUT = "about"
}

/**
 * The tab a destination [route] belongs to (the GPS check belongs to Status, Settings, Data and About to Account), or null for an unknown
 * route.
 */
fun tabForRoute(route: String?): AppTab? = when (route) {
    Routes.STATUS, Routes.GPS_CHECK -> AppTab.Status
    Routes.MAP -> AppTab.Map
    Routes.TIMELINE -> AppTab.Timeline
    Routes.ACCOUNT_MENU, Routes.SETTINGS, Routes.DATA, Routes.ABOUT -> AppTab.Account
    else -> null
}
