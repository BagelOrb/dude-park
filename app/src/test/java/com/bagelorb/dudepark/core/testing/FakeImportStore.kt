package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.export.ImportStore
import com.bagelorb.dudepark.core.export.ImportedLog
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.Loc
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

    override suspend fun import(
        locs: List<Loc>,
        estimates: List<ActivityEstimate>,
        parkingMarks: List<ParkingMark>,
        classCorrections: List<ClassCorrection>,
    ): ImportedLog {
        failure?.let { throw it }
        imports++
        events += "import"
        val locLog = FakeLocRepository().also { log -> locs.forEach { log.save(it) } }
        val estimateLog = FakeActivityEstimateRepository().also { log -> estimates.forEach { log.save(it) } }
        val markLog = FakeParkingMarkRepository().also { log -> parkingMarks.forEach { log.addMark(it) } }
        val correctionLog = FakeClassCorrectionRepository().also { log -> classCorrections.forEach { log.add(it.startMillis, it.endMillis, it.activityClass) } }
        lateinit var log: ImportedLog
        log = ImportedLog(locLog, estimateLog, markLog, correctionLog) { closedLogs += log }
        return log
    }

    override suspend fun deleteFiles() {
        deleteGate?.await()
        filesDeleted++
        events += "delete"
    }
}
