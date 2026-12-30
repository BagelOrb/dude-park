package com.bagelorb.dudepark.feature.account

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import com.bagelorb.dudepark.R

/** Puts [text] on the clipboard, and says so where Android itself doesn't (before 13). */
fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, R.string.about_copied, Toast.LENGTH_SHORT).show()
}
