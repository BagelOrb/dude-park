# TODO

In priority order. Only work an agent can (partly) do; the owner verifies on the phone, so there are no phone-check items. Finished items are removed; the specs and the
[decision log](docs/decisions.md) keep the history.

## 1. Architecture refactor
In this order; what blocks what and what can run side by side: [spec](docs/specs/architecture-refactor.md#tickets).
- [ ] T26 activity classes (#75)
- [ ] T27 no dependency on `app` (#76)
- [ ] T28 label editing once (#77)
- [ ] T29 packages and layer rules (#78)
- [ ] T30 rename fix to loc (no other branch open) (#79)
- [ ] T31 explicit wiring (#80)
- [ ] T32 shared track analysis (#81)
- [ ] T33 MapScreen by function (after T30) (#82)
- [ ] T34 map camera (#83)
- [ ] T35 navigation files (#84)
- [ ] T35b Timeline files (after T32) (#85)
- [ ] T36 typed settings (#86)
- [ ] T37 documentation (#87)

## 2. Follow-ups
- [ ] Later (owner's call): T19 [short pauses](docs/specs/track-segmentation.md) (#42), filtering traffic-light stops between stretches of the same transport; specced, not scheduled
- [ ] Follow-up: estimate τ (`detection.errorCorrelationMinutes`) from the user's still periods; check that long stops' shrunk σ doesn't keep separate visits to one spot apart too often
- [ ] Segmentation speed for long blocks: a week recorded without a 5-minute gap takes several seconds on a 4-core JVM (estimated from a day, 50 times; longer on the phone), and a new loc restarts it, so *Last 7 days* or *All* may never finish while tracking. Keeping the last result per block (exact) first; a bounded segment length or cutting blocks needs the owner's approval
- [ ] Timeline accessibility: per-item semantics for the Canvas (it only has a summary contentDescription now)
- [ ] Segmentation: once the owner exports a real walk (Account › Data › Export), add it as a regression fixture
- [ ] Segmentation: evaluate Activity Recognition as evidence in the segment-type likelihood; the main candidate for the false Stops in a stroll with correlated noise

## 3. Owner setup (can't be done by agents)
- [ ] Protect `main` in GitHub settings: require a PR, require the `checks`
  status check, require linear history, include administrators. Allow only
  squash merges; delete branches after merge. See [workflow](docs/development/workflow.md).

## 4. ‼️ Must fix: battery drain
- [ ] The POC polls high-accuracy GPS every minute, all the time. Must be
  fixed before any real-world use. The fix uses Activity Recognition
  transitions (ENTER/EXIT events) to only poll GPS around movement. See
  [battery](docs/design/battery.md).
- [ ] Later, a larger feature: adaptive GPS sampling, with the interval chosen
  from the activity estimate and from the movement the GPS itself shows
  (see [brainstorm](docs/product/brainstorm.md)).

## 5. POC follow-ups (from the reviews of #8 and #9)
- [ ] Tracking: report the real failure reason. A Room error while saving a
  loc shows as `LocationUnavailable` and a refused foreground start
  (`IllegalStateException`) as `PermissionRevoked`; give each its own reason.
- [ ] Tracking: a failure message stays on screen until the next successful start (also while the permission prompt is up); clear it when Start is tapped.
- [ ] Map: with no network (or a tile-server outage) the style never loads, so the map is blank and the dots/line aren't drawn; fall back to an empty inline style or handle the style-load failure.
- [ ] Map: camera, "fitted" flag and selected dot are lost on rotation/recreation (`remember`, `onCreate(null)`); save them (T34).
- [ ] Tracking: `ACTION_STOP` on a fresh service briefly posts and removes the notification (flicker).
- [ ] Activity updates: if the process dies while tracking, the Play services registration outlives it until the next Start/Stop.
- [ ] Activity updates: granting the permission while tracking doesn't start updates until the next Start.

## 6. Next features (see [brainstorm](docs/product/brainstorm.md))
- [ ] Mode-of-transport change detection (activity estimates + transitions + GPS track)

## 7. Before other devices or a public release
- [ ] Release signing: a secret release key instead of the committed debug key (anyone can sign with the committed one).
- [ ] The APK only contains `arm64-v8a` native code (MapLibre), to keep it small for the one test phone. Before supporting other devices or emulators (x86_64), drop the `abiFilters` in `app/build.gradle.kts` or ship an App Bundle / per-ABI APK splits. See [build](docs/development/build.md).
