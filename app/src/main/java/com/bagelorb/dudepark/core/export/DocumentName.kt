package com.bagelorb.dudepark.core.export

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns

/** The file name the provider behind the document [uri] shows to the user, or null if it doesn't say. Blocking: call it off the main thread. */
fun ContentResolver.displayNameOf(uri: String): String? = try {
    query(Uri.parse(uri), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
} catch (e: Exception) {
    null // a provider that refuses the query: the caller falls back to the end of the uri
}
