# Decision log

Newest first. Link to the article that explains the decision in more detail.

| Date       | Decision | Details |
|------------|----------|---------|
| 2026-12-21 | Fixed bottom bar with three tabs (Status, Map, About); icons are copied Material Symbols vector drawables. Fix accuracy is drawn as a geodesic circle (Android only reports one horizontal accuracy radius, so no ellipse) | [spec](specs/tabs-and-accuracy.md) |
| 2026-12-21 | Activity estimates (T5): database v2 with `activity_estimate` (one nullable confidence column per type) via `AutoMigration(1, 2)`; `ActivityUpdates` seam started/stopped by `LocationRecorder`, results arrive through a manifest receiver with a mutable `PendingIntent`; `ACTIVITY_RECOGNITION` is optional for tracking. Migration tests run on Robolectric over every old schema version, with `app/schemas` added to the debug assets | [data](design/data.md), [location](design/location.md) |
| 2026-12-21 | Debug builds are signed with a committed `app/debug.keystore` (the POC APK's key); version code = HEAD commit time in minutes since 2025-01-01, name `0.2-<sha>[-dirty]`, computed in Gradle from git; `hasFragileUserData`; home footer shows version and database version; `scripts/version-table.py` regenerates the version table and flags decreasing codes | [build](development/build.md), [versions](development/versions.md) |
| 2026-12-21 | Data must survive updates, format changes and uninstalls: committed debug keystore, version code from commit time (minutes since 2025-01-01), Room migrations with tests and no destructive fallback, `hasFragileUserData`, backup copy in `Documents/DudePark/` with restore-by-merge. Activity estimates are recorded in the same database | [data](design/data.md), [spec](specs/durable-data.md) |
| 2026-12-21 | Package native code for `arm64-v8a` only (owner's Galaxy S25 FE) to shrink the APK; revisit before supporting other devices | [build](development/build.md) |
| 2026-12-21 | Navigation Compose (2.9.0) with a `NavHost` in `app` (routes `home`, `gps-check`, `map`) replaces the `rememberSaveable` + `BackHandler` switch from T2. Feature packages only expose callbacks, so they don't depend on each other; ViewModels are scoped to their back stack entry | [architecture](design/architecture.md) |
| 2026-12-21 | Map: MapLibre Android SDK 13.8.0 (latest stable numbered release; the `20xx.x-globe` and `-pre` versions are other lines), OpenFreeMap liberty style. Fixes → map features is a pure Kotlin function (`buildMapFeatures`) with plain types; `MapLibreAdapter` converts to GeoJSON. Data updates `GeoJsonSource`s in place; the camera is fitted once, so a new fix doesn't undo the user's panning | [ui](design/ui.md) |
| 2026-12-21 | Tracking that ends by itself records a `TrackingFailure` (`PermissionRevoked`, `LocationUnavailable`) in `TrackingState`; `LocationRecorder.run()` no longer throws on source errors. `allowBackup="false"` so the location log stays off cloud backup | [location](design/location.md) |
| 2026-12-21 | Home screen is the tracking screen; the T1 GPS check stays unchanged as a second screen opened by a "GPS check" button (a `rememberSaveable` flag plus `BackHandler`, no Navigation Compose until the map in T3). Its ViewModel searches on creation, so it asks for permission when first opened | [ui](design/ui.md) |
| 2026-12-21 | `LocationSource` gains `fixes(intervalMillis)`; `FusedLocationSource` implements it with the fused provider and delegates the one-shot reads to the framework `GpsLocationSource` (now a plain class, not an interface implementation) | [location](design/location.md) |
| 2026-12-21 | `LocationRecorder.run()` is the deep module: it sets `TrackingState` on, saves every fix and sets it off in `finally`; `TrackingService` only hosts it (stops itself if the source fails, e.g. permission revoked). `TrackingController` and `LocationPrerequisites` are the seams that keep Android out of `TrackingViewModel` | [architecture](design/architecture.md) |
| 2026-12-21 | Start needs precise location; denied notification permission is tolerated (the service still runs, only the notification is hidden). Service is `START_NOT_STICKY`: no restart after the process is killed | [location](design/location.md) |
| 2026-12-21 | Room (2.8.5, KSP) with exported schema in `app/schemas/`; fix time stored as epoch millis; DB version 1, no migrations yet | [technology](design/technology.md) |
| 2026-12-21 | Robolectric exclusion of `nativeruntime-dist-compat` removed (downloads work); Room tests run on Robolectric | [testing](development/testing.md) |
| 2026-12-21 | GPS check rebuilt on Compose + ViewModel; `LocationSource.currentFix()` returns a `FixResult` (fix, permission missing, GPS off, no fix) instead of `LocationFix?`, so the adapter can express error cases; the 60 s timeout lives in the ViewModel | [architecture](design/architecture.md) |
| 2026-12-21 | Versions managed in a Gradle version catalog (`gradle/libs.versions.toml`); stay on compileSdk 35 with the newest compatible AndroidX/Compose releases | [technology](design/technology.md) |
| 2026-12-21 | Core library desugaring for `java.time` on minSdk 24; `Clock` injected for time | [technology](design/technology.md) |
| 2026-12-21 | Robolectric's native-graphics runtime is excluded (large download, unused); no Robolectric tests until T2 needs them | [testing](development/testing.md) |
| 2026-12-21 | POC records a high-accuracy fix every 60 s from a foreground service; poor battery accepted for now, **must fix** | [location](design/location.md), [battery](design/battery.md) |
| 2026-12-21 | Maps: MapLibre Native Android with OpenFreeMap tiles (no API key) | [technology](design/technology.md) |
| 2026-12-21 | Single `:app` module with packages that mirror the target modules; manual DI via `AppContainer` | [architecture](design/architecture.md) |
| 2026-12-21 | All changes go through PRs: test-first, fresh-agent two-axis review, squash-merge after `Verdict: APPROVE` and green checks; branch protection on `main` to be enabled by the owner (replaces "commit straight to `main`") | [workflow](development/workflow.md) |
| 2026-12-21 | PR checks (unit tests, lint, build) run on every PR; APK build stays manual | [build](development/build.md) |
| 2026-12-21 | Docs are updated in the same PR as the code they describe | [workflow](development/workflow.md) |
| 2026-12-21 | Full app stays native Kotlin; planned stack: Compose, Room, WorkManager | [technology](design/technology.md) |
| 2026-12-21 | Full app tracks with fused location + Activity Recognition; direct GPS becomes a debug mode | [location](design/location.md) |
| 2026-12-21 | All docs must be linked, directly or indirectly, from the home `README.md` (rule kept in `CLAUDE.md`) | [docs index](README.md) |
| 2026-12-21 | First goal is only to prove GPS works: one screen, lat/long, refresh | [ui](design/ui.md) |
| 2026-12-21 | ~~Native Android in Kotlin, no AndroidX or third-party libraries~~ (GPS check only; superseded by the planned stack) | [architecture](design/architecture.md) |
| 2026-12-21 | GPS check uses framework `LocationManager` GPS provider | [location](design/location.md) |
| 2026-12-21 | Foreground location only; request fine + coarse at runtime | [location](design/location.md) |
| 2026-12-21 | CI builds a debug APK on manual trigger only, uploaded as an artifact | [build](development/build.md) |
| 2026-12-21 | ~~Commit straight to `main`, no PRs~~ (superseded above) | [workflow](development/workflow.md) |
