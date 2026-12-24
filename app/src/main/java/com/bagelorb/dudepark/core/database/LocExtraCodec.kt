package com.bagelorb.dudepark.core.database

import com.bagelorb.dudepark.core.model.LocExtra
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The text of the column `extra`: a JSON object with one key per known fact of a [LocExtra]. */
internal object LocExtraCodec {
    fun encode(extra: LocExtra?): String? {
        val usable = LocExtra.of(extra?.speedAccuracyMetersPerSecond) ?: return null
        return JsonObject(mapOf(SPEED_ACCURACY to JsonPrimitive(usable.speedAccuracyMetersPerSecond))).toString()
    }

    /** The known facts in [text]. Anything else (unknown keys, a wrong type, text that isn't JSON) is absent, never an error. */
    fun decode(text: String?): LocExtra? {
        val facts = text?.let(::parse) as? JsonObject ?: return null
        val speedAccuracy = (facts[SPEED_ACCURACY] as? JsonPrimitive)?.takeUnless { it.isString }?.content
        return LocExtra.of(speedAccuracy?.toFloatOrNull())
    }

    private fun parse(text: String): JsonElement? = try {
        Json.parseToJsonElement(text)
    } catch (_: SerializationException) {
        null
    } catch (_: StackOverflowError) {
        // The parser recurses once per nested list.
        null
    }

    private const val SPEED_ACCURACY = "speedAccuracy"
}
