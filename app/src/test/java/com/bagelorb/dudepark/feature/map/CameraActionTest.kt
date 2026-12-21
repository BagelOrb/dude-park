package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.settings.TimeFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraActionTest {
    private val fit = CameraTarget.Fit(1.0, 2.0, 3.0, 4.0)

    @Test
    fun theFirstFeaturesWithFixesFitTheCamera() {
        assertEquals(CameraAction.Fit, cameraAction(null, TimeFilter.All, fit, cameraSet = false))
    }

    @Test
    fun newFixesInTheSameWindowLeaveTheCameraAlone() {
        assertEquals(CameraAction.Keep, cameraAction(TimeFilter.All, TimeFilter.All, fit, cameraSet = true))
    }

    @Test
    fun aChangedTimeFilterFitsAgain() {
        assertEquals(CameraAction.Fit, cameraAction(TimeFilter.All, TimeFilter.Today, fit, cameraSet = true))
    }

    @Test
    fun aChangedTimeFilterWithoutFixesKeepsTheCamera() {
        assertEquals(CameraAction.Keep, cameraAction(TimeFilter.All, TimeFilter.Today, CameraTarget.Default, cameraSet = true))
    }

    @Test
    fun anEmptyLogShowsTheDefaultViewOnce() {
        assertEquals(CameraAction.ShowDefault, cameraAction(null, TimeFilter.Last24Hours, CameraTarget.Default, cameraSet = false))
    }

    @Test
    fun aFixAfterAnEmptyWindowFitsTheCamera() {
        assertEquals(CameraAction.Fit, cameraAction(null, TimeFilter.Last24Hours, fit, cameraSet = true))
    }
}
