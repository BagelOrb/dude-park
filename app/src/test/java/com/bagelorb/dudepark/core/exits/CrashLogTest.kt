package com.bagelorb.dudepark.core.exits

import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder

@Category(TestKind.Logic::class)
class CrashLogTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val folder get() = File(temporary.root, "crashes")
    private val log get() = CrashLog(folder) // a new one each time, as after a restart

    private fun crash(time: String, stackTrace: String = "java.lang.IllegalStateException: boom\n\tat a.B.c(B.kt:1)") =
        Crash(Instant.parse(time), "0.2-abc1234", "main", stackTrace)

    @Test
    fun withoutCrashesItIsEmpty() {
        assertEquals(emptyList<Crash>(), log.read())
    }

    @Test
    fun aSavedCrashIsThereAfterARestart() {
        val crash = crash("2026-03-05T10:00:00.123Z")

        log.save(crash)

        assertEquals(listOf(crash), log.read())
    }

    @Test
    fun theLastFiveAreKeptNewestFirst() {
        (1..7).forEach { log.save(crash("2026-03-0${it}T10:00:00Z")) }

        assertEquals(listOf(7, 6, 5, 4, 3).map { Instant.parse("2026-03-0${it}T10:00:00Z") }, log.read().map { it.time })
    }

    @Test
    fun aCrashIsKeptWhenTheClockWasSetBack() {
        (1..5).forEach { log.save(crash("2026-03-0${it}T10:00:00Z")) }

        log.save(crash("2020-01-01T00:00:00Z"))

        assertEquals(Instant.parse("2020-01-01T00:00:00Z"), log.read().last().time)
        assertEquals(5, log.read().size)
    }

    @Test
    fun twoCrashesInOneMillisecondAreBothKept() {
        log.save(crash("2026-03-05T10:00:00Z", "first"))
        log.save(crash("2026-03-05T10:00:00Z", "second"))

        assertEquals(setOf("first", "second"), log.read().map { it.stackTrace }.toSet())
    }

    @Test
    fun aDamagedFileHidesNoOtherCrash() {
        val crash = crash("2026-03-05T10:00:00Z")
        log.save(crash)
        File(folder, "1.txt").writeText("half")

        assertEquals(listOf(crash), log.read())
    }

    @Test
    fun aThreadNameOfTwoLinesStaysInItsPlace() {
        log.save(crash("2026-03-05T10:00:00Z", "trace").copy(thread = "a\nb"))

        assertEquals("a b" to "trace", log.read().single().let { it.thread to it.stackTrace })
    }
}
