package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Permissions and system switches as the test wants them; change the vars between steps. */
class FakeLocationPrerequisites(
    var access: LocationAccess = LocationAccess.Precise,
    var notifications: Boolean = true,
    locationEnabled: Boolean = true,
    var activityRecognition: Boolean = true,
    var backgroundLocation: Boolean = false,
    var restricted: Boolean? = false,
) : LocationPrerequisites {
    private val locationSwitch = MutableStateFlow(locationEnabled)
    var locationEnabled by locationSwitch::value

    override fun locationAccess() = access

    override fun notificationsGranted() = notifications

    override fun backgroundLocationGranted() = backgroundLocation

    override fun backgroundRestricted() = restricted

    override fun isLocationEnabled() = locationEnabled

    override fun observeLocationEnabled(): Flow<Boolean> = locationSwitch

    override fun activityRecognitionGranted() = activityRecognition
}
