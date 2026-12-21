# Technology

## Platform
Native Android in **Kotlin**.

The core of the app is recording location in the background for long periods
and detecting changes of transport mode. Both rely on Android-specific APIs
(a foreground service with a location type, background location permission, Activity
Recognition), so we use them directly rather than through a framework layer.

## Planned stack for the full app
These are adopted when the matching feature is built; the GPS proof of
concept doesn't use them yet (see [architecture](architecture.md)); the
[POC spec](../specs/poc-location-log.md) brings in Compose, Room, fused
location and the map.

| Need | Choice |
|------|--------|
| UI | Jetpack Compose (with AndroidX), once there's more than one screen |
| On-device database | Room (SQLite); Android Studio's Database Inspector helps with exploring the data |
| Background jobs (pruning, export) | WorkManager |
| Continuous location | Fused location provider (Google Play Services) |
| Mode-of-transport changes | Activity Recognition Transition API (see [location](location.md)) |
| Direct GPS reads | Kept as a debug mode |
| Maps | MapLibre Native Android with OpenFreeMap tiles (open source, no API key, no Google account needed) |
| Dependency injection | Manual: one `AppContainer` (see [architecture](architecture.md)) |
| Tests | JUnit 4, kotlinx-coroutines-test, Turbine, Robolectric (see [testing](../development/testing.md)) |

## Future iOS
If an iOS version becomes a goal, Kotlin Multiplatform can share the filter
logic, database and UI; the location and activity code would be written
separately for each platform.
