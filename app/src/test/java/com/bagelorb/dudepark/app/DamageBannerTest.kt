package com.bagelorb.dudepark.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.DatabaseDamage
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.feature.account.DamageBanner
import com.bagelorb.dudepark.feature.map.parkings.HomeContent
import com.bagelorb.dudepark.feature.map.parkings.HomeLinks
import com.bagelorb.dudepark.feature.map.parkings.HomeSheetActions
import com.bagelorb.dudepark.feature.map.parkings.HomeUiState
import com.bagelorb.dudepark.feature.map.parkings.testRingRules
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

/** What Home says after the database got damaged, on the empty Home that it then is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class DamageBannerTest {
    private val copy = BackupCopy("content://copy/1", Instant.parse("2026-12-30T12:50:00Z"), 1_000)
    private val calls = mutableListOf<String>()

    private fun host(lastCopy: BackupCopy?, canRestore: Boolean = true) = ComposeHost {
        TestTheme {
            HomeContent(
                HomeUiState(CurrentParkings(), looks = emptyMap(), ring = testRingRules),
                HomeSheetActions({}, {}, {}, {}, {}, {}, {}, onFind = {}),
                HomeLinks({}, {}, {}, null), SnackbarHostState(), about = null,
                banner = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val onRestore = { calls += "restore" }
                        val damage = DatabaseDamage(lastCopy)
                        DamageBanner(damage, onRestore.takeIf { canRestore }, onDismiss = { calls += "dismiss" })
                    }
                },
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
    fun itSaysWhenAndOffersToRestoreTheLastCopy() {
        val host = host(copy)
        host.shoot("home-damaged")

        assertTrue(host.texts().any { it.startsWith("Last backup copy: ") })
        host.press("Restore from backup")
        host.press("Dismiss")

        assertEquals(listOf("restore", "dismiss"), calls)
    }

    @Test
    fun withoutACopyOfThisInstallOneCanStillBePicked() {
        val host = host(lastCopy = null)
        host.shoot("home-damaged-no-copy")

        assertFalse(host.texts().any { it.startsWith("Last backup copy: ") })
        assertTrue("Restore from backup" in host.texts())
    }

    @Test
    fun anAndroidWithoutBackupCopiesOffersNone() {
        assertFalse("Restore from backup" in host(lastCopy = null, canRestore = false).texts())
    }
}
