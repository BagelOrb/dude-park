package com.bagelorb.dudepark.core.datasource

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.export.ExportFile
import com.bagelorb.dudepark.core.export.ExportRange
import com.bagelorb.dudepark.core.export.ExportReadResult
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.export.ImportStore
import com.bagelorb.dudepark.core.export.ImportedLog
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.SettingsDocuments
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the banner says about the opened file. */
data class ImportInfo(
    val fileName: String,
    val deviceModel: String,
    val range: ExportRange,
    /** The zone of the sender's phone, for showing the range. */
    val zone: ZoneId,
    /** Whether the file's settings could be read; if not, the view uses mine. */
    val hasFileSettings: Boolean,
)

/** Which data the Map reads: my own log, or an opened export. */
sealed interface DataView {
    data object Own : DataView

    /** [useMySettings]: the detection runs with my settings instead of the sender's (the switch in the banner). */
    data class Imported(val info: ImportInfo, val useMySettings: Boolean, internal val log: ImportedLog) : DataView
}

/** How opening an export file ended. Anything but [Opened] changed nothing. */
sealed interface OpenResult {
    data object Opened : OpenResult

    /** The file could not be read (no such document, no permission). */
    data object Unreadable : OpenResult

    data object NotAnExport : OpenResult

    data class TooNew(val fileVersion: Int, val supportedVersion: Int) : OpenResult

    data class Invalid(val detail: String) : OpenResult

    /** The file was fine but writing the import failed (storage full…); the previous import is intact. */
    data object Failed : OpenResult
}

/**
 * The switch between my own data and an opened export: the [ViewedData] the screens read, the own one while [view] is
 * [DataView.Own], the import's otherwise. Writes to the logs always go to my own
 * (nothing but the recorder writes, and it uses the own repositories). While an import is open, [settings] are a copy in memory:
 * the sender's (or mine, with *Use my settings*) with the time range set to *all*, because the import already is the sender's
 * range. A change to them stays in memory and nothing is ever written to the settings file. Nothing survives a cold start: the
 * import file is deleted when this is created.
 */
