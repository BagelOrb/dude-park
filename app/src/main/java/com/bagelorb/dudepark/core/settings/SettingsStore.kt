package com.bagelorb.dudepark.core.settings

import java.io.File

/** Where the text of the user settings file lives. */
interface SettingsStore {
    /** The text, or null when nothing was saved or it cannot be read. */
    fun read(): String?

    /** Replaces the text, all or nothing. */
    fun write(text: String)

    /**
     * Moves the saved text, if there is one, out of the way, keeping what an earlier call set aside. True if anything was
     * set aside, now or before.
     */
    fun setAside(): Boolean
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

    /** `settings.json.unreadable`, then `.unreadable2` and so on. */
    override fun setAside(): Boolean {
        val first = File(file.path + ASIDE)
        if (!file.exists()) return first.exists()
        val free = generateSequence(2) { it + 1 }.map { File(first.path + it) }
        val target = if (first.exists()) free.first { !it.exists() } else first
        if (!file.renameTo(target)) log("Could not set the settings file aside")
        return true
    }

    private companion object {
        const val ASIDE = ".unreadable"
    }
}

/** The files the user picks (a content URI, as a string): where settings are saved to and loaded from. */
interface SettingsDocuments {
    /** Throws [java.io.IOException] if the document cannot be read. */
    fun read(uri: String): String

    /** Throws [java.io.IOException] if the document cannot be written. */
    fun write(uri: String, text: String)
}
