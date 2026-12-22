package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.settings.SettingsMirror

/** Remembers every text handed to it; throws from [write] when [failing]. */
class FakeSettingsMirror : SettingsMirror {
    val written = mutableListOf<String>()
    var failing = false
    var flushes = 0

    override fun write(text: String) {
        if (failing) throw IllegalStateException("mirror is broken")
        written += text
    }

    override suspend fun flush() {
        flushes++
    }
}

/** No copy is kept. */
object NoSettingsMirror : SettingsMirror {
    override fun write(text: String) = Unit

    override suspend fun flush() = Unit
}
