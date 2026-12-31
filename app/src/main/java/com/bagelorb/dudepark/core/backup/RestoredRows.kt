package com.bagelorb.dudepark.core.backup

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.sync.Mutex

/** A row of the live database that a restore can find again: [id] in the table of a [Kind]. */
data class RowKey(val kind: Kind, val id: Long) {
    enum class Kind {
        VEHICLE,
        PIN,
        MARK,
        PIN_PHOTO,
        MARK_PHOTO,

        /** Beside [PIN], as long as the pin was in no copy: the keeper made it out of a restored log. */
        PIN_OF_LOG,

        /** Beside [PIN], for one that a copy brought and that the keeper then changed by a restored log. */
        PIN_CHANGED_BY_LOG,
    }
}

/** That a row is as a copy of [asOf] told, as long as its content still has this [digest]. */
data class RowOrigin(val asOf: Instant, val digest: String)

/**
 * What earlier restores brought, so that the next one can tell which of two copies knows best. Someone who restores a full copy of
 * yesterday and then a small one of today must get the parkings of today: those of yesterday aren't what the user did since.
 */
data class RestoredRows(
    val origins: Map<RowKey, RowOrigin> = emptyMap(),
    /** Up to when the pins are known without the log that tells why: a small copy was made then. Null when none was restored. */
    val pinsKnownUntil: Instant? = null,
    /** When the newest restored full copy was made, so its log ends there. Null when none was restored. */
    val logUntil: Instant? = null,
    /** When that copy was restored here. */
    val logRestoredAt: Instant? = null,
)

/** Remembers the [RestoredRows] in [file], one line each. When it can't be read, no row counts as restored: then the live ones stay. */
class RestoredRowsStore(private val file: File, private val log: (message: String, error: Throwable) -> Unit) {
    /** Held while a restore or the keeper changes the rows and tells it here, so that neither works with what the other is changing. */
    val changing = Mutex()

    @Volatile
    private var known: RestoredRows? = null

    val current: RestoredRows get() = known ?: read().also { known = it }

    /** A failure is logged: the restore itself is done by then. */
    fun save(rows: RestoredRows) {
        known = rows
        val lines = listOf(listOf(rows.pinsKnownUntil, rows.logUntil, rows.logRestoredAt).joinToString(" ") { "${it?.toEpochMilli()}" }) +
            rows.origins.map { (key, origin) -> "${key.kind} ${key.id} ${origin.asOf.toEpochMilli()} ${origin.digest}" }
        try {
            val new = File(file.path + ".new")
            new.writeText(lines.joinToString("\n"))
            if (!new.renameTo(file)) throw IOException("Can't replace ${file.name}")
        } catch (e: IOException) {
            log("Remembering what was restored failed", e)
        }
    }

    /** The database was set aside: in the next one the same ids are of other rows. */
    fun forget() = save(RestoredRows())

    private fun read(): RestoredRows {
        val lines = try {
            if (file.exists()) file.readLines() else return RestoredRows()
        } catch (e: IOException) {
            log("Reading what was restored failed", e)
            return RestoredRows()
        }
        val times = lines.firstOrNull().orEmpty().split(" ").map { it.toLongOrNull()?.let(Instant::ofEpochMilli) }
        return RestoredRows(lines.drop(1).mapNotNull(::originOf).toMap(), times.getOrNull(0), times.getOrNull(1), times.getOrNull(2))
    }

    private fun originOf(line: String): Pair<RowKey, RowOrigin>? {
        val parts = line.split(" ").takeIf { it.size == 4 } ?: return null
        val kind = RowKey.Kind.entries.firstOrNull { it.name == parts[0] } ?: return null
        val id = parts[1].toLongOrNull() ?: return null
        val asOf = parts[2].toLongOrNull() ?: return null
        return RowKey(kind, id) to RowOrigin(Instant.ofEpochMilli(asOf), parts[3])
    }
}

/** A short digest of the content of a row, to tell whether it changed. */
internal fun digestOf(content: List<Any?>): String = digestOf(content.joinToString("\u0000").toByteArray())

internal fun digestOf(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).copyOf(16).toHexString()
