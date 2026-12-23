package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.settings.SettingsDocuments
import com.bagelorb.dudepark.core.settings.SettingsMigration
import com.bagelorb.dudepark.core.settings.SettingsMigrations
import com.bagelorb.dudepark.core.settings.SettingsMirror
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.SettingsSpec
import com.bagelorb.dudepark.core.settings.SettingsStore
import java.io.File
import java.io.IOException

/** The defaults the app ships, read from the source tree (Gradle runs unit tests in the app module directory): tests and app use the same defaults. */
val testSettingsSpec: SettingsSpec = SettingsSpec.parse(File("src/main/assets/settings/defaults.json").readText())

/** A settings store in memory, holding the text of the user file. */
class InMemorySettingsStore(var text: String? = null) : SettingsStore {
    var writes = 0
        private set

    /** The texts set aside, oldest first. */
    val aside = mutableListOf<String>()

    /** How many of the next reads fail, and whether setting aside does. */
    var failingReads = 0
    var isSetAsideFailing = false

    override fun read(): String? {
        if (failingReads > 0) {
            failingReads--
            throw IOException("Cannot read the settings")
        }
        return text
    }

    override fun setAside() {
        if (isSetAsideFailing) throw IOException("Cannot set aside")
        text?.let { aside += it }
        text = null
    }

    override fun hasSetAside() = aside.isNotEmpty()

    override fun write(text: String) {
        this.text = text
        writes++
    }
}

/** Documents (the files the user picks) in memory, by uri; reading a missing one fails like a real provider. */
class FakeSettingsDocuments : SettingsDocuments {
    val files = mutableMapOf<String, String>()

    override fun read(uri: String): String = files[uri] ?: throw IOException("No such document $uri")

    override fun write(uri: String, text: String) {
        files[uri] = text
    }
}

/** A repository over the shipped defaults and an in-memory store, with [overrides] applied (as if the user had set them). */
fun testSettingsRepository(
    store: InMemorySettingsStore = InMemorySettingsStore(),
    documents: FakeSettingsDocuments = FakeSettingsDocuments(),
    overrides: Map<String, Any?> = emptyMap(),
    mirror: SettingsMirror = NoSettingsMirror,
    spec: SettingsSpec = testSettingsSpec,
    migrations: List<SettingsMigration> = SettingsMigrations.STEPS,
    log: (String) -> Unit = {},
): SettingsRepository = SettingsRepository(spec, store, documents, mirror, migrations, log).also { repository ->
    if (overrides.isNotEmpty()) repository.update(overrides)
}
