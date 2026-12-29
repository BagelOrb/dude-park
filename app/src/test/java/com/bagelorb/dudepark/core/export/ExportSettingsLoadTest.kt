package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.settings.ImportResult
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.exportTestSettings
import com.bagelorb.dudepark.core.testing.exportTestSpec
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * *Load from file…* in Settings takes a real export: only the non-default, non-`map.*` values of the sender are
 * applied to mine. The file here is made by the real [ExportWriter].
 */
@Category(TestKind.Logic::class)
class ExportSettingsLoadTest {
    private val documents = FakeSettingsDocuments()

    // The sender: loc interval 30 s (not the default), the map's time range "last7d" (a map.* value), the significance at its default.
    private suspend fun senderExport(): String {
        val sender = checkNotNull(exportTestSettings().withValues(mapOf("map.timeRange" to "last7d")))
        return StringBuilder().also {
            ExportWriter(FakeLocRepository(), FakeActivityEstimateRepository(), FakeParkingMarkRepository(), FakeClassCorrectionRepository()).write(it, anExportHeader(), sender, Duration.ZERO)
        }.toString()
    }

    private fun me() = testSettingsRepository(documents = documents, spec = exportTestSpec).also {
        it.update(mapOf("tracking.fixIntervalSeconds" to 120, "detection.significancePercent" to 10.0, "map.timeRange" to "today"))
    }

    @Test
    fun theSendersNonDefaultValueIsApplied() = runTest {
        documents.files["content://export"] = senderExport()
        val mine = me()

        assertEquals(ImportResult.Imported, mine.importFrom("content://export"))

        assertEquals(30, mine.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun theSendersMapChoiceIsNotApplied() = runTest {
        documents.files["content://export"] = senderExport()
        val mine = me()

        mine.importFrom("content://export")

        assertEquals("today", mine.settings.value[SettingKeys.MAP_TIME_RANGE])
    }

    @Test
    fun aValueTheSenderLeftAtItsDefaultDoesNotOverwriteMine() = runTest {
        documents.files["content://export"] = senderExport()
        val mine = me()

        mine.importFrom("content://export")

        assertEquals(10.0, mine.settings.value[SettingKeys.SIGNIFICANCE_PERCENT], 0.0)
    }
}
