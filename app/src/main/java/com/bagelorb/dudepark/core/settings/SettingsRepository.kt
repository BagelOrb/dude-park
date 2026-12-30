package com.bagelorb.dudepark.core.settings

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking

enum class ImportResult { Imported, Failed }

/** What the screens read and change the settings through: the user's settings, or (while an import is viewed) a copy in memory. */
interface SettingsAccess {
    val settings: StateFlow<Settings>

    /** Sets one value; false (and nothing changes) if the key is unknown or the value is not valid for it. */
    fun set(key: String, value: Any?): Boolean

    /** Sets several values at once, all or none. */
    fun update(changes: Map<String, Any?>): Boolean
}

/** Sets the setting of [key]; false (and nothing changes) if [value] is outside its range or options. */
fun <T> SettingsAccess.set(key: SettingKey<T>, value: T): Boolean = set(key.name, value)

/**
 * The one holder of the settings: [settings] is the current set, each change is saved to the user file at once.
 * Saving is a small synchronous write; a failing write is logged and the new value still applies until the app stops.
 *
 * A user file that can't be used is replaced by the [mirror]'s copy, or by the defaults if there is none. It is set aside
 * just before the first write over it. A file that can't be read, or a mirror that can't, may work at the next start: then
 * nothing is written until a setting is changed. See `docs/design/settings.md`, *A damaged file*.
 */
class SettingsRepository(
    private val spec: SettingsSpec,
    private val store: SettingsStore,
    private val documents: SettingsDocuments,
    private val mirror: SettingsMirror,
    /** The version steps a settings file of an older version goes through; injected by tests. */
    private val migrations: List<SettingsMigration> = SettingsMigrations.STEPS,
    private val log: (String) -> Unit,
) : SettingsAccess {
    private val state = MutableStateFlow(Settings.defaults(spec))
    override val settings: StateFlow<Settings> = state.asStateFlow()

    /** Whether the file on disk isn't what [settings] come from, so it is set aside before a write. */
    private var isFileToSetAside = false

    /** Whether the mirror is left as it is: what it would get is not the user's settings. */
    private var isCopyHeld = false

    /** Whether reading the mirror failed, so that it may hold good settings: it is then held for the whole run. */
    private var isCopyUnread = false

    init {
        load()
    }

    private fun load() {
        val text = try {
            store.read()
        } catch (e: IOException) {
            log("Reading the settings file failed: $e")
            recover(replaceFile = false)
            return
        }
        val saved = text?.let { SettingsFormat.readFile(spec, it, log, migrations) }
        when {
            saved != null -> state.value = saved
            // Damaged, or set aside by a write that then failed. Neither: nothing was saved yet.
            text != null || store.hasSetAside() -> recover(replaceFile = true)
        }
    }

    /**
     * Takes the settings from the mirror's copy, or keeps the defaults. Writes them at once when [replaceFile] and the copy
     * could be read, so that the next start finds a good file. Blocks, which only a damaged file costs.
     */
    @Suppress("TooGenericExceptionCaught") // app start: whatever the database throws, the app must open; logged
    private fun recover(replaceFile: Boolean) {
        isFileToSetAside = true
        isCopyHeld = true
        try {
            val copy = runBlocking { mirror.read() }?.let { SettingsFormat.readFile(spec, it, log, migrations) }
            if (copy != null) {
                log("Using the settings kept for the backup")
                state.value = copy
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Reading the settings mirror failed: $e")
            isCopyUnread = true
        }
        if (replaceFile && !isCopyUnread) apply(state.value)
    }

    override fun set(key: String, value: Any?): Boolean = update(mapOf(key to value))

    /** All or none; the settings change in one step, so no one sees a half-applied pair. */
    @Synchronized
    override fun update(changes: Map<String, Any?>): Boolean {
        val next = state.value.withValues(changes) ?: return false
        apply(next)
        return true
    }

    fun reset(key: String) {
        set(key, spec.def(key).default)
    }

    @Synchronized
    fun resetAll() = apply(Settings.defaults(spec))

    /** Writes the user file to the document [uri]; false if that fails. */
    fun exportTo(uri: String): Boolean = try {
        documents.write(uri, SettingsFormat.write(state.value))
        true
    } catch (e: IOException) {
        log("Saving settings to $uri failed: $e")
        false
    }

    /**
     * Loads a settings file (it replaces the values) or a data export (its non-default, non-`map.*` values are applied on top
     * of the current ones) from the document [uri]. Anything else fails and changes nothing.
     */
    @Synchronized
    fun importFrom(uri: String): ImportResult {
        val text = try {
            documents.read(uri)
        } catch (e: IOException) {
            log("Reading settings from $uri failed: $e")
            return ImportResult.Failed
        }
        val loaded = SettingsFormat.readExport(spec, text, state.value, log) ?: SettingsFormat.readFile(spec, text, log, migrations)
        if (loaded == null) return ImportResult.Failed
        apply(loaded)
        return ImportResult.Imported
    }

    /** Whether the user changed a setting outside `map.*` (the map's view state changes by using the map, so it doesn't count). */
    fun hasOverridesOutsideMap(): Boolean = overridesOutsideMap(state.value).isNotEmpty()

    /** Whether replacing the settings with [other] would change nothing outside `map.*`. */
    fun isSameOutsideMap(other: Settings): Boolean = overridesOutsideMap(state.value) == overridesOutsideMap(other)

    private fun overridesOutsideMap(settings: Settings) = settings.changed().filterKeys { !it.startsWith(SettingKeys.MAP_PREFIX) }

    /**
     * The settings that the settings file [text] holds, without applying them: unknown keys are ignored, invalid values fall back
     * to the default and an older `version` goes through the migrations. Null if [text] is no settings file.
     */
    fun readText(text: String): Settings? = SettingsFormat.readFile(spec, text, log, migrations)

    /** Replaces the settings with [next] (read by [readText]), as a file load does. */
    @Synchronized
    fun replaceAll(next: Settings) = apply(next)

    /** Hands the current file text to the mirror (app start). */
    @Synchronized
    fun syncMirror() = mirrorText(SettingsFormat.write(state.value))

    /** Syncs the mirror and waits until the copy is written (just before a backup snapshot). */
    @Suppress("TooGenericExceptionCaught") // a stale settings copy must not stop the backup
    suspend fun flushMirror() {
        syncMirror()
        try {
            mirror.flush()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Flushing the settings mirror failed: $e")
        }
    }

    private fun apply(next: Settings) {
        state.value = next
        val text = SettingsFormat.write(next)
        try {
            if (isFileToSetAside) store.setAside()
            store.write(text)
            isFileToSetAside = false
            isCopyHeld = isCopyUnread
        } catch (e: IOException) {
            log("Saving the settings file failed: $e")
        }
        mirrorText(text)
    }

    /** The mirror is a copy for the backup: whatever it does, it never fails a change of the settings. */
    @Suppress("TooGenericExceptionCaught") // see above; logged
    private fun mirrorText(text: String) {
        if (isCopyHeld) return
        try {
            mirror.write(text)
        } catch (e: Exception) {
            log("Writing the settings mirror failed: $e")
        }
    }
}
