package com.bagelorb.dudepark.core.model

/** What the About tab shows: the app's version name, the git commit it was built from, and the Room database version. */
data class AppVersion(val name: String, val databaseVersion: Int, val commit: String)
