package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.settings.SettingsRepository

/** My own logs and settings, whatever is being viewed: what an export is written from and what an opened export stands in for. */
class OwnData(
    val locs: LocRepository,
    val estimates: ActivityEstimateRepository,
    val parkingMarks: ParkingMarkRepository,
    val settings: SettingsRepository,
    val classCorrections: ClassCorrectionRepository,
)
