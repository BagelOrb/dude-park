package com.bagelorb.dudepark.core.database

import com.bagelorb.dudepark.core.settings.SettingsMirror
import java.time.Clock
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the `settings_snapshot` row up to date. [write] only remembers the newest text (an older one still waiting is dropped:
 * conflated) and launches a drain on [scope] (give it an IO dispatcher); drains take turns under one lock (serial), so an older
 * text can never be written after a newer one. Nothing here blocks or throws into the caller; an error is passed to [log] and the
 * next [write] repairs it. The row keeps its `savedAt` when the text is the same as the one already stored, so a sync at app
 * start doesn't make unchanged settings look new.
 */
class RoomSettingsMirror(
    private val dao: SettingsSnapshotDao,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
) : SettingsMirror {
    private class Pending(val text: String, val savedAtMillis: Long)

    private val pending = AtomicReference<Pending?>(null)
    private val lock = Mutex()

    override fun write(text: String) {
        pending.set(Pending(text, clock.millis()))
        scope.launch { drain() }
    }

    override suspend fun read(): String? = dao.get()?.json

    override suspend fun flush() = drain()

    @Suppress("TooGenericExceptionCaught") // whatever the database throws, the copy never fails its caller; logged
    private suspend fun drain() = lock.withLock {
        val next = pending.getAndSet(null) ?: return@withLock
        try {
            val stored = dao.get()
            val savedAt = if (stored?.json == next.text) stored.savedAt else next.savedAtMillis
            dao.upsert(SettingsSnapshotEntity(json = next.text, savedAt = savedAt))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Writing the settings mirror row failed: $e")
        }
    }
}
