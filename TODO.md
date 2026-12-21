# TODO

## ‼️ Must fix
- [ ] **Battery drain**: the POC polls high-accuracy GPS every minute, all the
  time. Must be fixed before any real-world use. See [battery](docs/design/battery.md).

## Device support
- [ ] The APK only contains `arm64-v8a` native code (MapLibre), to keep it small for the one test phone (Galaxy S25 FE). Before supporting other devices or emulators (x86_64), drop the `abiFilters` in `app/build.gradle.kts` or ship an App Bundle / per-ABI APK splits. See [build](docs/development/build.md).

## Owner setup (can't be done by agents)
- [ ] Protect `main` in GitHub settings: require a PR, require the `checks`
  status check, require linear history, include administrators. Allow only
  squash merges; delete branches after merge. See [workflow](docs/development/workflow.md).

## Now: [POC location log](docs/specs/poc-location-log.md)
- [x] T1 (#1): Architecture skeleton (Compose, packages, test setup)
- [x] T2 (#2): Record a fix every minute (Room, foreground service, home screen)
- [x] T3 (#3): Show the log on a map (MapLibre)
- [ ] Verify on a real phone: tracking with the screen off (count rises ~1/min), stop from app and notification, map shows dots + line, tap card, attribution visible with 3-button navigation
- [x] #7: Tracking service robustness fixes (source errors surfaced, startForeground guarded, safe stop, no backup)

## Now: [Durable data and activity estimates](docs/specs/durable-data.md)
- [ ] T4 #12: stable signing and automatic app versions
- [ ] T5 #13: record activity estimates (database v2)
- [ ] T6 #14: backup copy outside the app and restore
- [ ] Before any public release: replace the committed debug key with a secret release key (anyone can sign with the committed one)
- [ ] Later: Activity Recognition transitions (ENTER/EXIT events)

## POC follow-ups (from the reviews of #8 and #9)
- [ ] Map: with no network (or a tile-server outage) the style never loads, so the map is blank and the dots/line aren't drawn; fall back to an empty inline style or handle the style-load failure.
- [ ] Map: camera, "fitted" flag and selected dot are lost on rotation/recreation (`remember`, `onCreate(null)`); save them.
- [ ] Tracking: a failure to save a fix (Room error) is reported as `LocationUnavailable` ("provider failed"); scope the catch to the source or add a storage failure reason.
- [ ] Tracking: a refused foreground start (`IllegalStateException`) is reported as `PermissionRevoked`; give it its own reason.
- [ ] Tracking: a failure message stays on screen until the next successful start (also while the permission prompt is up); clear it when Start is tapped.
- [ ] Tracking: `ACTION_STOP` on a fresh service briefly posts and removes the notification (flicker).
- [ ] Map: the tap card reuses the home screen's accuracy string; give it its own.

## Done
- [x] Single-screen GPS check app with refresh
- [x] Manual GitHub Actions workflow that builds a debug APK artifact

## Later (see [brainstorm](docs/product/brainstorm.md))
- [ ] Install the APK on a real phone and confirm a GPS fix outdoors
- [ ] Activity Recognition and mode-change detection
- [ ] Signed release build
