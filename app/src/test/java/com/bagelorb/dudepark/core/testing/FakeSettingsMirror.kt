package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.settings.SettingsMirror

/** Remembers every text handed to it; throws from [write] when [failing]. */
class FakeSettingsMirror : SettingsMirror {
    val written = mutableListOf<String>()
    var failing = false
    var flushes = 0

    /** What [read] gives: the copy from before; [unreadable] makes it throw. */
    var copy: String? = null
    var unreadable = false

    var reads = 0

    override suspend fun read(): String? {
        reads++
        if (unreadable) error("database is broken")
        return copy
    }

    override fun write(text: String) {
        if (failing) error("mirror is broken")
        written += text
    }

    override suspend fun flush() {
        flushes++
    }
}

/** No copy is kept. */
object NoSettingsMirror : SettingsMirror {
    override suspend fun read(): String? = null

    override fun write(text: String) = Unit

    override suspend fun flush() = Unit
}
