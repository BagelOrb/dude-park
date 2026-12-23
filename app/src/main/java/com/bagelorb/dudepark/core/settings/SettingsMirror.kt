package com.bagelorb.dudepark.core.settings

/** A copy of the settings file text kept elsewhere (the database, so backups carry it). The user file stays the source of truth. */
interface SettingsMirror {
    /** Hands over the new file text. Never blocks and never throws: an error is the mirror's to log, the next sync repairs it. */
    fun write(text: String)

    /** The text of the copy, or null if there is none. Throws if it can't be read. */
    suspend fun read(): String?

    /** Returns once every text handed over so far has been written (or has failed and been logged). */
    suspend fun flush()
}

/** The settings as a backup file held them: the file text and when the copy was saved. */
data class SettingsSnapshot(val text: String, val savedAt: java.time.Instant)
