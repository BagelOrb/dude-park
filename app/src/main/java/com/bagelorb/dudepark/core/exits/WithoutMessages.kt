package com.bagelorb.dudepark.core.exits

private val HEADER = Regex("""(\s*(?:Caused by: |Suppressed: )?)([A-Za-z_][\w$]*(?:\.[A-Za-z_][\w$]*)+)(:.*)?""")
private val CAUSE = Regex("""(\s*(?:Caused by: |Suppressed: )).*""")
private val FRAME = Regex("""\s*at [\w$.<>/@-]+\([\w$ .-]+(:\d+)?\)|\s*\.\.\. \d+ (more|left out)""")

/**
 * [stackTrace] with [placeholder] for the message of each error, which may say where the user was or what a file is called. Of a message of
 * more lines the others go: only what is surely an error's class or a place in the code stays.
 */
fun withoutMessages(stackTrace: String, placeholder: String): String = stackTrace.lines().mapIndexedNotNull { index, line ->
    val cause = CAUSE.matchEntire(line)
    when {
        FRAME.matches(line) -> line

        index == 0 || cause != null -> HEADER.matchEntire(line)?.destructured?.let { (lead, type, message) ->
            if (message.isEmpty()) "$lead$type" else "$lead$type: $placeholder"
        } ?: (cause?.groupValues?.get(1).orEmpty() + placeholder)

        else -> null
    }
}.joinToString("\n")
