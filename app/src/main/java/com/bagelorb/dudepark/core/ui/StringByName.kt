package com.bagelorb.dudepark.core.ui

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/**
 * The string resource called [name]. The names of the setting strings are derived from the keys of the defaults file,
 * so they are looked up by name (a test checks that every setting has them); a missing one shows its name instead of crashing.
 */
@SuppressLint("DiscouragedApi") // the name is only known at run time, from the setting's key
@Composable
fun stringByName(name: String): String {
    val context = LocalContext.current
    val id = context.resources.getIdentifier(name, "string", context.packageName)
    return if (id == 0) name else stringResource(id)
}
