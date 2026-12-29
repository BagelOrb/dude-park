package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class JsonEscapeTest {
    private fun quoted(text: String) = StringBuilder().also { it.appendJsonString(text) }.toString()

    @Test
    fun plainTextIsOnlyQuoted() {
        assertEquals("\"fused\"", quoted("fused"))
    }

    @Test
    fun aQuoteIsEscaped() {
        assertEquals("\"say \\\"hi\\\"\"", quoted("say \"hi\""))
    }

    @Test
    fun aBackslashIsEscaped() {
        assertEquals("\"C:\\\\dir\"", quoted("C:\\dir"))
    }

    @Test
    fun theShortControlCharactersUseTheirShortEscapes() {
        assertEquals("\"\\n\\r\\t\\b\\f\"", quoted("\n\r\t\b\u000c"))
    }

    @Test
    fun otherControlCharactersUseFourDigitHexEscapes() {
        assertEquals("\"\\u0000\\u0001\\u001f\"", quoted("\u0000\u0001\u001f"))
    }

    @Test
    fun aSlashAndNonAsciiTextAreWrittenAsTheyAre() {
        assertEquals("\"a/b é 😀\"", quoted("a/b é 😀"))
    }

    @Test
    fun theEmptyStringIsTwoQuotes() {
        assertEquals("\"\"", quoted(""))
    }
}
