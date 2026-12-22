package com.bagelorb.dudepark.core.datasource

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.settings.SettingsAccess
import kotlinx.coroutines.flow.Flow

/** The data the Map and the Timeline show: the user's own, or an opened export. */
interface ViewedData {
    val fixes: LocationFixRepository
    val estimates: ActivityEstimateRepository

    /** The labels of the view: mine, or the sender's (to read only: edits go through the label editor, which works on my own). */
    val labels: LabelRepository
    val parkingMarks: ParkingMarkRepository
    val settings: SettingsAccess

    /** True while the data is an opened export's: nothing may be edited. */
    val readOnly: Flow<Boolean>
}
