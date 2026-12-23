package com.bagelorb.dudepark.core.settings

import java.io.File

/** Where the text of the user settings file lives. */
interface SettingsStore {
    /** The text, or null when none was saved. Throws [java.io.IOException] if there is one that can't be read (now). */
    fun read(): String?

    /** Replaces the text, all or nothing. Throws [java.io.IOException] if that fails. */
    fun write(text: String)

    /**
     * Moves the saved text, if there is one, out of the way, keeping what an earlier call set aside. Throws
     * [java.io.IOException] if it can't be moved, and it then stays where it was.
     */
    fun setAside()

    /** Whether anything was ever set aside. */
    fun hasSetAside(): Boolean
}

/** The user file on disk. A write goes to a temporary file that is then renamed over the real one, so a crash never leaves half a file. */
class FileSettingsStore(private val file: File) : SettingsStore {
    private val temp = File(file.parentFile, file.name + ".tmp")

    /** `settings.json.unreadable`; later ones get `2`, `3` and so on. */
    private val firstAside = File(file.path + ".unreadable")

    override fun read(): String? = if (file.isFile) file.readText() else null

    override fun write(text: String) {
        temp.writeText(text)
        // rename(2) replaces the old file in one step on Android (Files.move needs API 26; minSdk is 24).
        if (!temp.renameTo(file)) throw java.io.IOException("Could not replace $file")
    }

    override fun setAside() {
        if (!file.exists()) return
        val target = if (hasSetAside()) {
            generateSequence(2) { it + 1 }.map { File(firstAside.path + it) }.first { !it.exists() }
        } else {
            firstAside
        }
        if (!file.renameTo(target)) throw java.io.IOException("Could not set $file aside")
    }

    override fun hasSetAside() = firstAside.exists()
}

/** The files the user picks (a content URI, as a string): where settings are saved to and loaded from. */
interface SettingsDocuments {
    /** Throws [java.io.IOException] if the document cannot be read. */
    fun read(uri: String): String

    /** Throws [java.io.IOException] if the document cannot be written. */
    fun write(uri: String, text: String)
}
