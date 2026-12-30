# Technology

## Platform
Native Android in **Kotlin**.

The core of the app is recording location in the background for long periods
and detecting changes of transport mode. Both rely on Android-specific APIs
(a foreground service with a location type, background location permission, Activity
Recognition), so we use them directly rather than through a framework layer.

## In use now
AndroidX with Jetpack Compose (Material 3, Compose BOM 2025.06.01),
`activity-compose` 1.10.1, `lifecycle-viewmodel-compose`/`lifecycle-runtime-compose`
2.9.1, `core-ktx` 1.16.0, kotlinx-coroutines 1.10.2, core library desugaring
(`java.time` on minSdk 24). Tests: JUnit 4.13.2, kotlinx-coroutines-test,
Turbine 1.2.1, Robolectric 4.15.1, Roborazzi 1.84.0 (only for [pictures of the screens](../development/ui-shots.md)), `androidx.test:core-ktx` 1.6.1. Data and
location: Room 2.8.5 (with KSP 2.2.0-2.0.2, schema exported to
`app/schemas/`) and Play Services Location 21.3.0 (fused provider). Map and navigation: MapLibre Native Android 13.8.0 (`org.maplibre.gl:android-sdk`; the stable numbered line, not the `-globe`/`-pre` ones) and Navigation Compose 2.9.0. All versions live in
`gradle/libs.versions.toml` (version catalog). Versions are the newest ones
that build with compileSdk 35; the newest AndroidX releases need compileSdk 36.

## Planned stack for the full app
These are adopted when the matching feature is built. The
[POC spec](../specs/poc-location-log.md) brings in Room, fused location and the
map (see [architecture](architecture.md)).

| Need | Choice |
|------|--------|
| UI | Jetpack Compose (with AndroidX), adopted |
| On-device database | Room (SQLite); Android Studio's Database Inspector helps with exploring the data |
| Background jobs (pruning, export) | WorkManager |
| Continuous location | Fused location provider (Google Play Services) |
| Mode-of-transport changes | the track with Activity Recognition's estimates (see [location](location.md)) |
| Direct GPS reads | Kept as a debug mode |
| Maps | MapLibre Native Android with OpenFreeMap tiles (open source, no API key, no Google account needed) |
| Looking up an address | Android's `Geocoder`: no key, account or library. The text goes to the phone's provider (mostly Google), only when the user presses search |
| Turning photos upright | `androidx.exifinterface`: cameras store the turn beside the picture, and the platform's own reader misses newer formats and has known faults |
| Dependency injection | Manual: one `AppContainer` (see [architecture](architecture.md)) |
| Tests | JUnit 4, kotlinx-coroutines-test, Turbine, Robolectric (see [testing](../development/testing.md)) |

## Future iOS
If an iOS version becomes a goal, Kotlin Multiplatform can share the filter
logic, database and UI; the location and activity code would be written
separately for each platform.
