package com.bagelorb.dudepark.core.testing

import android.content.Context
import com.bagelorb.dudepark.core.backup.BackupFileOpener
import com.bagelorb.dudepark.core.backup.BackupRestorer
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.labels.LabelEditor
import java.io.File
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.Dispatchers

/** A [LabelEditor] that may always edit, with a 5 minute maximum gap. */
fun testLabelEditor(
    database: DudeParkDatabase,
    clock: Clock,
    readOnly: () -> Boolean = { false },
    maxGap: () -> Duration = { Duration.ofMinutes(5) },
) = LabelEditor(database, clock, readOnly, maxGap)

/** A [BackupRestorer] that merges on the calling thread, with no label history to keep out of the merge. */
fun testBackupRestorer(
    context: Context,
    live: DudeParkDatabase,
    opener: BackupFileOpener,
    cacheDir: File,
    log: (String, Throwable) -> Unit = { _, _ -> },
    replacing: suspend (suspend () -> Unit) -> Unit = { it() },
) = BackupRestorer(context, live, opener, cacheDir, Dispatchers.Unconfined, log, replacing)
