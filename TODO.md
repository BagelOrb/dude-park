# TODO

## ‼️ Must fix
- [ ] **Battery drain**: the POC polls high-accuracy GPS every minute, all the
  time. Must be fixed before any real-world use. See [battery](docs/design/battery.md).

## Owner setup (can't be done by agents)
- [ ] Protect `main` in GitHub settings: require a PR, require the `checks`
  status check, require linear history, include administrators. Allow only
  squash merges; delete branches after merge. See [workflow](docs/development/workflow.md).

## Now: [POC location log](docs/specs/poc-location-log.md)
- [x] T1 (#1): Architecture skeleton (Compose, packages, test setup)
- [x] T2 (#2): Record a fix every minute (Room, foreground service, home screen)
- [x] #7: Tracking service robustness fixes (source errors surfaced, startForeground guarded, safe stop, no backup)
- [ ] T3 (#3): Show the log on a map (MapLibre)

## Done
- [x] Single-screen GPS check app with refresh
- [x] Manual GitHub Actions workflow that builds a debug APK artifact

## Later (see [brainstorm](docs/product/brainstorm.md))
- [ ] Install the APK on a real phone and confirm a GPS fix outdoors
- [ ] Activity Recognition and mode-change detection
- [ ] Signed release build
