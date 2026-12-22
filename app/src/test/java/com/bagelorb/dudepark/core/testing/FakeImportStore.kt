package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.export.ImportStore
import com.bagelorb.dudepark.core.export.ImportedLog
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.ParkingMark
import kotlinx.coroutines.CompletableDeferred

/** An [ImportStore] in memory: each import is a pair of fake logs. [failure] makes the next imports throw it. */
class FakeImportStore : ImportStore {
    var failure: Exception? = null
    var imports = 0
        private set
    var filesDeleted = 0
        private set
    /** If set, [deleteFiles] waits for it (a slow disk). */
    var deleteGate: CompletableDeferred<Unit>? = null

    /** "import" and "delete" in the order they finished. */
    val events = mutableListOf<String>()
    val closedLogs = mutableListOf<ImportedLog>()

    override suspend fun import(fixes: List<LocationFix>, estimates: List<ActivityEstimate>, labels: List<Label>, parkingMarks: List<ParkingMark>): ImportedLog {
        failure?.let { throw it }
        imports++
        events += "import"
        val fixLog = FakeLocationFixRepository().also { log -> fixes.forEach { log.save(it) } }
        val estimateLog = FakeActivityEstimateRepository().also { log -> estimates.forEach { log.save(it) } }
        val labelLog = FakeLabelRepository().also { log -> labels.forEach { log.add(it) } }
        val markLog = FakeParkingMarkRepository().also { log -> parkingMarks.forEach { log.addMark(it) } }
        lateinit var log: ImportedLog
        log = ImportedLog(fixLog, estimateLog, labelLog, markLog) { closedLogs += log }
        return log
    }

    override suspend fun deleteFiles() {
        deleteGate?.await()
        filesDeleted++
        events += "delete"
    }
}
