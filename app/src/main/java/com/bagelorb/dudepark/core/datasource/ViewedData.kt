package com.bagelorb.dudepark.core.datasource

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Which log is viewed, [logKey] (null for the user's own, else a value that is new for each opened export), and its [settings]. */
data class Current(val logKey: Any?, val settings: Settings)

/** The data the Map and the Timeline show: the user's own, or an opened export. */
interface ViewedData {
    val locs: LocRepository
    val estimates: ActivityEstimateRepository

    /** The labels of the view: mine, or the sender's (to read only: edits go through the label editor, which works on my own). */
    val labels: LabelRepository
    val parkingMarks: ParkingMarkRepository
    val settings: SettingsAccess

    /** True while the data is an opened export's: nothing may be edited. */
    val readOnly: Flow<Boolean>

    /**
     * Whose log [locs] and the others are, with the settings that go with it, in one value: after a switch between logs no one sees
     * the one with the other's settings. It changes before the repositories' flows switch to the other log, so data read under an
     * unchanged [Current.logKey] is that key's.
     */
    val current: StateFlow<Current>
}
