package com.bagelorb.dudepark.core.exits

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class WithoutMessagesTest {
    private fun shared(vararg lines: String) = withoutMessages(lines.joinToString("\n"), "[left out]").lines()

    @Test
    fun theErrorsAndTheirPlacesInTheCodeStayWithoutTheMessages() {
        assertEquals(
            listOf(
                "java.lang.IllegalStateException: [left out]",
                "\tat com.bagelorb.dudepark.app.Main.<init>(Main.kt:12)",
                "\tat com.bagelorb.dudepark.app.Main\$\$ExternalSyntheticLambda0.run(D8\$\$SyntheticClass:0)",
                "\tat java.lang.reflect.Method.invoke(Native Method)",
                "\tSuppressed: java.io.IOException: [left out]",
                "\t\t... 3 more",
                "Caused by: java.lang.NullPointerException",
                "\t... 812 left out",
            ),
            shared(
                "java.lang.IllegalStateException: 52.1234, 4.5678",
                "\tat com.bagelorb.dudepark.app.Main.<init>(Main.kt:12)",
                "\tat com.bagelorb.dudepark.app.Main\$\$ExternalSyntheticLambda0.run(D8\$\$SyntheticClass:0)",
                "\tat java.lang.reflect.Method.invoke(Native Method)",
                "\tSuppressed: java.io.IOException: content://documents/my-trip.json",
                "\t\t... 3 more",
                "Caused by: java.lang.NullPointerException",
                "\t... 812 left out",
            ),
        )
    }

    @Test
    fun theOtherLinesOfAMessageAreLeftOut() {
        assertEquals(
            listOf("java.lang.IllegalStateException: [left out]", "\tat a.B.c(B.kt:1)"),
            shared("java.lang.IllegalStateException: first", "Home Street 1", "at home (yes)", "52.1234", "", "\tat a.B.c(B.kt:1)"),
        )
    }

    @Test
    fun anErrorThatDescribesItselfOtherwiseIsLeftOut() {
        assertEquals(listOf("[left out]", "Caused by: [left out]"), shared("52.1234: here", "Caused by: Home Street 1"))
    }
}
