package com.bagelorb.dudepark.core.model

/** What the About tab shows of the build: version name and code, the Room database version and the git commit it was built from. */
data class AppVersion(val name: String, val code: Int, val databaseVersion: Int, val commit: String)
