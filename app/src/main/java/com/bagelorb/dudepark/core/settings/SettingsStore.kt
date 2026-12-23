package com.bagelorb.dudepark.core.settings

import java.io.File

/** Where the text of the user settings file lives. */
interface SettingsStore {
    /** The text, or null when nothing was saved or it cannot be read. */
    fun read(): String?

    /** Replaces the text, all or nothing. */
    fun write(text: String)
}

/** The user file on disk. A write goes to a temporary file that is then renamed over the real one, so a crash never leaves half a file. */
class FileSettingsStore(private val file: File, private val log: (String) -> Unit) : SettingsStore {
    private val temp = File(file.parentFile, file.name + ".tmp")

    override fun read(): String? = try {
        if (file.isFile) file.readText() else null
    } catch (e: java.io.IOException) {
        log("Reading the settings file failed: $e")
        null
    }

    override fun write(text: String) {
        temp.writeText(text)
        // rename(2) replaces the old file in one step on Android (Files.move needs API 26; minSdk is 24).
        if (!temp.renameTo(file)) throw java.io.IOException("Could not replace $file")
    }
}

/** The files the user picks (a content URI, as a string): where settings are saved to and loaded from. */
interface SettingsDocuments {
    /** Throws [java.io.IOException] if the document cannot be read. */
    fun read(uri: String): String

    /** Throws [java.io.IOException] if the document cannot be written. */
    fun write(uri: String, text: String)
}
