package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.location.LocationPrerequisites

/** Permissions and system switches as the test wants them; change the vars between steps. */
class FakeLocationPrerequisites(
    var access: LocationAccess = LocationAccess.Precise,
    var notifications: Boolean = true,
    var locationEnabled: Boolean = true,
    var activityRecognition: Boolean = true,
    var backgroundLocation: Boolean = false,
) : LocationPrerequisites {
    override fun locationAccess() = access

    override fun notificationsGranted() = notifications

    override fun backgroundLocationGranted() = backgroundLocation

    override fun isLocationEnabled() = locationEnabled

    override fun activityRecognitionGranted() = activityRecognition
}
