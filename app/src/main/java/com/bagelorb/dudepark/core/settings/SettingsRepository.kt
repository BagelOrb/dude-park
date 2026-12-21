package com.bagelorb.dudepark.core.settings

import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ImportResult { Imported, Failed }

/** What the screens read and change the settings through: the user's settings, or (while an import is viewed) a copy in memory. */
interface SettingsAccess {
    val settings: StateFlow<Settings>

    /** Sets one value; false (and nothing changes) if the key is unknown or the value is not valid for it. */
    fun set(key: String, value: Any?): Boolean

    /** Sets several values at once, all or none. */
    fun update(changes: Map<String, Any?>): Boolean
}

/**
 * The one holder of the settings: [settings] is the current set, each change is saved to the user file at once.
 * Saving is a small synchronous write; a failing write is logged and the new value still applies until the app stops.
 */
class SettingsRepository(
    private val spec: SettingsSpec,
    private val store: SettingsStore,
    private val documents: SettingsDocuments,
    private val log: (String) -> Unit,
) : SettingsAccess {
    private val state = MutableStateFlow(SettingsFormat.read(spec, store.read(), log))
    override val settings: StateFlow<Settings> = state.asStateFlow()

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
        val loaded = SettingsFormat.readExport(spec, text, state.value, log) ?: SettingsFormat.readFile(spec, text, log)
        if (loaded == null) return ImportResult.Failed
        apply(loaded)
        return ImportResult.Imported
    }

    private fun apply(next: Settings) {
        state.value = next
        try {
            store.write(SettingsFormat.write(next))
        } catch (e: IOException) {
            log("Saving the settings file failed: $e")
        }
    }
}
