package com.bagelorb.dudepark.feature.account

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class DataContentTest {
    private val actions = DataActions({}, {}, {}, {}, {}, {}, ExportDialogActions({}, {}, {}, {}, {}), {})

    @Test
    fun afterASmallCopyItSaysWhereTheLocsAre() {
        val result = RestoreResult.Restored(0, 0, 0, 0, marksAdded = 2, pinsAdded = 31, holdsLog = false)
        val host = ComposeHost { TestTheme { DataContent(DataUiState(restoreResult = result, settingsOutcome = SettingsRestoreOutcome.Applied), actions) } }
        host.shoot("data-restored-small")

        val texts = host.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
        assertTrue("$texts", texts.any { it.endsWith("For the locs, restore the newest full copy too.") })
    }
}
