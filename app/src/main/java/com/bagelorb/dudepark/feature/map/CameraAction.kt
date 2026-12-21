package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.settings.TimeFilter

/** What to do with the camera when features arrive. */
enum class CameraAction { Keep, ShowDefault, Fit }

/**
 * The camera is fitted once per time filter, to the first features of its window with fixes ([fittedFor] is the filter it was last
 * fitted for), so panning isn't undone by new fixes. A window without fixes leaves the camera where it is, except that the very first
 * view ([cameraSet] false) shows the default.
 */
fun cameraAction(fittedFor: TimeFilter?, time: TimeFilter, camera: CameraTarget, cameraSet: Boolean): CameraAction = when {
    fittedFor == time -> CameraAction.Keep
    camera != CameraTarget.Default -> CameraAction.Fit
    !cameraSet -> CameraAction.ShowDefault
    else -> CameraAction.Keep
}
