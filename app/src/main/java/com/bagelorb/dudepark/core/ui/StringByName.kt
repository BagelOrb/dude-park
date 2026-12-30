package com.bagelorb.dudepark.core.ui

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * The string resource called [name]. The names of the setting strings are derived from the keys of the defaults file,
 * so they are looked up by name (a test checks that every setting has them); a missing one shows its name instead of crashing.
 */
@Composable
fun stringByName(name: String): String = LocalContext.current.stringByName(name)

/** The same outside a screen. */
@SuppressLint("DiscouragedApi") // the name is only known at run time, from the setting's key
fun Context.stringByName(name: String): String {
    val id = resources.getIdentifier(name, "string", packageName)
    return if (id == 0) name else getString(id)
}
