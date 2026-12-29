package com.bagelorb.dudepark.feature.map.spots

import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.pictures.PictureFormat
import com.bagelorb.dudepark.core.pictures.PictureReader
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class DetailsViewModelTest {
    private val day = SpotDay()
    private val photo = Picture(byteArrayOf(1, 2))
    private var asked: PictureFormat? = null
    private val pictures = PictureReader { uri, format ->
        asked = format
        photo.takeIf { uri == "good" }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(source: SpotSource) = DetailsViewModel(source, day.details, pictures, day.settings)
        .also { backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} } }

    private suspend fun spot(source: SpotSource): ParkingSpot = checkNotNull(day.finder.spot(source).first())

    private suspend fun aPinAndAMark(): List<SpotSource> {
        day.addPin()
        return listOf(SpotSource.Pin(1), SpotSource.Mark(day.marks.add(day.clock.millis(), LatLon(53.0, 5.0), null).id))
    }

    @Test
    fun aPinAndAMarkAreMovedAndPutBack() = runTest {
        for (source in aPinAndAMark()) {
            val vm = watched(source)
            val before = spot(source).place
            vm.startMoving()
            assertTrue(vm.uiState.value.isMoving)

            vm.move(spot(source), Place(52.3, 5.3))

            assertEquals(Place(52.3, 5.3), spot(source).place)
            assertFalse(vm.uiState.value.isMoving)

            vm.undoMove(spot(source))

            assertEquals(before, spot(source).place)
            assertNull(vm.uiState.value.movedFrom)
        }
        assertNull("back is as if never moved", day.pins.stored.single().movedTo)
    }

    @Test
    fun aNoteIsStoredTrimmedAndAnEmptyOneIsNone() = runTest {
        for (source in aPinAndAMark()) {
            val vm = watched(source)

            vm.setNote("level 2 ")
            assertEquals("level 2", spot(source).note)

            vm.setNote(" ")
            assertNull(spot(source).note)
        }
    }

    @Test
    fun aPhotoIsStoredInTheSizeOfTheSettingsUntilItIsRemoved() = runTest {
        day.settings.set(SettingKeys.PINS_SPOT_PHOTO_PIXELS, 640)
        for (source in aPinAndAMark()) {
            val vm = watched(source)

            vm.usePhoto("good")
            assertEquals(photo, vm.uiState.value.photo)
            assertEquals(640 to false, asked?.maxPixels to asked?.isSquare)

            vm.removePhoto()
            assertNull(vm.uiState.value.photo)
        }
    }

    @Test
    fun aPhotoThatCannotBeReadLeavesTheOneThereWas() = runTest {
        day.addPin()
        day.photos.set(Photographed.Pin(1), photo)
        val vm = watched(SpotSource.Pin(1))

        vm.usePhoto("bad")

        assertEquals(DetailsUiState(photo, isPhotoRefused = true), vm.uiState.value)
    }

    @Test
    fun closedDetailsForgetWhatWasDoneInThem() = runTest {
        val source = aPinAndAMark().first()
        val vm = watched(source)
        vm.move(spot(source), Place(52.3, 5.3))
        vm.usePhoto("bad")
        assertTrue(vm.uiState.value.let { it.movedFrom != null && it.isPhotoRefused })

        vm.forget()

        assertEquals(DetailsUiState(), vm.uiState.value)
        assertEquals("the pin stays", Place(52.3, 5.3), spot(source).place)
    }
}
