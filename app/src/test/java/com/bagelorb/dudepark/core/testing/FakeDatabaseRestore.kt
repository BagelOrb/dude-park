package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import kotlinx.coroutines.CompletableDeferred

/** Answers every restore with [result], after [gate] completes (if set), and remembers what was asked. */
class FakeDatabaseRestore : DatabaseRestore {
    var result: RestoreResult = RestoreResult.Restored(0, 0, 0, 0)
    var gate: CompletableDeferred<Unit>? = null
    val restored = mutableListOf<String>()

    override suspend fun restore(uri: String): RestoreResult {
        restored += uri
        gate?.await()
        return result
    }
}
