package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.pictures.PictureFormat
import com.bagelorb.dudepark.core.pictures.PictureReader
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class VehicleViewModelTest {
    private val day = ParkingDay()
    private val photo = Picture(byteArrayOf(1, 2, 3))
    private val formats = mutableListOf<PictureFormat>()
    private val pictures = PictureReader { uri, format ->
        formats += format
        photo.takeIf { uri == "content://photo" }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(pinId: Long = 1) = VehicleViewModel(pinId, day.finder, day.vehicleActions, pictures, day.settings)
        .also { backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} } }

    @Test
    fun aPinWithoutAVehicleLooksAsTheSettingsSayAndMakesNoneByBeingLookedAt() = runTest {
        day.addPin()

        assertEquals(VehicleUiState("", PinLook(PinIcon.CAR, PinColor.BLUE, isGuess = true)), watched().uiState.value)
        assertEquals(0, day.vehicles.stored.size)
    }

    @Test
    fun everyChoiceIsStoredAtOnceInOneVehicle() = runTest {
        day.addPin()
        val vm = watched()

        vm.rename("Volvo ")
        vm.setPlate("AB-123-C ")
        vm.chooseIcon(PinIcon.VAN)
        vm.chooseColor(PinColor.RED)
        vm.usePicture("content://photo")

        assertEquals(VehicleUiState("Volvo", PinLook(PinIcon.VAN, PinColor.RED, photo), trackedId = 1, plate = "AB-123-C"), vm.uiState.value)
        assertEquals(1, day.vehicles.stored.size)
        assertEquals(listOf(PictureFormat(maxPixels = 256, quality = 85, isSquare = true)), formats)
    }

    @Test
    fun anEmptiedNumberPlateIsNone() = runTest {
        day.addPin()
        val vm = watched()
        vm.setPlate("AB-123-C")
        assertEquals("AB-123-C", day.vehicles.stored.single().plate)

        vm.setPlate(" ")

        assertEquals(null, day.vehicles.stored.single().plate)
    }

    @Test
    fun aPictureStillBeingReadWhenTheScreenIsLeftIsStored() = runTest {
        day.addPin()
        val isRead = CompletableDeferred<Unit>()
        val slow = PictureReader { _, _ ->
            isRead.await()
            photo
        }
        val vm = VehicleViewModel(1, day.finder, day.vehicleActions, slow, day.settings)
        vm.usePicture("content://photo")

        vm.viewModelScope.cancel()
        isRead.complete(Unit)

        assertEquals(photo, day.vehicles.stored.single().picture)
    }

    @Test
    fun choosingALogoOrRemovingThePictureShowsTheLogoAgain() = runTest {
        day.addPin()
        val vm = watched()
        vm.usePicture("content://photo")
        vm.chooseIcon(PinIcon.STAR)
        assertEquals(PinLook(PinIcon.STAR, PinColor.BLUE), vm.uiState.value?.look)

        vm.usePicture("content://photo")
        vm.removePicture()

        assertEquals(PinLook(PinIcon.STAR, PinColor.BLUE), vm.uiState.value?.look)
    }

    @Test
    fun aPictureThatCannotBeReadIsSaidAndChangesNothing() = runTest {
        day.addPin()
        val vm = watched()

        vm.usePicture("content://gone")

        assertEquals(VehicleUiState("", PinLook(PinIcon.CAR, PinColor.BLUE, isGuess = true), isPictureRefused = true), vm.uiState.value)
    }

    @Test
    fun aPinThatIsNotThereHasNothingToChange() = runTest {
        assertEquals(null, watched(pinId = 5).uiState.value)
    }

    @Test
    fun aTrackedVehicleCanBeRemovedAndIsThenNotToEdit() = runTest {
        day.addPin()
        val vm = watched()
        vm.remove()
        assertEquals("no trace", 0, day.vehicles.stored.count { it.isFormer })
        vm.rename("Volvo")

        vm.remove()

        assertEquals(listOf("Volvo" to true), day.vehicles.stored.map { it.name to it.isFormer })
        assertEquals(null, vm.uiState.value)
    }
}
