package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** Where the camera centres while the action sheet lies over the bottom of the map. Pixels, with y downwards. */
@Category(TestKind.Logic::class)
class CameraPaddingTest {
    private fun cover(mapHeight: Float) = sheetCover(mapHeight, maxSheet = 240f, gap = 48f, minSheet = 120f)

    @Test
    fun aTallMapGivesTheSheetItsFullHeightAboveTheGap() {
        assertEquals(SheetCover(sheetHeight = 240f, gap = 48f), cover(800f))
    }

    @Test
    fun theSheetAndItsGapCoverAtMostHalfTheMap() {
        assertEquals(SheetCover(sheetHeight = 202f, gap = 48f), cover(500f))
    }

    @Test
    fun aShortMapGivesUpTheGapBeforeTheSheet() {
        assertEquals(SheetCover(sheetHeight = 120f, gap = 20f), cover(280f))
        assertEquals(SheetCover(sheetHeight = 80f, gap = 0f), cover(160f))
        assertEquals(SheetCover(sheetHeight = 0f, gap = 0f), cover(0f))
    }

    @Test
    fun theCameraIsPaddedOnlyWhileTheSheetIsOpen() {
        assertEquals(250f, cameraBottomPadding(sheetOpen = true, cover(500f)))
        assertEquals(0f, cameraBottomPadding(sheetOpen = false, cover(500f)))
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
