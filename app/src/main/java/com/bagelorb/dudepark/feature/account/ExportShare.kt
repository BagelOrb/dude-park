package com.bagelorb.dudepark.feature.account

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * The `ACTION_SEND` intent that shares [file] (an export in the cache's `exports/` folder): JSON through the app's
 * [FileProvider] (`res/xml/file_paths.xml`), with the grant for the receiving app to read it.
 */
fun exportShareIntent(context: Context, file: File): Intent {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(file.name, uri) // the chooser reads the grant from here
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
