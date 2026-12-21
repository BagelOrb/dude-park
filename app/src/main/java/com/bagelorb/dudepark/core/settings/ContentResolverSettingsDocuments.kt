package com.bagelorb.dudepark.core.settings

import android.content.ContentResolver
import android.net.Uri
import java.io.FileNotFoundException
import java.io.IOException

/** [SettingsDocuments] on the Storage Access Framework: the URIs come from the system file pickers. */
class ContentResolverSettingsDocuments(private val resolver: ContentResolver) : SettingsDocuments {
    override fun read(uri: String): String =
        resolver.openInputStream(Uri.parse(uri))?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw FileNotFoundException("Cannot open $uri")

    override fun write(uri: String, text: String) {
        // "wt": truncate, so a shorter text doesn't leave the end of an older longer one behind.
        val stream = resolver.openOutputStream(Uri.parse(uri), "wt") ?: throw IOException("Cannot open $uri for writing")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}
