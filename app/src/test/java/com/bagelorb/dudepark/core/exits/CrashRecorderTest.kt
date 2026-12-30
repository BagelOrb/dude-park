package com.bagelorb.dudepark.core.exits

import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class CrashRecorderTest {
    private val saved = mutableListOf<Crash>()
    private val handedOn = mutableListOf<Pair<Thread, Throwable>>()

    private fun recorder(maxWait: Duration = Duration.ofSeconds(10), save: (Crash) -> Unit = { saved += it }) =
        CrashRecorder("0.2-abc1234", TestClock(Instant.parse("2026-03-05T10:00:00Z")), { thread, error -> handedOn += thread to error }, maxWait, save)

    /** Lets [error] end a thread that [recorder] watches. */
    private fun crash(recorder: CrashRecorder, error: Throwable, before: () -> Unit = {}): Thread {
        val thread = Thread({
            before()
            throw error
        }, "worker")
        thread.uncaughtExceptionHandler = recorder
        thread.start()
        thread.join(20_000)
        return thread
    }

    private fun assertHandedOn(thread: Thread, error: Throwable) {
        assertEquals(1, handedOn.size)
        assertSame(thread, handedOn.single().first)
        assertSame(error, handedOn.single().second)
    }

    @Test
    fun anUncaughtErrorIsSavedAndHandedOn() {
        val error = IllegalStateException("boom", IllegalArgumentException("why"))
        val thread = crash(recorder(), error)

        val crash = saved.single()
        assertEquals(Instant.parse("2026-03-05T10:00:00Z"), crash.time)
        assertEquals("0.2-abc1234" to "worker", crash.appVersion to crash.thread)
        assertTrue(crash.stackTrace, crash.stackTrace.startsWith("java.lang.IllegalStateException: boom\n\tat "))
        assertTrue(crash.stackTrace, "Caused by: java.lang.IllegalArgumentException: why" in crash.stackTrace)
        assertHandedOn(thread, error)
    }

    @Test
    fun aFailureToSaveIsHandedOnAsTheFirstError() {
        val error = IllegalStateException("boom")

        assertHandedOn(crash(recorder { throw OutOfMemoryError("no room") }, error), error)
    }

    @Test
    fun anErrorThatCannotBeDescribedIsHandedOn() {
        val error = object : RuntimeException() {
            override val message: String get() = error("no message either")
        }

        assertHandedOn(crash(recorder(), error), error)
    }

    @Test
    fun aHangingSaveIsNotWaitedFor() {
        val never = CountDownLatch(1)
        val error = IllegalStateException("boom")

        assertHandedOn(crash(recorder(Duration.ofMillis(50)) { never.await() }, error), error)

        never.countDown()
    }

    @Test
    fun anInterruptedThreadIsSavedToo() {
        crash(recorder { Thread.sleep(50).also { _ -> saved += it } }, IllegalStateException("boom")) { Thread.currentThread().interrupt() }

        assertEquals(1, saved.size)
        assertEquals(1, handedOn.size)
    }

    @Test
    fun withoutAnotherHandlerItOnlySaves() {
        crash(CrashRecorder("0.2", TestClock(), next = null) { saved += it }, IllegalStateException("boom"))

        assertEquals(1, saved.size)
    }

    @Test
    fun aLongTraceIsCutInTheMiddleSoTheCauseAtTheEndStays() {
        fun deep(depth: Int): Nothing = if (depth == 0) error("deep") else deep(depth - 1)
        val cause = runCatching { deep(900) }.exceptionOrNull()!!
        crash(recorder(), IllegalStateException("x".repeat(100_000), IllegalStateException("middle", cause)))

        val trace = saved.single().stackTrace
        assertTrue("${trace.length}", trace.length < 40_000)
        assertTrue(trace.startsWith("java.lang.IllegalStateException: xxx"))
        assertTrue("Caused by: java.lang.IllegalStateException: deep" in trace)
    }
}
