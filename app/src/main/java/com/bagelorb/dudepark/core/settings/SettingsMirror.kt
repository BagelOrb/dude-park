package com.bagelorb.dudepark.core.settings

/** A copy of the settings file text kept elsewhere (the database, so backups carry it). The user file stays the source of truth. */
interface SettingsMirror {
    /** Hands over the new file text. Never blocks and never throws: an error is the mirror's to log, the next sync repairs it. */
    fun write(text: String)

    /** Returns once every text handed over so far has been written (or has failed and been logged). */
    suspend fun flush()

    /** No copy is kept (tests and where no database is involved). */
    object None : SettingsMirror {
        override fun write(text: String) = Unit

        override suspend fun flush() = Unit
    }
}

/** The settings as a backup file held them: the file text and when the copy was saved. */
data class SettingsSnapshot(val text: String, val savedAt: java.time.Instant)
