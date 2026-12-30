package com.bagelorb.dudepark.feature.account

import androidx.annotation.StringRes
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.settings.SettingDef
import com.bagelorb.dudepark.core.settings.SettingKeys

/** The pages the settings are divided over, by what they are about to the user and not by which code reads them. */
enum class SettingsPage(@param:StringRes val title: Int) {
    /** When a parking is set and how it looks. */
    PARKING(R.string.settings_page_parking),

    /** What tracking records, and how often. */
    TRACKING(R.string.settings_page_tracking_settings),

    /** When the backup copy is refreshed, and which ones are kept. */
    BACKUP(R.string.settings_page_backup),

    /** What the raw data map draws; only of use in developer mode. */
    MAP(R.string.settings_page_map),

    /** The numbers of the detection, and developer mode itself. */
    ADVANCED(R.string.settings_page_advanced),
}

/** The one page [def] is on. A group that is not known here goes to the advanced ones, so that no setting is ever out of reach. */
fun settingsPageOf(def: SettingDef): SettingsPage = when {
    def.key in BACKUP_KEYS -> SettingsPage.BACKUP
    def.group == "tracking" -> SettingsPage.TRACKING
    def.group == "pins" -> SettingsPage.PARKING
    def.group == "map" -> SettingsPage.MAP
    else -> SettingsPage.ADVANCED
}

private val BACKUP_KEYS = setOf(
    SettingKeys.BACKUP_AFTER_EDIT_SECONDS, SettingKeys.FULL_BACKUP_HOURS, SettingKeys.BACKUP_RETRY_MINUTES,
    SettingKeys.BACKUP_DAYS, SettingKeys.BACKUP_MUCH_LESS_PERCENT,
).map { it.name }
