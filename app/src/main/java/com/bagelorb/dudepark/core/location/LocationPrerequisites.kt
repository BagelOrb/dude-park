package com.bagelorb.dudepark.core.location

import kotlinx.coroutines.flow.Flow

enum class LocationAccess { None, ApproximateOnly, Precise }

/** What has to be in place before tracking can start: permissions and the system's location switch. */
interface LocationPrerequisites {
    fun locationAccess(): LocationAccess

    /** Always true below Android 13, where no runtime permission exists. */
    fun notificationsGranted(): Boolean

    /** Always true below Android 10, where no runtime permission exists. Tracking works without it, minus activity estimates. */
    fun activityRecognitionGranted(): Boolean

    /**
     * Background location ("Allow all the time"): always true below Android 10. Tracking works without it, but may not resume
     * after Android ended the app.
     */
    fun backgroundLocationGranted(): Boolean

    /** Whether location is switched on in the system settings. */
    fun isLocationEnabled(): Boolean

    /** [isLocationEnabled] now and after each change, for as long as it is collected. */
    fun observeLocationEnabled(): Flow<Boolean>
}
