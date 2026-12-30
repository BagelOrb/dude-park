package com.bagelorb.dudepark.core.location

import kotlinx.coroutines.flow.Flow

enum class LocationAccess { None, ApproximateOnly, Precise }

/** What has to be in place for tracking: permissions, the system's location switch and no restriction in the background. */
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

    /**
     * Whether the phone restricts the app in the background, by the user's choice or that of the phone's battery saving. Always
     * false below Android 9, which can't tell. Android then ends tracking once the app isn't on the screen any more.
     */
    fun backgroundRestricted(): Boolean

    /** Whether location is switched on in the system settings. */
    fun isLocationEnabled(): Boolean

    /** [isLocationEnabled] now and after each change, for as long as it is collected. */
    fun observeLocationEnabled(): Flow<Boolean>
}
