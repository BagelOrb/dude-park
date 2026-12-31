package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class AboutRowsTest {
    private val texts = AboutTexts(
        missing = "—", never = "never", none = "none", available = "available", noPlayServices = "no-play-services", notGranted = "not-granted",
        precise = "precise", approximate = "approximate", denied = "denied", granted = "granted", allowed = "allowed",
        restricted = "restricted",
    )

    private val data = AboutData(
        version = AppVersion(name = "0.2-abc1234", code = 123456, databaseVersion = 2, commit = "abc1234"),
        settingsVersion = 1,
        installId = "0a1b2c3d-4e5f-6789-abcd-ef0123456789",
        deviceModel = "Pixel 9",
        androidRelease = "15",
        apiLevel = 35,
        playServicesVersion = "24.30.12",
        activityRecognition = ActivityRecognitionStatus.Available,
        maplibreVersion = "13.8.0",
        tilesHost = "tiles.openfreemap.org",
        permissions = PermissionStates(
            LocationAccess.Precise, backgroundLocation = false, notifications = true, activityRecognition = true, backgroundRestricted = false,
        ),
        locCount = 1234,
        estimateCount = 56,
        parkingMarkCount = 3,
        oldestLoc = Instant.parse("2026-03-05T23:30:00Z"),
        databaseSizeBytes = 1_572_864,
        lastBackupAt = Instant.parse("2026-03-06T14:02:59Z"),
        lastFullBackupAt = Instant.parse("2026-03-05T09:30:00Z"),
        importedFile = "failure.json",
    )

    private fun rows(d: AboutData = data, zone: ZoneOffset = ZoneOffset.UTC) = AboutRows.build(d, texts, zone)

    private fun value(label: Int, d: AboutData = data): String =
        rows(d).flatMap { it.rows }.single { it.label == label }.value

    @Test
    fun rowsAreInThreeGroupsInTheSpecifiedOrder() {
        assertEquals(
            listOf(
                R.string.about_group_app to listOf(
                    R.string.about_version_name, R.string.about_version_code, R.string.about_commit, R.string.about_database_version,
                    R.string.about_settings_version, R.string.about_install_id,
                ),
                R.string.about_group_environment to listOf(
                    R.string.about_device_model, R.string.about_android_version, R.string.about_play_services_version,
                    R.string.about_activity_recognition, R.string.about_maplibre_version, R.string.about_tiles_host,
                ),
                R.string.about_group_permissions to listOf(
                    R.string.about_permission_location, R.string.about_permission_background_location,
                    R.string.about_permission_notifications, R.string.about_permission_activity,
                    R.string.about_background_use,
                ),
                R.string.about_group_data to listOf(
                    R.string.about_locs, R.string.about_activity_estimates, R.string.about_parking_marks, R.string.about_oldest_loc,
                    R.string.about_database_size, R.string.about_last_backup, R.string.about_last_full_backup,
                    R.string.about_imported_file,
                ),
            ),
            rows().map { group -> group.title to group.rows.map { it.label } },
        )
    }

    @Test
    fun appRowsShowVersionsAndTheFirstEightCharactersOfTheInstallId() {
        assertEquals("0.2-abc1234", value(R.string.about_version_name))
        assertEquals("123456", value(R.string.about_version_code))
        assertEquals("abc1234", value(R.string.about_commit))
        assertEquals("2", value(R.string.about_database_version))
        assertEquals("1", value(R.string.about_settings_version))
        assertEquals("0a1b2c3d", value(R.string.about_install_id))
    }

    @Test
    fun androidVersionShowsTheReleaseAndApiLevel() {
        assertEquals("15 (API 35)", value(R.string.about_android_version))
    }

    @Test
    fun aMissingPlayServicesVersionShowsADash() {
        assertEquals("24.30.12", value(R.string.about_play_services_version))
        assertEquals("—", value(R.string.about_play_services_version, data.copy(playServicesVersion = null)))
    }

    @Test
    fun activityRecognitionShowsAvailableOrTheReason() {
        assertEquals("available", value(R.string.about_activity_recognition))
        assertEquals("no-play-services", value(R.string.about_activity_recognition, data.copy(activityRecognition = ActivityRecognitionStatus.NoPlayServices)))
        assertEquals("not-granted", value(R.string.about_activity_recognition, data.copy(activityRecognition = ActivityRecognitionStatus.NotGranted)))
    }

    @Test
    fun deviceAndMapRowsShowTheirStrings() {
        assertEquals("Pixel 9", value(R.string.about_device_model))
        assertEquals("13.8.0", value(R.string.about_maplibre_version))
        assertEquals("tiles.openfreemap.org", value(R.string.about_tiles_host))
    }

    @Test
    fun locationPermissionIsPreciseApproximateOrDenied() {
        fun location(access: LocationAccess) =
            value(R.string.about_permission_location, data.copy(permissions = data.permissions.copy(location = access)))
        assertEquals("precise", location(LocationAccess.Precise))
        assertEquals("approximate", location(LocationAccess.ApproximateOnly))
        assertEquals("denied", location(LocationAccess.None))
    }

    @Test
    fun otherPermissionsAreGrantedOrDenied() {
        assertEquals("denied", value(R.string.about_permission_background_location))
        assertEquals("granted", value(R.string.about_permission_notifications))
        assertEquals("granted", value(R.string.about_permission_activity))
    }

    @Test
    fun backgroundUseIsAllowedRestrictedOrUnknown() {
        assertEquals("allowed", value(R.string.about_background_use))
        fun backgroundUse(restricted: Boolean?) =
            value(R.string.about_background_use, data.copy(permissions = data.permissions.copy(backgroundRestricted = restricted)))
        assertEquals("restricted", backgroundUse(true))
        assertEquals("—", backgroundUse(null))
    }

    @Test
    fun dataRowsShowCountsDateAndSize() {
        assertEquals("1234", value(R.string.about_locs))
        assertEquals("56", value(R.string.about_activity_estimates))
        assertEquals("3", value(R.string.about_parking_marks))
        assertEquals("2026-03-05", value(R.string.about_oldest_loc))
        assertEquals("1.5 MB", value(R.string.about_database_size))
    }

    @Test
    fun theOldestLocDateIsInTheGivenTimeZone() {
        val plusTwo = rows(zone = ZoneOffset.ofHours(2)).flatMap { it.rows }.single { it.label == R.string.about_oldest_loc }
        assertEquals("2026-03-06", plusTwo.value)
    }

    @Test
    fun noLocsOrUnknownSizeShowADash() {
        val empty = data.copy(oldestLoc = null, databaseSizeBytes = null)
        assertEquals("—", value(R.string.about_oldest_loc, empty))
        assertEquals("—", value(R.string.about_database_size, empty))
    }

    @Test
    fun smallDatabaseSizesAreInBytesAndKilobytes() {
        assertEquals("512 B", value(R.string.about_database_size, data.copy(databaseSizeBytes = 512)))
        assertEquals("20.0 KB", value(R.string.about_database_size, data.copy(databaseSizeBytes = 20_480)))
    }

    @Test
    fun lastBackupShowsDateAndTimeOrNever() {
        assertEquals("2026-03-06 14:02", value(R.string.about_last_backup))
        assertEquals("2026-03-05 09:30", value(R.string.about_last_full_backup))
        assertEquals("never", value(R.string.about_last_backup, data.copy(lastBackupAt = null)))
    }

    @Test
    fun importedFileIsTheNameOfTheOpenExportOrNone() {
        assertEquals("failure.json", value(R.string.about_imported_file))
        assertEquals("none", value(R.string.about_imported_file, data.copy(importedFile = null)))
    }

    @Test
    fun plainTextHasOneLinePerRowUnderItsGroupTitle() {
        val groups = listOf(
            AboutGroup(R.string.about_group_app, listOf(AboutRow(R.string.about_commit, "abc1234"), AboutRow(R.string.about_install_id, "0a1b2c3d"))),
            AboutGroup(R.string.about_group_data, listOf(AboutRow(R.string.about_locs, "7"))),
        )
        val names = mapOf(
            R.string.about_group_app to "App", R.string.about_group_data to "Data",
            R.string.about_commit to "Commit", R.string.about_install_id to "Install ID", R.string.about_locs to "Locs",
        )

        assertEquals("App\nCommit: abc1234\nInstall ID: 0a1b2c3d\n\nData\nLocs: 7", AboutRows.toPlainText(groups) { names.getValue(it) })
    }
}
