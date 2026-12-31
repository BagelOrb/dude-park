package com.bagelorb.dudepark.feature.account

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.exits.AppExit
import com.bagelorb.dudepark.core.exits.Crash
import com.bagelorb.dudepark.core.exits.ExitReason
import com.bagelorb.dudepark.core.exits.PastExits
import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w400dp-h3400dp-xhdpi") // tall: all of About at once
@Category(TestKind.Screen::class)
class PastExitsSectionTest {
    private val data = AboutData(
        version = AppVersion(name = "0.2-abc1234", code = 123456, databaseVersion = 2, commit = "abc1234"), settingsVersion = 1,
        installId = "0a1b2c3d", deviceModel = "Pixel 9", androidRelease = "15", apiLevel = 35, playServicesVersion = "24.30.12",
        activityRecognition = ActivityRecognitionStatus.Available, maplibreVersion = "13.8.0", tilesHost = "tiles.example.org",
        permissions = PermissionStates(
            LocationAccess.Precise, backgroundLocation = true, notifications = true, activityRecognition = true, backgroundRestricted = false,
        ),
        locCount = 1234, estimateCount = 56, parkingMarkCount = 3, oldestLoc = null, databaseSizeBytes = 4096, lastBackupAt = null,
        lastFullBackupAt = null,
        importedFile = null,
    )

    private val trace = "java.lang.IllegalStateException: no row for loc 52.1234\n" +
        "\tat com.bagelorb.dudepark.core.pins.ParkPinKeeper\$look\$2.invokeSuspend(ParkPinKeeper.kt:112)\n" +
        "\tat kotlin.coroutines.jvm.internal.BaseContinuationImpl.resumeWith(ContinuationImpl.kt:33)\n" +
        "\tat android.os.Looper.loop(Looper.java:317)\n\tat java.lang.reflect.Method.invoke(Native Method)"

    private val past = PastExits(
        listOf(
            Crash(Instant.parse("2026-03-05T10:00:07Z"), "0.2-abc1234", "main", trace),
            Crash(Instant.parse("2026-03-01T08:30:00Z"), "0.2-abc1233", "main", "android.database.sqlite.SQLiteDatabaseCorruptException"),
        ),
        listOf(
            AppExit(Instant.parse("2026-03-05T10:00:08Z"), ExitReason.ERROR, 4, "crash"),
            AppExit(Instant.parse("2026-03-04T03:12:40Z"), ExitReason.TOO_MANY_RESOURCES, 9, "excessive cpu 45000 during 300000"),
            AppExit(Instant.parse("2026-03-03T19:44:10Z"), ExitReason.SIGNAL, 9, null),
            AppExit(Instant.parse("2026-03-02T19:44:10Z"), ExitReason.BY_USER, 10, "remove task"),
        ),
    )

    private fun show(past: PastExits?) = ComposeHost { TestTheme { AboutContent(AboutUiState(data, past)) } }

    private fun ComposeHost.texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun ComposeHost.press(label: String) {
        val node = nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(label) } }
        generateSequence(node) { it.parent }.first { SemanticsActions.OnClick in it.config }.config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }

    @Test
    fun pressingAnErrorShowsItsTraceAndPressingAgainHidesIt() {
        val host = show(past)
        host.shoot("about-past-exits")
        assertFalse(trace in host.texts())

        host.press("IllegalStateException")
        host.shoot("about-past-exits-trace")
        assertTrue(trace in host.texts())

        host.press("IllegalStateException")
        assertFalse(trace in host.texts())
    }

    @Test
    fun theReasonsOfTheExitsAreInWords() {
        val texts = show(past).texts()

        assertTrue("$texts", texts.containsAll(listOf("error", "too much battery or memory", "killed (signal 9)", "by the user or an update")))
    }

    @Test
    fun theExitsComeBeforeTheErrorsWhoseTracesAreLong() {
        val texts = show(past).texts()

        assertTrue("$texts", texts.indexOf("App closed") in 0 until texts.indexOf("Errors"))
    }

    @Test
    fun whereAndroidKeepsNoListTheExitsShowADash() {
        val host = show(past.copy(exits = null))
        host.shoot("about-exits-unknown")

        val texts = host.texts()
        assertEquals("—", texts[texts.indexOf("App closed") + 1])
    }

    @Test
    fun withoutErrorsItSaysNone() {
        val host = show(PastExits(emptyList(), emptyList()))
        host.shoot("about-no-past-exits")

        assertTrue(host.texts().containsAll(listOf("Errors", "App closed")))
    }

    @Test
    fun copyAllAddsTheErrorsWithoutTheirMessages() {
        show(past).press("Copy all")

        val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
        val copied = clipboard.primaryClip!!.getItemAt(0).text.toString()
        assertTrue(copied, "Version name: 0.2-abc1234" in copied && "ParkPinKeeper.kt:112" in copied)
        assertFalse(copied, "52.1234" in copied)
    }
}
