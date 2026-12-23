package com.bagelorb.dudepark.core.settings

import android.content.ContentResolver
import androidx.core.net.toUri
import java.io.FileNotFoundException
import java.io.IOException

/**
 * [SettingsDocuments] on the Storage Access Framework: the URIs come from the system file pickers and from other apps that share
 * a file. Whatever the provider behind one throws, the caller gets an [IOException] with it as the cause.
 */
class ContentResolverSettingsDocuments(private val resolver: ContentResolver) : SettingsDocuments {
    override fun read(uri: String): String = asIoFailure("Cannot read $uri") {
        resolver.openInputStream(uri.toUri())?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw FileNotFoundException("Cannot open $uri")
    }

    override fun write(uri: String, text: String) = asIoFailure("Cannot write $uri") {
        // "wt": truncate, so a shorter text doesn't leave the end of an older longer one behind.
        val stream = resolver.openOutputStream(uri.toUri(), "wt") ?: throw IOException("Cannot open $uri for writing")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    @Suppress("TooGenericExceptionCaught") // another app's provider: it may throw anything, e.g. SecurityException without a grant
    private fun <T> asIoFailure(message: String, block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException("$message: $e", e)
    }
}
