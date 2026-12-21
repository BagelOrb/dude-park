package com.bagelorb.dudepark.core.export

private const val FIRST_PRINTABLE = ' '

/** Appends [value] as a JSON string: in quotes, with `"`, `\` and the control characters below U+0020 escaped. */
fun Appendable.appendJsonString(value: String): Appendable {
    append('"')
    for (c in value) {
        when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c == '\b' -> append("\\b")
            c == '\u000c' -> append("\\f")
            c < FIRST_PRINTABLE -> append("\\u").append(c.code.toString(HEX_RADIX).padStart(HEX_DIGITS, '0'))
            else -> append(c)
        }
    }
    return append('"')
}

private const val HEX_RADIX = 16
private const val HEX_DIGITS = 4
