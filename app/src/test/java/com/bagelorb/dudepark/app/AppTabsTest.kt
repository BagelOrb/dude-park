package com.bagelorb.dudepark.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppTabsTest {
    @Test
    fun theBarHasStatusMapAndAboutInThatOrder() {
        assertEquals(listOf(AppTab.Status, AppTab.Map, AppTab.Account), AppTab.entries)
    }

    @Test
    fun theAppStartsOnStatus() {
        assertEquals(AppTab.Status, AppTab.START)
    }

    @Test
    fun eachTabIsSelectedOnItsOwnDestination() {
        assertEquals(AppTab.Status, tabForRoute("status"))
        assertEquals(AppTab.Map, tabForRoute("map"))
        assertEquals(AppTab.Account, tabForRoute("account-menu"))
    }

    @Test
    fun theGpsCheckBelongsToTheStatusTab() {
        assertEquals(AppTab.Status, tabForRoute("gps-check"))
    }

    @Test
    fun theAboutScreenBelongsToTheAccountTab() {
        assertEquals(AppTab.Account, tabForRoute("about"))
    }

    @Test
    fun theSettingsScreenBelongsToTheAccountTab() {
        assertEquals(AppTab.Account, tabForRoute("settings"))
    }

    @Test
    fun theDataScreenBelongsToTheAccountTab() {
        assertEquals(AppTab.Account, tabForRoute("data"))
    }

    @Test
    fun onlyTheMapShowsTheDataOfAnOpenedExport() {
        assertEquals(listOf(AppTab.Map), AppTab.entries.filter { it.showsImportedData })
    }

    @Test
    fun unknownOrMissingRoutesSelectNoTab() {
        assertNull(tabForRoute(null))
        assertNull(tabForRoute("nowhere"))
    }

    @Test
    fun everyTabHasItsOwnGraphRoute() {
        assertEquals(AppTab.entries.size, AppTab.entries.map { it.graphRoute }.toSet().size)
    }
}
