package com.bagelorb.dudepark.core.exits

import android.content.Context
import java.io.File
import java.io.IOException
import java.time.DateTimeException
import java.time.Instant

/** An uncaught error that ended the app: when, in which version and thread, and its [stackTrace] with the messages of the errors. */
data class Crash(val time: Instant, val appVersion: String, val thread: String, val stackTrace: String)

/**
 * The last crashes, each a text file in [folder] named after its time: saving reads nothing, and a damaged file costs one crash. It
 * needs no settings or other app objects, because it also has to work when one of those is what fails.
 */
class CrashLog(private val folder: File) {
    /** Keeps [crash] and deletes the oldest ones above [MAX_CRASHES]. Throws when it can't be written. */
    @Synchronized
    fun save(crash: Crash) {
        val older = files()
        folder.mkdirs()
        val unfinished = File(folder, "unfinished")
        val header = listOf(crash.time.toString(), crash.appVersion, crash.thread).joinToString("\n") { it.replace('\n', ' ') }
        unfinished.writeText("$header\n${crash.stackTrace}")
        val name = generateSequence(crash.time.toEpochMilli()) { it + 1 }.first { it !in older }
        if (!unfinished.renameTo(File(folder, "$name$EXTENSION"))) throw IOException("Cannot rename $unfinished")
        (older - name).toSortedMap(reverseOrder()).values.drop(MAX_CRASHES - 1).forEach { it.delete() }
    }

    /** The kept crashes, the newest first. */
    @Synchronized
    fun read(): List<Crash> = files().toSortedMap(reverseOrder()).values.mapNotNull(::parse)

    private fun files(): Map<Long, File> = folder.listFiles().orEmpty()
        .mapNotNull { file -> file.name.removeSuffix(EXTENSION).toLongOrNull()?.let { it to file } }.toMap()

    private fun parse(file: File): Crash? = try {
        val parts = file.readText().split("\n", limit = 4)
        if (parts.size == 4) Crash(Instant.parse(parts[0]), parts[1], parts[2], parts[3]) else null
    } catch (expected: IOException) {
        null
    } catch (expected: DateTimeException) {
        null
    }

    companion object {
        private const val EXTENSION = ".txt"
        private const val MAX_CRASHES = 5

        /** The one of this app, in the folder that Android never copies to a cloud backup or another phone. */
        fun of(context: Context) = CrashLog(File(context.noBackupFilesDir, "crashes"))
    }
}
