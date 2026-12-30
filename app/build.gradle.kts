plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// App version from git: the version code is the HEAD commit's committer time in whole
// minutes since 2025-01-01T00:00Z, so every later commit builds a higher version
// (docs/development/build.md, Versions). providers.exec keeps the configuration cache valid.
fun gitOutput(vararg args: String): String? = try {
    providers.exec {
        commandLine("git", *args)
        workingDir = rootProject.projectDir
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().ifEmpty { null }
} catch (e: Exception) {
    null // no git on the PATH
}

val gitSha: String? = gitOutput("rev-parse", "--short=7", "HEAD")
val gitCommitTime: Long? = gitOutput("log", "-1", "--format=%ct")?.toLongOrNull()
val gitDirty: Boolean = gitOutput("status", "--porcelain") != null
val appVersionCode: Int = gitCommitTime?.let { ((it - 1735689600L) / 60).toInt() } ?: 1
val appVersionName: String = "0.2-${gitSha ?: "unknown"}" + if (gitDirty) "-dirty" else ""

/** The JUnit category of a kind of test as it is written in `-Pkinds`; an unknown one fails the build. */
fun testCategory(kind: String): String {
    val names = listOf("Logic", "ViewModel", "Android", "Database", "Screen", "Simulation").associateBy { it.lowercase() }
    val name = names[kind] ?: throw GradleException("Unknown kind of test '$kind'; use ${names.keys.joinToString()}")
    return "com.bagelorb.dudepark.core.testing.TestKind\$$name"
}

android {
    namespace = "com.bagelorb.dudepark"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bagelorb.dudepark"
        minSdk = 24
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "GIT_SHA", "\"${gitSha ?: "unknown"}\"")
        // One source for the MapLibre version: gradle/libs.versions.toml; the About overview shows it.
        buildConfigField("String", "MAPLIBRE_VERSION", "\"${libs.versions.maplibre.get()}\"")

        // Only the owner's test phone (Galaxy S25 FE, arm64) is supported for now:
        // packaging one ABI keeps the APK small. See TODO.md before supporting more devices.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // One committed debug key, so every debug APK (local and CI) updates the installed one in place
    // and keeps its data. Public on purpose: replace it before any public release.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // java.time on minSdk 24
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Robolectric downloads its Android jars (200 MB) itself, outside Gradle's repositories. Google's mirror of
        // Maven Central has them too, and doesn't refuse busy machines with a 429 (docs/development/testing.md).
        unitTests.all {
            // CI's log otherwise has only the line that failed, not the numbers.
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            it.systemProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2",
            )
            // A run of scripts/ui-shots.py in another look doesn't count as a normal one.
            it.inputs.property("shots", providers.environmentVariable("DUDEPARK_SHOTS").orElse(""))
            // -Pkinds=logic,database runs only those kinds of tests (docs/development/testing.md#choosing-tests).
            val kinds = providers.gradleProperty("kinds").orNull?.split(",").orEmpty()
            it.useJUnit { includeCategories(*kinds.map(::testCategory).toTypedArray()) }
        }
    }

    lint {
        warningsAsErrors = true
        // These change by themselves when something new is released: reported, never failing.
        informational += listOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "OldTargetApi")
        // Google's Play SDK Index judges dependency versions too.
        informational += listOf("OutdatedLibrary", "RiskyLibrary", "PlaySdkIndexDeprecated", "PlaySdkIndexNonCompliant")
        informational += listOf("PlaySdkIndexVulnerability", "PlaySdkIndexGenericIssues")
        // Only the owner's arm64 phone is supported (see abiFilters above).
        disable += "ChromeOsAbiSupport"
        // A check that a dependency ships for the Timber logger, which the app doesn't use.
        disable += "LogNotTimber"
    }

    // Robolectric unit tests only see the assets of the main variant, so the exported Room schemas that
    // MigrationTestHelper reads are packaged into the debug build (a few KB); release builds don't get them.
    sourceSets["debug"].assets.srcDir("$projectDir/schemas")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // Main and test code: a new compiler warning fails the build.
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.play.services.location)
    implementation(libs.maplibre.android.sdk)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
}
