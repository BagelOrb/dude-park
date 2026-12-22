# TODO

In priority order. Only work an agent can (partly) do; the owner verifies on the phone, so there are no phone-check items. Finished items are removed; the specs and the
[decision log](docs/decisions.md) keep the history.

## 1. Build queue (specs done, build in this order)
- [ ] Next: T25 [less merging](docs/specs/track-segmentation.md#ticket-t25-less-merging--73) ([#73](https://github.com/BagelOrb/dude-park/issues/73)): a Stop needs `detection.minStopLocs` (5) locs; labels from the posterior over segmentations; new reference fixture `posterior-reference.txt`

## 2. Follow-ups
- [ ] Later (owner's call): T19 [short pauses](docs/specs/track-segmentation.md) (#42), filtering traffic-light stops between stretches of the same transport; specced, not scheduled
- [ ] Follow-up: estimate τ (`detection.errorCorrelationMinutes`) from the user's still periods; check that long stops' shrunk σ doesn't keep separate visits to one spot apart too often
- [ ] Segmentation speed for long blocks: a week recorded without a 5-minute gap takes about 10 s on a 4-core JVM (longer on the phone), and a new loc restarts it, so *Last 7 days* or *All* may never finish while tracking. Keeping the last result per block (exact) first; a bounded segment length or cutting blocks needs the owner's approval
- [ ] Timeline accessibility: per-item semantics for the Canvas (it only has a summary contentDescription now)
- [ ] Segmentation: once the owner exports a real walk (Account › Data › Export), add it as a regression fixture
- [ ] Segmentation: evaluate Activity Recognition as evidence in the segment-type likelihood; the main candidate for the false Stops in a stroll with correlated noise
- [ ] Rename code identifiers from fix to loc (`LocationFix` → `Loc`, `FixPoint`, map layer ids, etc.) after the in-flight branches (T17, T21, T18) merge, to avoid conflicts. Rename the export JSON key `fixes` → `locs` as a follow-up to T22's formatVersion 2 (which kept `fixes`), with the reader accepting both.
- [ ] Docs: replace the per-ticket list *Built so far* in [architecture](docs/design/architecture.md) by a description by subject, and remove ticket numbers from KDoc ([standards](docs/development/coding-standards.md))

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
- [ ] Map: camera, "fitted" flag and selected dot are lost on rotation/recreation (`remember`, `onCreate(null)`); save them.
- [ ] Tracking: `ACTION_STOP` on a fresh service briefly posts and removes the notification (flicker).
- [ ] Activity updates: if the process dies while tracking, the Play services registration outlives it until the next Start/Stop.
- [ ] Activity updates: granting the permission while tracking doesn't start updates until the next Start.

## 6. Next features (see [brainstorm](docs/product/brainstorm.md))
- [ ] Mode-of-transport change detection (activity estimates + transitions + GPS track)

## 7. Before other devices or a public release
- [ ] Release signing: a secret release key instead of the committed debug key (anyone can sign with the committed one).
- [ ] The APK only contains `arm64-v8a` native code (MapLibre), to keep it small for the one test phone. Before supporting other devices or emulators (x86_64), drop the `abiFilters` in `app/build.gradle.kts` or ship an App Bundle / per-ABI APK splits. See [build](docs/development/build.md).
