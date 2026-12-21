package com.bagelorb.dudepark.core.location

enum class LocationAccess { None, ApproximateOnly, Precise }

/** What has to be in place before tracking can start: permissions and the system's location switch. */
interface LocationPrerequisites {
    fun locationAccess(): LocationAccess

    /** Always true below Android 13, where no runtime permission exists. */
    fun notificationsGranted(): Boolean

    /** Always true below Android 10, where no runtime permission exists. Tracking works without it, minus activity estimates. */
    fun activityRecognitionGranted(): Boolean

    /** Whether location is switched on in the system settings. */
    fun isLocationEnabled(): Boolean
}
