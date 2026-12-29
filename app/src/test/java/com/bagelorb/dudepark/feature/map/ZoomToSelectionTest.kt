package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ZoomToSelectionTest {
    private val points = listOf(loc(0, 52.0), loc(100, 52.1), loc(200, 52.2))

    @Test
    fun theCameraFitsTheSelectedPartOfTheTrack() {
        val target = selectionCamera(points, Selection(0, 100_000, SelectionKind.RANGE))

        assertEquals(CameraTarget.Fit(52.0, 5.0, 52.1, 5.0), target)
    }

    @Test
    fun aMomentIsOnePlace() {
        assertEquals(CameraTarget.Single(GeoPoint(52.1, 5.0)), selectionCamera(points, Selection(100_000, 100_000, SelectionKind.LOC)))
    }

    @Test
    fun aSelectionOutsideTheTrackLeavesTheCameraAlone() {
        assertNull(selectionCamera(points, Selection(900_000, 901_000, SelectionKind.RANGE)))
    }
}
