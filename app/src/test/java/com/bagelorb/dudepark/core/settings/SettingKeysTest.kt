package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.lang.reflect.ParameterizedType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingKeysTest {
    /** Every [SettingKey] of [SettingKeys] by name, with the type argument it was declared with (kept in the field's signature). */
    private val declared: List<Pair<String, Class<*>>> = SettingKeys::class.java.declaredFields
        .filter { it.type == SettingKey::class.java }
        .map { field ->
            field.isAccessible = true
            val key = field.get(SettingKeys) as SettingKey<*>
            key.name to (field.genericType as ParameterizedType).actualTypeArguments.single() as Class<*>
        }

    @Test
    fun everyKeyIsDefinedWithTheTypeItIsDeclaredWith() {
        declared.forEach { (name, type) ->
            val expected: Class<*> = when (testSettingsSpec.def(name).type) {
                SettingType.Int -> Int::class.javaObjectType
                SettingType.Double -> Double::class.javaObjectType
                SettingType.Bool -> Boolean::class.javaObjectType
                SettingType.Date -> LocalDate::class.java
                SettingType.Enum -> String::class.java
            }
            assertEquals(name, expected, type)
        }
    }

    /** The code reads every setting of the file, so each one has a key, and only one. */
    @Test
    fun theKeysAreExactlyTheSettingsOfTheDefaultsFile() {
        assertEquals(testSettingsSpec.defs.map { it.key }.sorted(), declared.map { it.first }.sorted())
    }
}
