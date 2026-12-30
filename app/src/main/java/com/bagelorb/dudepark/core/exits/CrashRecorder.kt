package com.bagelorb.dudepark.core.exits

import android.util.Log
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Clock
import java.time.Duration

/**
 * Saves each uncaught error with [save] and then always hands it on to [next], Android's own handler, which ends the app. It never throws,
 * and waits at most [maxWait] for [save], which runs on a thread of its own because a disk or lock may hang. An error for want of threads
 * is therefore handed on without being saved.
 */
class CrashRecorder(
    private val appVersion: String,
    private val clock: Clock,
    private val next: Thread.UncaughtExceptionHandler?,
    private val maxWait: Duration = MAX_WAIT,
    private val save: (Crash) -> Unit,
) : Thread.UncaughtExceptionHandler {
    @Suppress("TooGenericExceptionCaught") // whatever goes wrong here, the error itself must still reach the next handler
    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            record(thread.name, error)
        } catch (failure: Throwable) {
            logFailure(failure)
        } finally {
            next?.uncaughtException(thread, error)
        }
    }

    private fun record(threadName: String, error: Throwable) {
        val writer = Thread({ save(Crash(clock.instant(), appVersion, threadName, traceOf(error))) }, "crash-recorder")
        // Its own handler, or a failure to save would come back here as a new crash.
        writer.setUncaughtExceptionHandler { _, failure -> logFailure(failure) }
        writer.isDaemon = true
        val wasInterrupted = Thread.interrupted() // else join doesn't wait
        writer.start()
        writer.join(maxWait.toMillis())
        if (wasInterrupted) Thread.currentThread().interrupt()
    }

    /** Only the class: the message may hold what the app was working on. */
    private fun logFailure(failure: Throwable) {
        runCatching { Log.w("Crash", "Not recorded: ${failure.javaClass.name}") }
    }

    companion object {
        private val MAX_WAIT: Duration = Duration.ofSeconds(2)

        /** Records from now on every uncaught error of any thread in [log]. */
        fun install(log: CrashLog, appVersion: String, clock: Clock) = Thread.setDefaultUncaughtExceptionHandler(
            CrashRecorder(appVersion, clock, Thread.getDefaultUncaughtExceptionHandler(), save = log::save),
        )
    }
}

private const val MAX_LINE_CHARS = 1000
private const val MAX_TRACE_CHARS = 60_000
private const val FIRST_FRAMES = 40
private const val LAST_FRAMES = 20

/** The stack trace of [error] and its causes. Of each, a long row of frames (endless recursion) loses its middle. */
private fun traceOf(error: Throwable): String {
    val lines = StringWriter().also { error.printStackTrace(PrintWriter(it, true)) }.toString().trimEnd().lines()
    val shortened = mutableListOf<String>()
    var at = 0
    while (at < lines.size) {
        val frames = lines.subList(at, lines.size).takeWhile { it.trimStart().startsWith("at ") }
        if (frames.size > FIRST_FRAMES + LAST_FRAMES) {
            shortened += frames.take(FIRST_FRAMES)
            shortened += "\t... ${frames.size - FIRST_FRAMES - LAST_FRAMES} left out"
            shortened += frames.takeLast(LAST_FRAMES)
        } else {
            shortened += frames
        }
        at += frames.size
        if (at < lines.size) shortened += lines[at++].take(MAX_LINE_CHARS)
    }
    return shortened.joinToString("\n").take(MAX_TRACE_CHARS)
}
