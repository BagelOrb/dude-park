package com.bagelorb.dudepark.feature.account

import androidx.annotation.StringRes
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.model.AppVersion
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The current state of the permissions the app uses. Notifications are always true below Android 13,
 * activity recognition below Android 10 and background location below Android 10, where no runtime permission exists.
 * Not a permission, but lifted in the same place: whether the phone restricts the app in the background, null when unknown.
 */
data class PermissionStates(
    val location: LocationAccess,
    val backgroundLocation: Boolean,
    val notifications: Boolean,
    val activityRecognition: Boolean,
    val backgroundRestricted: Boolean?,
)

/** Whether activity estimates can be delivered; when not, the one reason. Without Play services is reported first. */
enum class ActivityRecognitionStatus { Available, NoPlayServices, NotGranted }

/** Everything the overview shows, as raw values; null means unknown. [AboutRows] turns it into text. */
data class AboutData(
    val version: AppVersion,
    val settingsVersion: Int,
    val installId: String,
    val deviceModel: String,
    val androidRelease: String,
    val apiLevel: Int,
    val playServicesVersion: String?,
    val activityRecognition: ActivityRecognitionStatus,
    val maplibreVersion: String,
    val tilesHost: String,
    val permissions: PermissionStates,
    val locCount: Int,
    val estimateCount: Int,
    val parkingMarkCount: Int,
    val oldestLoc: Instant?,
    val databaseSizeBytes: Long?,
    val lastBackupAt: Instant?,
    val lastFullBackupAt: Instant?,
    /** The file name of the export being viewed, or null while my own data is shown. */
    val importedFile: String?,
)

/** The words the values are made of, from `strings.xml` in the app. */
data class AboutTexts(
    val missing: String,
    val never: String,
    val none: String,
    val available: String,
    val noPlayServices: String,
    val notGranted: String,
    val precise: String,
    val approximate: String,
    val denied: String,
    val granted: String,
    val allowed: String,
    val restricted: String,
)

data class AboutRow(@param:StringRes val label: Int, val value: String)

data class AboutGroup(@param:StringRes val title: Int, val rows: List<AboutRow>)

/** Builds the rows of the About overview from [AboutData]: pure, so every formatting rule is unit-tested. */
object AboutRows {
    private const val INSTALL_ID_LENGTH = 8
    private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun build(data: AboutData, texts: AboutTexts, zone: ZoneId): List<AboutGroup> = listOf(
        appGroup(data),
        environmentGroup(data, texts),
        permissionsGroup(data.permissions, texts),
        dataGroup(data, texts, zone),
    )

    private fun appGroup(data: AboutData) = AboutGroup(
        R.string.about_group_app,
        listOf(
            AboutRow(R.string.about_version_name, data.version.name),
            AboutRow(R.string.about_version_code, data.version.code.toString()),
            AboutRow(R.string.about_commit, data.version.commit),
            AboutRow(R.string.about_database_version, data.version.databaseVersion.toString()),
            AboutRow(R.string.about_settings_version, data.settingsVersion.toString()),
            AboutRow(R.string.about_install_id, data.installId.take(INSTALL_ID_LENGTH)),
        ),
    )

    private fun environmentGroup(data: AboutData, texts: AboutTexts) = AboutGroup(
        R.string.about_group_environment,
        listOf(
            AboutRow(R.string.about_device_model, data.deviceModel),
            AboutRow(R.string.about_android_version, "${data.androidRelease} (API ${data.apiLevel})"),
            AboutRow(R.string.about_play_services_version, data.playServicesVersion ?: texts.missing),
            AboutRow(
                R.string.about_activity_recognition,
                when (data.activityRecognition) {
                    ActivityRecognitionStatus.Available -> texts.available
                    ActivityRecognitionStatus.NoPlayServices -> texts.noPlayServices
                    ActivityRecognitionStatus.NotGranted -> texts.notGranted
                },
            ),
            AboutRow(R.string.about_maplibre_version, data.maplibreVersion),
            AboutRow(R.string.about_tiles_host, data.tilesHost),
        ),
    )

    private fun permissionsGroup(permissions: PermissionStates, texts: AboutTexts): AboutGroup {
        fun granted(value: Boolean) = if (value) texts.granted else texts.denied
        return AboutGroup(
            R.string.about_group_permissions,
            listOf(
                AboutRow(
                    R.string.about_permission_location,
                    when (permissions.location) {
                        LocationAccess.Precise -> texts.precise
                        LocationAccess.ApproximateOnly -> texts.approximate
                        LocationAccess.None -> texts.denied
                    },
                ),
                AboutRow(R.string.about_permission_background_location, granted(permissions.backgroundLocation)),
                AboutRow(R.string.about_permission_notifications, granted(permissions.notifications)),
                AboutRow(R.string.about_permission_activity, granted(permissions.activityRecognition)),
                AboutRow(
                    R.string.about_background_use,
                    when (permissions.backgroundRestricted) {
                        true -> texts.restricted
                        false -> texts.allowed
                        null -> texts.missing
                    },
                ),
            ),
        )
    }

    private fun dataGroup(data: AboutData, texts: AboutTexts, zone: ZoneId) = AboutGroup(
        R.string.about_group_data,
        listOf(
            AboutRow(R.string.about_locs, data.locCount.toString()),
            AboutRow(R.string.about_activity_estimates, data.estimateCount.toString()),
            AboutRow(R.string.about_parking_marks, data.parkingMarkCount.toString()),
            AboutRow(R.string.about_oldest_loc, data.oldestLoc?.let { DATE.format(it.atZone(zone)) } ?: texts.missing),
            AboutRow(R.string.about_database_size, data.databaseSizeBytes?.let(::formatSize) ?: texts.missing),
            AboutRow(R.string.about_last_backup, data.lastBackupAt?.let { DATE_TIME.format(it.atZone(zone)) } ?: texts.never),
            AboutRow(R.string.about_last_full_backup, data.lastFullBackupAt?.let { DATE_TIME.format(it.atZone(zone)) } ?: texts.never),
            AboutRow(R.string.about_imported_file, data.importedFile ?: texts.none),
        ),
    )

    /** All rows as plain text for the clipboard: a title line per group, then `label: value` lines; groups apart by a blank line. */
    fun toPlainText(groups: List<AboutGroup>, text: (Int) -> String): String = groups.joinToString("\n\n") { group ->
        (listOf(text(group.title)) + group.rows.map { "${text(it.label)}: ${it.value}" }).joinToString("\n")
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
