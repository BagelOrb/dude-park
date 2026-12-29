package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.ClassCorrectionEntity
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.SettingsSnapshotEntity
import com.bagelorb.dudepark.core.database.SpotPhotoEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testBackupRestorer
import com.bagelorb.dudepark.domain.pins.StandsAt
import com.bagelorb.dudepark.domain.pins.placeVehicle
import com.bagelorb.dudepark.domain.pins.standsAt
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Restores real backup files into a real in-memory database. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class BackupRestorerTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), DudeParkDatabase::class.java)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var live: DudeParkDatabase
    private lateinit var locs: RoomLocRepository
    private lateinit var estimates: RoomActivityEstimateRepository
    private lateinit var restorer: BackupRestorer
    private val files = mutableMapOf<String, File>()
    private val cacheDir = File(context.cacheDir, "restore-test")

    @Before
    fun setUp() {
        live = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        locs = RoomLocRepository(live.locDao())
        estimates = RoomActivityEstimateRepository(live.activityEstimateDao())
        restorer = testBackupRestorer(context, live, { uri -> files.getValue(uri).inputStream() }, cacheDir)
    }

    @After
    fun tearDown() = live.close()

    private fun time(minute: Int) = Instant.parse("2026-01-01T10:00:00Z").plusSeconds(60L * minute)

    /** A backup file written by a real current-version database. */
    private fun backupFile(name: String, locTimes: List<Int>, estimateTimes: List<Int> = emptyList(), settings: SettingsSnapshotEntity? = null): String = runBlocking {
        val file = context.getDatabasePath(name)
        val db = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath).build()
        locTimes.forEach { RoomLocRepository(db.locDao()).save(aLoc(latitude = 50.0 + it, time = time(it))) }
        estimateTimes.forEach { RoomActivityEstimateRepository(db.activityEstimateDao()).save(ActivityEstimate(time(it), mapOf(ActivityType.STILL to 90))) }
        settings?.let { db.settingsSnapshotDao().upsert(it) }
        db.close()
        files[name] = file
        name
    }

    @Test
    fun locsAndEstimatesOfTheBackupAreAddedToTheLiveDatabase() = runBlocking {
        val result = restorer.restore(backupFile("b", locTimes = listOf(1, 2, 3), estimateTimes = listOf(1, 2)))

        assertEquals(RestoreResult.Restored(locsAdded = 3, locsSkipped = 0, estimatesAdded = 2, estimatesSkipped = 0), result)
        assertEquals(listOf(51.0, 52.0, 53.0), locs.observeAll().first().map { it.latitude })
        assertEquals(listOf(time(1), time(2)), estimates.observeAll().first().map { it.time })
    }

    @Test
    fun rowsWhoseTimeAlreadyExistsAreSkipped() = runBlocking {
        locs.save(aLoc(latitude = 1.0, time = time(2)))
        estimates.save(ActivityEstimate(time(1), mapOf(ActivityType.WALKING to 50)))

        val result = restorer.restore(backupFile("b", locTimes = listOf(1, 2, 3), estimateTimes = listOf(1, 2)))

        assertEquals(RestoreResult.Restored(locsAdded = 2, locsSkipped = 1, estimatesAdded = 1, estimatesSkipped = 1), result)
        assertEquals(listOf(51.0, 1.0, 53.0), locs.observeAll().first().map { it.latitude })
    }

    @Test
    fun restoringTheSameBackupTwiceAddsNothingTheSecondTime() = runBlocking {
        val uri = backupFile("b", locTimes = listOf(1, 2), estimateTimes = listOf(1))
        restorer.restore(uri)

        val second = restorer.restore(uri)

        assertEquals(RestoreResult.Restored(locsAdded = 0, locsSkipped = 2, estimatesAdded = 0, estimatesSkipped = 1), second)
        assertEquals(2, locs.observeAll().first().size)
    }

    @Test
    fun theExtraTextOfALocIsRestoredAsItIsKeysOfANewerAppIncluded() = runBlocking {
        val text = """{"speedAccuracy":0.5,"of a newer app":[1, 2]}"""
        val name = backupFile("extra", locTimes = emptyList())
        val db = Room.databaseBuilder(context, DudeParkDatabase::class.java, files.getValue(name).absolutePath).build()
        db.locDao().insert(aLoc(time = time(1)).toEntity().copy(extra = text))
        db.close()

        restorer.restore(name)

        assertEquals(text, live.locDao().getAll().single().extra)
    }

    @Test
    fun aVersion1BackupIsMigratedAndItsLocsAreAdded() = runBlocking {
        val name = "v1-backup"
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO location_fix (latitude, longitude, accuracy_meters, altitude_meters, speed_mps, bearing_degrees, time_millis, provider) " +
                    "VALUES (52.5, 4.5, 3.0, NULL, NULL, NULL, ${time(5).toEpochMilli()}, 'fused')",
            )
        }
        files[name] = context.getDatabasePath(name)

        val result = restorer.restore(name)

        assertEquals(RestoreResult.Restored(locsAdded = 1, locsSkipped = 0, estimatesAdded = 0, estimatesSkipped = 0), result)
        assertEquals(52.5, locs.observeAll().first().single().latitude, 0.0)
    }

    @Test
    fun aBackupWithANewerVersionIsRefusedAndNothingIsAdded() = runBlocking {
        val file = context.getDatabasePath("future")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.version = DudeParkDatabase.VERSION + 1 }
        files["future"] = file

        val result = restorer.restore("future")

        assertEquals(RestoreResult.TooNew(fileVersion = DudeParkDatabase.VERSION + 1, appVersion = DudeParkDatabase.VERSION), result)
        assertTrue(locs.observeAll().first().isEmpty())
    }

    @Test
    fun aFileThatIsNotADatabaseGivesAnErrorWithoutCrashing() = runBlocking {
        files["text"] = File(context.cacheDir, "not-a-db.txt").apply { writeText("this is not a sqlite database, just some text ".repeat(50)) }

        assertEquals(RestoreResult.Unreadable, restorer.restore("text"))
    }

    @Test
    fun aDatabaseThatIsNotADudeParkBackupGivesAnErrorWithoutCrashing() = runBlocking {
        val file = context.getDatabasePath("other")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE note (text TEXT)")
            it.version = 1
        }
        files["other"] = file

        assertEquals(RestoreResult.Unreadable, restorer.restore("other"))
    }

    @Test
    fun theCacheCopyIsGoneAfterASuccessfulRestore() = runBlocking {
        restorer.restore(backupFile("b", locTimes = listOf(1)))

        assertEquals(emptyList<String>(), cacheDir.list()?.toList().orEmpty())
    }

    @Test
    fun theCacheCopyIsGoneAfterAnUnreadableFile() = runBlocking {
        files["text"] = File(context.cacheDir, "not-a-db.txt").apply { writeText("not a database ".repeat(50)) }
        restorer.restore("text")

        assertEquals(emptyList<String>(), cacheDir.list()?.toList().orEmpty())
    }

    @Test
    fun aFailureInTheLiveDatabaseIsNotReportedAsAnUnreadableFile() = runBlocking {
        val uri = backupFile("b", locTimes = listOf(1))
        live.close()

        assertEquals(RestoreResult.Failed, restorer.restore(uri))
    }

    @Test
    fun aUriThatCannotBeOpenedGivesAnError() = runBlocking {
        assertEquals(RestoreResult.Unreadable, testBackupRestorer(context, live, { error("gone") }, File(context.cacheDir, "r")).restore("x"))
    }

    private fun label(from: Int, to: Int, cls: String = "VEHICLE", note: String? = "n") =
        LabelEntity(0, time(from).toEpochMilli(), time(to).toEpochMilli(), cls, note, 11, 22)

    private fun mark(minute: Int, lat: Double) = ParkingMark(0, time(minute).toEpochMilli(), lat, 4.0, null, 33)

    private fun pin(minute: Int, transport: Transport = Transport.VEHICLE, removedMillis: Long? = null) =
        ParkPin(0, time(minute).toEpochMilli(), 50.0, 4.0, transport, 44, removedMillis?.let { PinRemoval(it, PinRemoval.By.TRIP) })

    /** A backup file with labels, parking marks and park pins, written the way the app would (so ids start at 1). */
    private fun backupWith(name: String, labels: List<LabelEntity>, marks: List<ParkingMark>, pins: List<ParkPin> = emptyList(), vehicles: List<Vehicle> = emptyList(), photos: List<SpotPhotoEntity> = emptyList()): String = runBlocking {
        val file = context.getDatabasePath(name)
        val db = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath).build()
        db.labelDao().insertAll(labels.mapIndexed { index, label -> label.copy(id = index + 1L) })
        db.parkingMarkDao().insertAll(marks.map { it.toEntity() })
        db.parkPinDao().insertAll(pins.map { it.toEntity() })
        vehicles.forEach { db.vehicleDao().insert(it.toEntity()) }
        photos.forEach { db.spotPhotoDao().put(it) }
        db.close()
        files[name] = file
        name
    }

    private val liveLabels get() = runBlocking { live.labelDao().getAll() }

    @Test
    fun theLabelsOfTheBackupAreKeptAsTheyAreAndParkingMarksAreAdded() = runBlocking {
        val labels = listOf(label(0, 10), label(20, 30, "STILL", note = null))

        val result = restorer.restore(backupWith("b", labels, listOf(mark(5, 50.0))))

        assertEquals(RestoreResult.Restored(0, 0, 0, 0, marksAdded = 1, marksSkipped = 0), result)
        assertEquals(labels, liveLabels.map { it.copy(id = 0) })
        assertEquals(listOf(50.0), RoomParkingMarkRepository(live.parkingMarkDao(), TestClock()).observeBetween(TimeWindow(null, null)).first().map { it.latitude })
    }

    @Test
    fun aLabelOverlappingALiveOneIsAddedUnclipped() = runBlocking {
        live.labelDao().insertAll(listOf(label(10, 20, "STILL")))

        restorer.restore(backupWith("b", listOf(label(0, 15), label(10, 20, "VEHICLE")), emptyList()))

        assertEquals(
            listOf(Triple(0, 15, "VEHICLE"), Triple(10, 20, "STILL"), Triple(10, 20, "VEHICLE")).map { (from, to, cls) -> label(from, to, cls) },
            liveLabels.map { it.copy(id = 0) }.sortedWith(compareBy({ it.startMillis }, { it.labelClass })),
        )
    }

    @Test
    fun aLabelWithTheSameStartEndAndClassIsAlreadyThere() = runBlocking {
        live.labelDao().insertAll(listOf(label(10, 20, "STILL", note = "mine")))

        restorer.restore(backupWith("b", listOf(label(10, 20, "STILL", note = "old")), emptyList()))

        assertEquals(listOf("mine"), liveLabels.map { it.note })
    }

    @Test
    fun restoringTheSameBackupTwiceAddsNoLabelsOrMarksTheSecondTime() = runBlocking {
        val uri = backupWith("b", listOf(label(0, 10), label(0, 10)), listOf(mark(5, 50.0)))
        restorer.restore(uri)

        val second = restorer.restore(uri)

        assertEquals(RestoreResult.Restored(0, 0, 0, 0, marksAdded = 0, marksSkipped = 1), second)
        assertEquals(1, liveLabels.size)
    }

    private val livePins get() = runBlocking { live.parkPinDao().getAll().map { it.toModel(liveVehicles.associateBy { vehicle -> vehicle.id }) } }

    private val liveVehicles get() = runBlocking { live.vehicleDao().getAll().map { it.toModel() } }

    @Test
    fun parkPinsOfTheBackupAreAddedTheRemovedOnesToo() = runBlocking {
        val pins = listOf(pin(0, removedMillis = 77), pin(5), pin(5, Transport.BICYCLE))
        val result = restorer.restore(backupWith("b", emptyList(), emptyList(), pins))

        assertEquals(RestoreResult.Restored(0, 0, 0, 0, pinsAdded = 3, pinsSkipped = 0), result)
        assertEquals(pins, livePins.map { it.copy(id = 0) })
    }

    /** It left there and went on twice, and then the user said that it stands there again. */
    @Test
    fun aVehicleSetWhereItHadLeftFromStandsThereAfterARestoreToo() = runBlocking {
        val volvo = Vehicle(1, Transport.VEHICLE, createdMillis = 5, name = "Volvo")
        val pins = listOf(pin(0, removedMillis = 77), pin(80, removedMillis = 90), pin(95)).mapIndexed { i, pin -> pin.copy(id = i + 1L, vehicle = volvo) }
        val at = pins.first().let { StandsAt(it.timeMillis, it.standsAt, it, isFound = true) }
        val changed = placeVehicle(pins, volvo, at, nearMeters = 100.0, nowMillis = 200)
        val now = pins.filter { pin -> changed.none { it.id == pin.id } } + changed

        restorer.restore(backupWith("b", emptyList(), emptyList(), now, listOf(volvo)))

        assertEquals(now.filter { it.removal == null }, livePins.filter { it.removal == null }.map { it.copy(id = 0) })
    }

    @Test
    fun aRestoredPinKeepsItsVehicleAlsoWhenThatHasAnotherIdHere() = runBlocking {
        val bike = Vehicle(1, Transport.BICYCLE, createdMillis = 9, name = "Gazelle")
        val volvo = Vehicle(1, Transport.VEHICLE, createdMillis = 5, name = "Volvo", picture = Picture(byteArrayOf(1, 2)), plate = "AB-123-C")
        live.vehicleDao().insert(bike.toEntity())
        val name = backupWith("b", emptyList(), emptyList(), listOf(pin(0).copy(vehicle = volvo), pin(5)), listOf(volvo))

        restorer.restore(name)
        restorer.restore(name) // a second time adds nothing

        assertEquals(listOf(bike, volvo.copy(id = 2)), liveVehicles)
        assertEquals(listOf("Volvo", null), livePins.map { it.vehicle?.name })
    }

    @Test
    fun aFormerVehicleKeepsItsNameInTheHistory() = runBlocking {
        val rental = Vehicle(1, Transport.VEHICLE, createdMillis = 5, name = "Rental", isTracked = false)

        restorer.restore(backupWith("b", emptyList(), emptyList(), listOf(pin(0, removedMillis = 77).copy(vehicle = rental)), listOf(rental)))

        assertEquals(listOf(rental), livePins.map { it.vehicle })
    }

    private fun livePhoto(kind: String, id: Long) = runBlocking { live.spotPhotoDao().get(kind, id)?.toList() }

    @Test
    fun placeNoteAndPhotoComeBackAlsoOnAParkingThatIsHereUnderAnotherIdWithoutThem() = runBlocking {
        live.parkPinDao().insertAll(listOf(pin(9), pin(0)).map { it.toEntity() })
        live.parkingMarkDao().insertAll(listOf(mark(9, 50.0), mark(5, 50.0)).map { it.toEntity() })
        val pins = listOf(pin(0).copy(movedTo = LatLon(51.0, 4.0, 7f), note = "row C", saidMillis = 99), pin(3).copy(note = "row D"))
        val photos = listOf(SpotPhotoEntity("PIN", 1, byteArrayOf(1)), SpotPhotoEntity("PIN", 2, byteArrayOf(2)), SpotPhotoEntity("MARK", 1, byteArrayOf(3)))
        val name = backupWith("b", emptyList(), listOf(mark(5, 50.0).copy(note = "level 2")), pins, photos = photos)

        restorer.restore(name)
        restorer.restore(name) // a second time adds nothing

        assertEquals(listOf(null to null, LatLon(51.0, 4.0, 7f) to "row C", null to "row D"), livePins.sortedBy { it.id }.map { it.movedTo to it.note })
        assertEquals("no trip from before the move takes it", 99L, livePins.first { it.movedTo != null }.saidMillis)
        assertEquals(listOf(null, "level 2"), runBlocking { live.parkingMarkDao().getAll() }.sortedBy { it.id }.map { it.note })
        assertEquals(listOf(null, listOf<Byte>(1), listOf<Byte>(2)), listOf(1L, 2L, 3L).map { livePhoto("PIN", it) })
        assertEquals(listOf(null, listOf<Byte>(3)), listOf(1L, 2L).map { livePhoto("MARK", it) })
    }

    @Test
    fun aParkingKeepsTheNoteThePhotoAndThePlaceItGotSinceTheBackup() = runBlocking {
        live.parkPinDao().insertAll(listOf(pin(0).copy(note = "new", movedTo = LatLon(52.0, 4.0)).toEntity()))
        live.parkingMarkDao().insertAll(listOf(mark(5, 51.0).copy(note = "new").toEntity()))
        live.spotPhotoDao().put(SpotPhotoEntity("PIN", 1, byteArrayOf(9)))

        restorer.restore(backupWith("b", emptyList(), listOf(mark(5, 50.0).copy(note = "old")), listOf(pin(0).copy(note = "old", movedTo = LatLon(51.0, 4.0, 7f))), photos = listOf(SpotPhotoEntity("PIN", 1, byteArrayOf(1)))))

        assertEquals("new" to LatLon(52.0, 4.0), livePins.single().let { it.note to it.movedTo })
        assertEquals("moved since, not another one", "new" to 51.0, runBlocking { live.parkingMarkDao().getAll() }.single().let { it.note to it.lat })
        assertEquals(listOf<Byte>(9), livePhoto("PIN", 1))
    }

    @Test
    fun aNewerBackupTellsTheVehicleOfAPinThatIsHereWithoutOne() = runBlocking {
        val volvo = Vehicle(1, Transport.VEHICLE, createdMillis = 5, name = "Volvo")
        restorer.restore(backupWith("old", emptyList(), emptyList(), listOf(pin(0))))

        restorer.restore(backupWith("new", emptyList(), emptyList(), listOf(pin(0).copy(vehicle = volvo)), listOf(volvo)))

        assertEquals(listOf("Volvo"), livePins.map { it.vehicle?.name })
    }

    @Test
    fun whatTheUserSaidNothingAboutIsLinkedAnewWithThePinsOfTheBackup() = runBlocking {
        val unknown = Vehicle(1, Transport.VEHICLE, createdMillis = 5, isTracked = false)
        live.vehicleDao().insert(unknown.toEntity())
        live.parkPinDao().insertAll(listOf(pin(5).copy(vehicle = unknown).toEntity()))
        val volvo = Vehicle(1, Transport.VEHICLE, createdMillis = 5, name = "Volvo")
        val other = Vehicle(2, Transport.VEHICLE, createdMillis = 6, isTracked = false)

        restorer.restore(backupWith("b", emptyList(), emptyList(), listOf(pin(0).copy(vehicle = other), pin(5).copy(vehicle = volvo)), listOf(volvo, other)))

        assertEquals(listOf("Volvo"), liveVehicles.map { it.name })
        assertEquals(listOf(null, "Volvo"), livePins.map { it.vehicle?.name })
    }

    @Test
    fun aVehicleThatIsHereAlreadyKeepsWhatWasChosenSinceTheBackup() = runBlocking {
        val volvo = Vehicle(1, Transport.VEHICLE, createdMillis = 5, name = "Volvo")
        live.vehicleDao().insert(volvo.copy(name = "V60").toEntity())

        restorer.restore(backupWith("b", emptyList(), emptyList(), listOf(pin(0).copy(vehicle = volvo)), listOf(volvo)))

        assertEquals(listOf("V60"), livePins.map { it.vehicle?.name })
    }

    @Test
    fun aPinRemovedSinceTheBackupStaysRemoved() = runBlocking {
        live.parkPinDao().insertAll(listOf(pin(5, removedMillis = 99).toEntity()))

        val result = restorer.restore(backupWith("b", emptyList(), emptyList(), listOf(pin(5))))

        assertEquals(RestoreResult.Restored(0, 0, 0, 0, pinsAdded = 0, pinsSkipped = 1), result)
        assertEquals(listOf(99L), livePins.map { it.removal?.atMillis })
    }

    @Test
    fun onlyASuccessfulRestoreIsAnnounced() = runBlocking {
        var announced = 0
        val announcing = testBackupRestorer(context, live, { uri -> files.getValue(uri).inputStream() }, cacheDir, onRestored = { announced++ })
        files["text"] = File(context.cacheDir, "not-a-db.txt").apply { writeText("not a database ".repeat(50)) }

        announcing.restore("text")
        assertEquals(0, announced)
        announcing.restore(backupFile("b", locTimes = listOf(1)))
        assertEquals(1, announced)
    }

    @Test
    fun theSettingsOfTheBackupAreCarriedInTheResult() = runBlocking {
        val saved = Instant.parse("2026-12-20T08:00:00Z")
        val json = """{"version":2,"values":{"detection.maxGapMinutes":9}}"""

        val result = restorer.restore(backupFile("b", locTimes = listOf(1), settings = SettingsSnapshotEntity(json = json, savedAt = saved.toEpochMilli())))

        assertEquals(SettingsSnapshot(json, saved), (result as RestoreResult.Restored).settings)
    }

    @Test
    fun theBackupsSettingsRowIsNeverCopiedIntoTheLiveDatabase() = runBlocking {
        restorer.restore(backupFile("b", locTimes = listOf(1), settings = SettingsSnapshotEntity(json = "{}", savedAt = 5)))

        assertNull(live.settingsSnapshotDao().get())
    }

    @Test
    fun aBackupFromBeforeTheSettingsTableCarriesNoSettings() = runBlocking {
        val name = "v2-backup"
        helper.createDatabase(name, 2).use { db ->
            db.execSQL(
                "INSERT INTO location_fix (latitude, longitude, accuracy_meters, altitude_meters, speed_mps, bearing_degrees, time_millis, provider) " +
                    "VALUES (52.5, 4.5, 3.0, NULL, NULL, NULL, ${time(5).toEpochMilli()}, 'fused')",
            )
        }
        files[name] = context.getDatabasePath(name)

        val result = restorer.restore(name)

        assertEquals(RestoreResult.Restored(locsAdded = 1, locsSkipped = 0, estimatesAdded = 0, estimatesSkipped = 0, settings = null), result)
    }

    @Test
    fun aBackupWithoutASettingsRowCarriesNoSettings() = runBlocking {
        val result = restorer.restore(backupFile("b", locTimes = listOf(1)))

        assertNull((result as RestoreResult.Restored).settings)
    }

    @Test
    fun whyARestoreFailedIsLogged() = runBlocking {
        val logged = mutableListOf<String>()
        val uri = backupFile("b", locTimes = listOf(1))
        val logging = testBackupRestorer(context, live, { error("gone") }, File(context.cacheDir, "r"), log = { message, _ -> logged += message })
        val merging = testBackupRestorer(context, live, { files.getValue(it).inputStream() }, cacheDir, log = { message, _ -> logged += message })

        logging.restore("x")
        live.close()
        merging.restore(uri)

        assertEquals(listOf("Reading the backup file failed", "Adding the backup to the database failed"), logged)
    }

    @Test
    fun classCorrectionsAreAddedOnceAndKeepWhenTheyWereMade() = runBlocking {
        val file = context.getDatabasePath("corrections")
        val stored = listOf(ClassCorrectionEntity(1, 10, 20, "VEHICLE", 5), ClassCorrectionEntity(2, 30, 40, "ON_FOOT", 6))
        Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath).build().apply { classCorrectionDao().insertAll(stored) }.close()
        files["corrections"] = file
        live.classCorrectionDao().insert(stored.last().copy(id = 0))

        repeat(2) { restorer.restore("corrections") }

        assertEquals(stored.map { it.copy(id = 0) }, live.classCorrectionDao().getAll().map { it.copy(id = 0) })
    }
}