class DataSource(
    own: OwnData,
    private val store: ImportStore,
    private val reader: ExportReader,
    private val documents: SettingsDocuments,
    private val displayName: (uri: String) -> String?,
    private val log: (String) -> Unit,
    scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Called after an import was opened or closed: the label edit history (undo and redo) doesn't carry over to the other view. */
    private val onViewChanged: suspend () -> Unit,
) : ViewedData {
    private val ownLocs = own.locs
    private val ownEstimates = own.estimates
    private val ownLabels = own.labels
    private val ownParkingMarks = own.parkingMarks
    private val ownSettings = own.settings
    private val state = MutableStateFlow<DataView>(DataView.Own)
    val view: StateFlow<DataView> = state.asStateFlow()

    /** The sender's settings of the open import, if they could be read. */
    private var fileSettings: Settings? = null

    /** The log the viewed repositories read (null is my own) and the settings in memory while an import is open, changed together. */
    private data class Viewed(val log: ImportedLog?, val memory: Settings?)

    private val viewed = MutableStateFlow(Viewed(log = null, memory = null))

    override val current: StateFlow<Current> = combine(ownSettings.settings, viewed) { mine, shown ->
        Current(shown.log, shown.memory ?: mine)
    }
        .stateIn(scope, SharingStarted.Eagerly, Current(null, ownSettings.settings.value))

    override val locs: LocRepository = ViewedLocs()
    override val estimates: ActivityEstimateRepository = ViewedEstimates()
    override val labels: LabelRepository = ViewedLabels()
    override val parkingMarks: ParkingMarkRepository = ViewedParkingMarks()
    override val settings: SettingsAccess = ViewedSettings(scope)
    override val readOnly: Flow<Boolean> = view.map { it is DataView.Imported }

    /**
     * Deleting the import of the last run; an import started meanwhile (a shared file opens the app) waits for it, or it would delete
     * that one.
     */
    private val startupCleanup = scope.launch { store.deleteFiles() } // an import never survives a cold start

    /** Reads the export at [uri] and, if it is a good one, shows it instead of my data. */
    suspend fun open(uri: String): OpenResult {
        startupCleanup.join()
        val (text, name) = try {
            withContext(dispatcher) { documents.read(uri) to displayName(uri) }
        } catch (e: IOException) {
            log("Reading $uri failed: $e")
            return OpenResult.Unreadable
        }
        return when (val result = withContext(dispatcher) { reader.read(text) }) {
            is ExportReadResult.Ok -> show(result.file, name ?: uri.substringAfterLast('/'))
            ExportReadResult.NotAnExport -> OpenResult.NotAnExport
            is ExportReadResult.TooNew -> OpenResult.TooNew(result.fileVersion, result.supportedVersion)
            is ExportReadResult.Invalid -> OpenResult.Invalid(result.detail)
        }
    }

    /** Writes [file] as the new import and switches the view to it. */
    @Suppress("TooGenericExceptionCaught") // whatever the database or the file system throws, my view and the previous import stay; logged
    private suspend fun show(file: ExportFile, fileName: String): OpenResult {
        val imported = try {
            store.import(file.locs, file.estimates, file.labels, file.parkingMarks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Writing the import failed: $e")
            return OpenResult.Failed
        }
        val previous = state.value as? DataView.Imported
        fileSettings = file.settings
        val info = ImportInfo(fileName, file.header.device.model, file.header.range, file.header.zone, file.settings != null)
        val useMine = file.settings == null
        state.value = DataView.Imported(info, useMine, imported)
        viewed.value = Viewed(imported, viewSettings(useMine))
        previous?.log?.close() // after the switch: nothing reads it any more
        onViewChanged()
        return OpenResult.Opened
    }

    /**
     * The banner's *Use my settings* switch: run the detection with my settings (true) or the sender's (false). Resets changes made in
     * the view.
     */
    fun setUseMySettings(use: Boolean) {
        val current = state.value as? DataView.Imported ?: return
        if (use == current.useMySettings || (!use && fileSettings == null)) return
        state.value = current.copy(useMySettings = use)
        viewed.value = Viewed(current.log, viewSettings(use))
    }

    /** Back to my own data; the import and its file are removed. */
    suspend fun close() {
        val current = state.value as? DataView.Imported ?: return
        fileSettings = null
        state.value = DataView.Own
        viewed.value = Viewed(log = null, memory = null)
        current.log.close()
        store.deleteFiles()
        onViewChanged()
    }

    /** The settings the open import is viewed with: the sender's, or a snapshot of mine, with the whole import in range and shown. */
    private fun viewSettings(useMine: Boolean): Settings {
        val base = if (useMine) ownSettings.settings.value else checkNotNull(fileSettings)
        // An export has no park pins, so with its data hidden too the map would be empty.
        val shown = mapOf(SettingKeys.MAP_TIME_RANGE.name to "all", SettingKeys.MAP_SHOW_RAW_DATA.name to true)
        return shown.entries.fold(base) { settings, (key, value) -> settings.withValues(mapOf(key to value)) ?: settings }
    }

    /** The log the readers use right now: the open import's, or mine. Flows follow the view; an import being replaced ends quietly. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> follow(own: Flow<T>, imported: (ImportedLog) -> Flow<T>): Flow<T> =
        current.map { it.logKey as ImportedLog? }.distinctUntilChanged().flatMapLatest { log ->
            if (log == null) {
                own
            } else {
                // Closing a replaced import can fail a read that was already running; by then nobody wants it.
                imported(log).catch { error -> if ((state.value as? DataView.Imported)?.log === log) throw error }
            }
        }

    private fun currentLog(): ImportedLog? = (state.value as? DataView.Imported)?.log

    private inner class ViewedLocs : LocRepository {
        override suspend fun save(loc: Loc) = ownLocs.save(loc)

        override fun observeAll() = follow(ownLocs.observeAll()) { it.locs.observeAll() }

        override fun observeBetween(window: TimeWindow) = follow(ownLocs.observeBetween(window)) { it.locs.observeBetween(window) }

        override fun observeCount() = follow(ownLocs.observeCount()) { it.locs.observeCount() }

        override fun observeLatest() = follow(ownLocs.observeLatest()) { it.locs.observeLatest() }

        override fun observeOldest() = follow(ownLocs.observeOldest()) { it.locs.observeOldest() }

        override suspend fun count(window: TimeWindow) = (currentLog()?.locs ?: ownLocs).count(window)

        override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Loc>) -> Unit) =
            (currentLog()?.locs ?: ownLocs).readInChunks(window, chunkSize, consume)
    }

    private inner class ViewedEstimates : ActivityEstimateRepository {
        override suspend fun save(estimate: ActivityEstimate) = ownEstimates.save(estimate)

        override fun observeLatest() = follow(ownEstimates.observeLatest()) { it.estimates.observeLatest() }

        override fun observeAll() = follow(ownEstimates.observeAll()) { it.estimates.observeAll() }

        override fun observeBetween(window: TimeWindow, maxAge: java.time.Duration) =
            follow(ownEstimates.observeBetween(window, maxAge)) { it.estimates.observeBetween(window, maxAge) }

        override fun observeCount() = follow(ownEstimates.observeCount()) { it.estimates.observeCount() }

        override suspend fun count(window: TimeWindow) = (currentLog()?.estimates ?: ownEstimates).count(window)

        override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ActivityEstimate>) -> Unit) =
            (currentLog()?.estimates ?: ownEstimates).readInChunks(window, chunkSize, consume)
    }

    private inner class ViewedLabels : LabelRepository {
        override fun observeBetween(window: TimeWindow) = follow(ownLabels.observeBetween(window)) { it.labels.observeBetween(window) }

        override fun observeCount() = follow(ownLabels.observeCount()) { it.labels.observeCount() }

        override fun observeLabelledMillis() = follow(ownLabels.observeLabelledMillis()) { it.labels.observeLabelledMillis() }

        override suspend fun count(window: TimeWindow) = (currentLog()?.labels ?: ownLabels).count(window)

        override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Label>) -> Unit) =
            (currentLog()?.labels ?: ownLabels).readInChunks(window, chunkSize, consume)
    }

    /** Reads follow the view. Writes change my own marks, and are refused while an import is open: the ids on screen are the sender's. */
    private inner class ViewedParkingMarks : ParkingMarkRepository {
        override suspend fun add(timeMillis: Long, latitude: Double, longitude: Double, note: String?) =
            if (currentLog() != null) null else ownParkingMarks.add(timeMillis, latitude, longitude, note)

        override suspend fun move(id: Long, timeMillis: Long, latitude: Double, longitude: Double) =
            currentLog() == null && ownParkingMarks.move(id, timeMillis, latitude, longitude)

        override suspend fun setNote(id: Long, note: String?) = currentLog() == null && ownParkingMarks.setNote(id, note)

        override suspend fun delete(id: Long) = currentLog() == null && ownParkingMarks.delete(id)

        override fun observeBetween(window: TimeWindow) =
            follow(ownParkingMarks.observeBetween(window)) { it.parkingMarks.observeBetween(window) }

        override fun observeCount() = follow(ownParkingMarks.observeCount()) { it.parkingMarks.observeCount() }

        override suspend fun count(window: TimeWindow) = (currentLog()?.parkingMarks ?: ownParkingMarks).count(window)

        override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ParkingMark>) -> Unit) =
            (currentLog()?.parkingMarks ?: ownParkingMarks).readInChunks(window, chunkSize, consume)
    }

    private inner class ViewedSettings(scope: CoroutineScope) : SettingsAccess {
        override val settings: StateFlow<Settings> =
            current.map { it.settings }
                .stateIn(scope, SharingStarted.Eagerly, ownSettings.settings.value)

        override fun set(key: String, value: Any?) = update(mapOf(key to value))

        override fun update(changes: Map<String, Any?>): Boolean {
            val inMemory = viewed.value.memory ?: return ownSettings.update(changes)
            val next = inMemory.withValues(changes) ?: return false
            viewed.value = viewed.value.copy(memory = next)
            return true
        }
    }
}
