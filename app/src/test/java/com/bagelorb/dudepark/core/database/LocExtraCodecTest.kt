package com.bagelorb.dudepark.core.database

import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class LocExtraCodecTest {
    @Test
    fun theSpeedAccuracyIsWrittenAsAJsonKey() {
        assertEquals("""{"speedAccuracy":0.75}""", LocExtraCodec.encode(LocExtra(0.75f)))
    }

    @Test
    fun nothingToSayIsNoText() {
        assertNull(LocExtraCodec.encode(null))
        assertNull(LocExtraCodec.encode(LocExtra(null)))
    }

    @Test
    fun anUnusableValueIsNotWritten() {
        assertNull(LocExtraCodec.encode(LocExtra(Float.NaN)))
        assertNull(LocExtraCodec.encode(LocExtra(-1f)))
    }

    @Test
    fun theSpeedAccuracyIsReadBackAlsoBesideUnknownKeys() {
        assertEquals(LocExtra(0.75f), LocExtraCodec.decode("""{"speedAccuracy":0.75}"""))
        assertEquals(LocExtra(0f), LocExtraCodec.decode("""{"satellites": 9, "speedAccuracy": 0, "of": {"a": []}}"""))
    }

    @Test
    fun everythingElseIsAbsent() {
        val texts = listOf(
            null, "", "   ", "not JSON", "{", "[1]", "3", "\"speedAccuracy\"", "null", "{}", """{"satellites": 9}""",
            """{"speedAccuracy": "0.75"}""", """{"speedAccuracy": true}""", """{"speedAccuracy": null}""",
            """{"speedAccuracy": {}}""", """{"speedAccuracy": [1]}""", """{"speedAccuracy": -0.5}""",
            """{"speedAccuracy": NaN}""", """{"speedAccuracy": 1e99}""", "[".repeat(100_000),
        )

        for (text in texts) assertNull(text?.take(40), LocExtraCodec.decode(text))
    }
}
