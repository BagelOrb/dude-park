package com.bagelorb.dudepark.core.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Every setting of the defaults file has its text in the string resources, named after the key. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class SettingsStringsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun missing(names: List<String>): List<String> =
        names.filter { context.resources.getIdentifier(it, "string", context.packageName) == 0 }

    @Test
    fun everySettingHasATitleAndASummary() {
        val names = testSettingsSpec.defs.flatMap { listOf(settingStringName(it.key, "title"), settingStringName(it.key, "summary")) }

        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun everyEnumOptionHasALabel() {
        val names = testSettingsSpec.defs.flatMap { def -> def.options.map { settingOptionStringName(def.key, it) } }

        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun everyGroupHasASectionTitle() {
        val names = testSettingsSpec.defs.map { "settings_section_${it.group}" }.distinct()

        assertEquals(emptyList<String>(), missing(names))
    }

    @Test
    fun noSettingTextIsLeftOver() {
        val used = testSettingsSpec.defs.flatMap { def ->
            listOf(settingStringName(def.key, "title"), settingStringName(def.key, "summary"), "settings_section_${def.group}") +
                def.options.map { settingOptionStringName(def.key, it) }
        }
        val present = R.string::class.java.fields.map { it.name }.filter { Regex("(setting|settings_section)_.*").matches(it) }

        assertEquals(emptyList<String>(), present - used.toSet())
    }

    @Test
    fun theResourceNameIsDerivedFromTheKey() {
        assertEquals("setting_detection_maxGapMinutes_title", settingStringName("detection.maxGapMinutes", "title"))
        assertEquals("setting_map_timeRange_option_last24h", settingOptionStringName("map.timeRange", "last24h"))
    }
}
