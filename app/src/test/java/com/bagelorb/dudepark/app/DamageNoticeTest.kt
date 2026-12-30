package com.bagelorb.dudepark.app

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.DatabaseDamage
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.FakeDatabaseDamageLog
import com.bagelorb.dudepark.core.testing.FakeDatabaseRestore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.feature.account.DamageBanner
import com.bagelorb.dudepark.feature.account.DamageNotice
import com.bagelorb.dudepark.feature.account.DamageSnackbar
import com.bagelorb.dudepark.feature.account.DamageViewModel
import com.bagelorb.dudepark.feature.account.damageActionsOf
import com.bagelorb.dudepark.feature.map.parkings.HomeContent
import com.bagelorb.dudepark.feature.map.parkings.HomeLinks
import com.bagelorb.dudepark.feature.map.parkings.HomeSheetActions
import com.bagelorb.dudepark.feature.map.parkings.HomeUiState
import com.bagelorb.dudepark.feature.map.parkings.testRingRules
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What Home says after the database got damaged: in its sheet when there is a copy and nothing else to show, else above the map. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class DamageNoticeTest {
    private val copy = BackupCopy("content://copy/1", Instant.parse("2026-12-30T12:50:00Z"), 1_000, BackupKind.FULL)
    private val log = FakeDatabaseDamageLog(DatabaseDamage(listOf(copy)))
    private val restore = FakeDatabaseRestore()
    private val viewModel by lazy { DamageViewModel(log, restore) }

    private fun host(isInSheet: Boolean = true, backupAvailable: Boolean = true, viewModel: DamageViewModel = this.viewModel) = ComposeHost {
        TestTheme {
            val state by viewModel.uiState.collectAsState()
            val actions = damageActionsOf(viewModel, state, backupAvailable)
            val snackbar = remember { SnackbarHostState() }
            DamageSnackbar(viewModel, snackbar)
            val shown = state
            HomeContent(
                HomeUiState(CurrentParkings(), looks = emptyMap(), ring = testRingRules),
                HomeSheetActions({}, {}, {}, {}, {}, {}, {}, onFind = {}),
                HomeLinks({}, {}, {}, null), snackbar, about = null,
                insteadOfNoParking = if (shown != null && isInSheet) ({ DamageNotice(shown, actions) }) else null,
                banner = { if (shown != null && !isInSheet) DamageBanner(shown, actions) },
            ) { }
        }
    }

    private fun ComposeHost.texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun ComposeHost.press(label: String) {
        val node = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        generateSequence(node) { it.parent }.first { SemanticsActions.OnClick in it.config }.config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }

    @Test
    fun anEmptyHomeIsAboutTheRestoreAndNotAboutAddingAVehicle() {
        val host = host()
        host.shoot("home-damaged")

        assertFalse("Nothing parked yet" in host.texts())
        assertFalse("Add vehicle" in host.texts())
        assertTrue(host.texts().any { it.startsWith("Last backup copy: ") })
        host.press("Restore from backup")
        assertEquals(listOf("content://copy/1"), restore.restored)
    }

    @Test
    fun whileItRestoresItSaysSo() {
        restore.gate = CompletableDeferred()
        val host = host()

        host.press("Restore from backup")
        host.shoot("home-damaged-restoring")

        assertTrue("Restoring…" in host.texts())
    }

    @Test
    fun aCopyThatCannotBeReadMakesItAskForAFile() {
        restore.result = RestoreResult.Unreadable
        val host = host()

        host.press("Restore from backup")
        host.shoot("home-damaged-unreadable")

        assertTrue("${host.texts()}", host.texts().any { it.startsWith("Backup copy of ") && it.endsWith(" couldn't be read") })
        host.press("Choose backup file…")
        assertEquals("the same file isn't tried again", listOf("content://copy/1"), restore.restored)
    }

    @Test
    fun aPickedFileThatCannotBeReadIsNotSaidToBeTheCopy() {
        restore.result = RestoreResult.Unreadable
        val host = host()

        viewModel.onFilesPicked(listOf("content://picked/1"))
        host.idle()

        assertTrue("This file couldn't be read as a Dude Park backup." in host.texts())
    }

    @Test
    fun dismissedItCanBeBroughtBack() {
        val host = host()

        host.press("Dismiss")
        host.shoot("home-damaged-dismissed")
        assertTrue("Restore later in Data & storage" in host.texts())
        assertTrue("Nothing parked yet" in host.texts())
        host.press("Undo")

        assertTrue("Restore from backup" in host.texts())
    }

    @Test
    fun afterTheRestoreHomeSaysThatTheBackupIsBack() {
        val host = host()

        host.press("Restore from backup")
        log.onDealtWith() // as the real restore does
        host.idle()

        host.shoot("home-damaged-restored")
        assertTrue("${host.texts()}", host.texts().any { it.startsWith("Backup of ") && it.endsWith(" restored") })
    }

    @Test
    fun withoutACopyItSaysSoAndLetsOnePickAFile() {
        log.damage.value = DatabaseDamage(emptyList())
        val host = host(isInSheet = false)
        host.shoot("home-damaged-no-copy")

        assertTrue(host.texts().containsAll(listOf("No backup copy known", "Choose backup file…", "Nothing parked yet")))
    }

    @Test
    fun aboveTheMapItIsTheSame() {
        val host = host(isInSheet = false)
        host.shoot("home-damaged-banner")

        assertTrue("Restore from backup" in host.texts())
    }

    @Test
    fun anAndroidWithoutBackupCopiesOffersNone() {
        log.damage.value = DatabaseDamage(emptyList())

        assertFalse("Choose backup file…" in host(isInSheet = false, backupAvailable = false).texts())
    }

    @Test
    fun whenOnlyTheOlderCopyIsBackItSaysWhichAndWhichIsNot() {
        val small = BackupCopy("content://small", Instant.parse("2026-12-30T18:00:00Z"), 10, BackupKind.SMALL)
        log.damage.value = DatabaseDamage(listOf(small, copy))
        val answers = object : DatabaseRestore {
            override suspend fun restore(uri: String): RestoreResult {
                if (uri == small.uri) return RestoreResult.Unreadable
                log.onRestored(uri)
                return RestoreResult.Restored(1, 0, 0, 0)
            }
        }
        val host = host(viewModel = DamageViewModel(log, answers))

        host.press("Restore from backup")
        host.shoot("home-damaged-partly-restored")

        assertTrue("${host.texts()}", host.texts().any { it.startsWith("Backup of ") && it.endsWith(" restored") })
        assertTrue(host.texts().any { it.startsWith("Backup copy of ") && it.endsWith(" couldn't be read") })
        assertFalse("The saved data was damaged, so the app started empty." in host.texts())
    }

    @Test
    fun aSmallLastCopySaysUpToWhenTheLocsComeBack() {
        val small = BackupCopy("content://small", Instant.parse("2026-12-30T18:00:00Z"), 10, BackupKind.SMALL)
        log.damage.value = DatabaseDamage(listOf(small, copy))
        val host = host()
        host.shoot("home-damaged-two-copies")
        assertTrue("${host.texts()}", host.texts().any { it.startsWith("Location history until ") })

        log.damage.value = DatabaseDamage(listOf(small))
        host.idle()

        assertTrue("Without location history" in host.texts())
    }
}
