# Spec: POC location log

**Status:** done: T1 (#5), T2 (#6), T3 (#9) and the robustness follow-up #7 (#8) are merged; not yet verified on a real phone · **Tickets:** T1–T3 below (one PR each), tracked as issues [#1](https://github.com/BagelOrb/dude-park/issues/1), [#2](https://github.com/BagelOrb/dude-park/issues/2), [#3](https://github.com/BagelOrb/dude-park/issues/3)

## Goal
Record the phone's GPS position once a minute into an on-device database, and
show the recorded positions on a map. This is the first step towards the
detection features in the [brainstorm](../product/brainstorm.md), and the first
real step towards the [target architecture](../design/architecture.md).

## Out of scope
Mode-change detection, Activity Recognition, pruning, export, settings,
starting after reboot, background-location permission ("allow all the time"),
battery optimisation. **Battery use is knowingly poor in this POC: see
[battery](../design/battery.md), a must-fix before any real use.**

## User stories
1. As a user I can start and stop location tracking from the home screen.
2. While tracking, the app records one GPS fix about every 60 seconds, also
   when the screen is off or another app is in front. A persistent
   notification shows that tracking is on and lets me stop it.
3. Every fix is stored on the device and survives app restarts.
4. The home screen shows whether tracking is on, how many fixes are stored and
   the latest fix (time, latitude, longitude, accuracy).
5. I can open a map that shows all stored fixes as dots connected by a line in
   time order, zoomed to fit them. Tapping a dot shows its time and accuracy.
   The map updates while new fixes arrive.

## Behaviour details
- **Fix**: latitude, longitude, accuracy (m, optional), altitude (m, optional),
  speed (m/s, optional), bearing (deg, optional), time of the fix (UTC instant),
  provider. See [glossary](../glossary.md).
- **Polling**: fused location provider, `PRIORITY_HIGH_ACCURACY`, interval and
  minimum interval 60 s. Every delivered fix is stored as-is (no filtering).
- **Permissions**: runtime: `ACCESS_FINE_LOCATION` (+ coarse, requested
  together) and, on Android 13+, `POST_NOTIFICATIONS`. Manifest only:
  `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` (Android 14+) and
  `INTERNET` (map tiles, T3). Tapping *Start* requests what's
  missing; tracking only starts once precise location is granted. If only
  approximate location is granted, explain that precise is needed.
- **Foreground service** of type `location`, started from the visible app
  (so no background-location permission is needed). Stopping tracking stops
  the service and removes the notification.
- **If location is switched off** in system settings, the home screen says so.
- **Map**: MapLibre Native Android with the OpenFreeMap "liberty" style (no
  API key). With no fixes, show the map at a default zoom with a "No fixes
  recorded yet" message. Attribution must stay visible.

## Tickets

Each ticket is a vertical slice, built test-first, delivered as one PR
(see [workflow](../development/workflow.md)).

### T1: Architecture skeleton (prefactor) · #1 · done
**Blocked by:** nothing.
**Delivers:** the current one-screen GPS app rebuilt on the target stack, with
identical behaviour, so later tickets only add features.
- AndroidX + Jetpack Compose (Material 3) + `lifecycle-viewmodel-compose`;
  `DudeParkApplication` + `AppContainer`; packages as in
  [architecture](../design/architecture.md) (`app`, `core.ui`, `core.model`,
  `core.location`, `feature.tracking`).
- `core.model.LocationFix` is introduced here (the full field list from
  *Behaviour details*).
- The current screen (permission, lat/long, refresh) becomes a Compose screen
  backed by a ViewModel and a `LocationSource` interface with
  `suspend fun lastKnownFix(): LocationFix?` and a one-shot
  `suspend fun currentFix(): FixResult` (`Fix`, `PermissionMissing`, `GpsOff`,
  `NoFix`); T2 adds `fixes(intervalMillis)`. Both one-shot functions stay for
  the GPS check, which later moves to the debug feature. A
  `FakeLocationSource` lives in test `core/testing`.
- Test setup: JUnit, kotlinx-coroutines-test, Turbine, Robolectric (for later
  Room tests); ViewModel tests through its public state.
- `./gradlew testDebugUnitTest lintDebug assembleDebug` passes locally and in
  the PR checks workflow.

### T2: Record a fix every minute (tracer bullet) · #2 · done
**Blocked by:** T1.
**Delivers:** user stories 1–4, end to end.
- Room `DudeParkDatabase` (schema exported to
  `app/schemas/`), `LocationFixEntity`, `LocationFixDao`.
- `core.data.LocationFixRepository`: `suspend fun save(fix)`,
  `fun observeAll(): Flow<List<LocationFix>>` (oldest first),
  `fun observeCount(): Flow<Int>`, `fun observeLatest(): Flow<LocationFix?>`.
- `LocationSource.fixes(intervalMillis): Flow<LocationFix>` implemented with
  the fused provider (`callbackFlow`).
- `feature.tracking.LocationRecorder`: collects the source and saves every
  fix: the deep module that the foreground `TrackingService` only hosts.
  `TrackingState` (is tracking on) exposed as a `StateFlow` from the container.
- Home screen: Start/Stop, status, count, latest fix; permission flow incl.
  notifications.
- Tests: DAO/repository round-trip on in-memory Room (Robolectric);
  `LocationRecorder` with `FakeLocationSource` saves each emitted fix;
  `TrackingViewModel` state for count/latest/tracking/permission states.
- As built: the T1 GPS check is a second screen opened from a button on the
  home screen (see the [decision log](../decisions.md)).

### T3: Show the log on a map · #3 · implemented, awaiting merge
**Blocked by:** T2.
**Delivers:** user story 5.
- `feature.map`: `MapScreen` (MapLibre `MapView` in `AndroidView`, lifecycle
  forwarded), `MapViewModel` exposing the fixes, a pure function turning fixes
  into map features (points + one line, in time order) and the bounds to fit.
- Navigation between Home and Map (Navigation Compose).
- Tests: the fixes → features/bounds function (empty, one fix, many fixes,
  ordering); `MapViewModel` updates when the repository emits.

## Done when
All three PRs are merged, the PR checks are green on `main`, the debug APK
builds from the manual workflow, and the docs describe what was built.
