package com.bagelorb.dudepark.core.export

import android.content.ContentResolver
import android.provider.OpenableColumns
import androidx.core.net.toUri

/**
 * The file name the provider behind the document [uri] shows to the user, or null if it doesn't say. Blocking: call it off the main
 * thread.
 */
@Suppress("TooGenericExceptionCaught") // another app's provider: it may throw anything, and only the name in the banner is at stake
fun ContentResolver.displayNameOf(uri: String, log: (String) -> Unit): String? = try {
    query(uri.toUri(), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
} catch (e: Exception) {
    // Neither the uri nor the message: both can hold the file's name.
    log("Asking a shared file's name failed: ${e.javaClass.name}")
    null // the caller falls back to the end of the uri
}
