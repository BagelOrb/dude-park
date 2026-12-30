package com.bagelorb.dudepark.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real application records an error that nobody catches, and what About reads has it. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class CrashInAboutTest {
    private val application = ApplicationProvider.getApplicationContext<Context>() as DudeParkApplication

    @After
    fun tearDown() = Thread.setDefaultUncaughtExceptionHandler(null)

    @Test
    fun anUncaughtErrorIsAmongThePastExits() {
        val thread = Thread({ error("forced") }, "worker")
        thread.start()
        thread.join()

        val crash = runBlocking { application.container.exitHistory.read() }.crashes.single()
        assertTrue(crash.stackTrace, crash.stackTrace.startsWith("java.lang.IllegalStateException: forced\n\tat com.bagelorb.dudepark.app."))
    }
}
