package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SettingsSpecTest {
    @Test
    fun theRealDefaultsFileParses() {
        val spec = SettingsSpec.parse(DEFAULTS_JSON)

        assertEquals(3, spec.version)
        assertEquals(60, spec.def("tracking.fixIntervalSeconds").default)
    }

    @Test
    fun everyDefaultOfTheRealFileIsInsideItsOwnRange() {
        val spec = SettingsSpec.parse(DEFAULTS_JSON)

        spec.defs.forEach { def -> assertEquals(def.key, CheckResult.Ok(def.default), def.check(def.default)) }
    }

    @Test
    fun aDefinitionHasTypeUnitRangeAndGroup() {
        val def = SettingsSpec.parse(DEFAULTS_JSON).def("detection.significancePercent")

        assertEquals(SettingType.Double, def.type)
        assertEquals("%", def.unit)
        assertEquals(0.1, def.min!!, 0.0)
        assertEquals(20.0, def.max!!, 0.0)
        assertEquals("detection", def.group)
    }

    @Test
    fun anEnumHasItsOptionsAndADateDefaultsToNull() {
        val spec = SettingsSpec.parse(DEFAULTS_JSON)

        assertEquals(listOf("today", "last24h", "last7d", "all", "custom"), spec.def("map.timeRange").options)
        assertNull(spec.def("map.customFirstDay").default)
    }

    @Test
    fun aDefaultOutsideItsRangeIsRejected() {
        val json = """{"version":2,"settings":[{"key":"a.b","type":"int","default":5,"min":10,"max":20,"group":"a"}]}"""

        assertThrows(IllegalArgumentException::class.java) { SettingsSpec.parse(json) }
    }

    @Test
    fun aDuplicateKeyIsRejected() {
        val one = """{"key":"a.b","type":"bool","default":true,"group":"a"}"""

        assertThrows(IllegalArgumentException::class.java) { SettingsSpec.parse("""{"version":2,"settings":[$one,$one]}""") }
    }

    @Test
    fun aDefaultsFileThatIsNoJsonObjectIsRejected() {
        for (text in listOf("", "{", "[]", "1")) {
            val error = assertThrows(IllegalArgumentException::class.java) { SettingsSpec.parse(text) }

            assertEquals("defaults.json is not a JSON object", error.message)
        }
    }

    companion object {
        /** The file the app ships, read from the source tree: the tests and the app use the same defaults. */
        val DEFAULTS_JSON: String = File("src/main/assets/settings/defaults.json").readText()
    }
}
