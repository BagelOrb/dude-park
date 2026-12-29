package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** Where the camera centres while the action sheet lies over the bottom of the map. Pixels, with y downwards. */
@Category(TestKind.Logic::class)
class CameraPaddingTest {
    @Test
    fun aTallMapGivesTheSheetItsFullHeight() {
        assertEquals(240f, maxSheetHeight(mapHeight = 800f, wanted = 240f))
    }

    @Test
    fun theSheetCoversAtMostHalfTheMap() {
        assertEquals(200f, maxSheetHeight(mapHeight = 400f, wanted = 240f))
        assertEquals(0f, maxSheetHeight(mapHeight = 0f, wanted = 240f))
    }

    @Test
    fun theCameraIsPaddedByTheSheetAloneAndOnlyWhileItIsOpen() {
        assertEquals(240f, cameraBottomPadding(sheetOpen = true, sheetHeight = 240f))
        assertEquals(0f, cameraBottomPadding(sheetOpen = false, sheetHeight = 240f))
    }

    @Test
    fun theCentreIsInTheMiddleOfWhatIsNotCovered() {
        assertEquals(250f, centreY(500f, bottomPadding = 0f))
        assertEquals(125f, centreY(500f, bottomPadding = 250f))
    }

    @Test
    fun aFitKeepsItsMarginOnlyWhereThereIsRoomForIt() {
        assertEquals(120, fitMargin(1080f, 1500f, bottomPadding = 600f, wanted = 120))
        assertEquals(50, fitMargin(1080f, 400f, bottomPadding = 200f, wanted = 120))
        assertEquals(0, fitMargin(1080f, 200f, bottomPadding = 288f, wanted = 120))
    }

    private fun shift(y: Float, mapHeight: Float = 1000f, covered: Float = 300f, topCovered: Float = 200f) =
        tapShift(y, mapHeight, covered, topCovered, margin = 50f)

    @Test
    fun aPlaceInTheClearIsLeftAlone() {
        assertEquals(0f, shift(400f))
        assertEquals(0f, shift(250f))
        assertEquals(0f, shift(650f))
    }

    @Test
    fun aPlaceUnderTheSheetOrJustAboveItIsLiftedAMarginClear() {
        assertEquals(300f, shift(950f))
        assertEquals(50f, shift(700f))
    }

    @Test
    fun aPlaceUnderTheTopCardIsMovedAMarginBelowIt() {
        assertEquals(-150f, shift(100f))
    }

    @Test
    fun withoutRoomBetweenCardAndSheetThePlaceGoesToTheMiddleAboveTheSheet() {
        assertEquals(300f, shift(400f, mapHeight = 400f, covered = 200f, topCovered = 180f))
    }

    @Test
    fun aMapThatIsCoveredAltogetherIsNotMoved() {
        assertEquals(0f, shift(100f, mapHeight = 200f, covered = 288f))
        assertEquals(0f, shift(100f, mapHeight = 200f, covered = 200f))
    }
}
