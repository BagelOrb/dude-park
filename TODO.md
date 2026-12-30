# TODO

In priority order. Only work an agent can (partly) do; the owner verifies on the phone, so there are no phone-check items. Finished items are removed; the specs and the
[decision log](docs/decisions.md) keep the history.

## 1. Follow-ups
- [ ] Later (owner's call): T19 [short pauses](docs/specs/track-segmentation.md) (#42), filtering traffic-light stops between stretches of the same transport; specced, not scheduled. Since T43 such a stop mostly has the class of the ride around it; what is left is not drawing it as a stop
- [ ] Follow-up: estimate τ (`detection.errorCorrelationMinutes`) from the user's still periods; check that long stops' shrunk σ doesn't keep separate visits to one place apart too often
- [ ] Segmentation speed for long blocks: a week recorded without a 5-minute gap takes several seconds on a 4-core JVM (estimated from a day, 50 times; longer on the phone), and a new loc restarts it, so *Last 7 days* or *All* may never finish while tracking. Keeping the last result per block (exact) first; a bounded segment length or cutting blocks needs the owner's approval
- [ ] Settings and Filters: a screen reader meets each switch twice, once as the row and once without a name (`scripts/ui-shots.py ScreensTest`). Make the row `toggleable` with `Role.Switch` and give the `Switch` no action of its own (`SettingItem`, `SwitchRow`)
- [ ] Timeline accessibility: per-item semantics for the Canvas (it only has a summary contentDescription now)
- [ ] Segmentation: once the owner exports a real walk (Settings › Data & storage › Export), add it as a regression fixture
- [ ] Segmentation: evaluate Activity Recognition as evidence in the segment-type likelihood; the main candidate for the false Stops in a stroll with correlated noise

- [ ] Saying where one vehicle stands can, rarely (15 of 40,000 random days), let an earlier trip take another tracked vehicle beside its start at the next look: a pin has room for one `keptMillis` only, and a new pin beside the one a trip took lets that trip choose again (`placeVehicle`). Keep the start of the trip on the pin it left from (`PinChain.stoodElsewhere` must look there too), and let the random-day test check that the other vehicles stay put
- [ ] Parkings: a notification when the app thinks you parked, with *Change location*; and a home-screen widget
- [ ] Parkings: on a map without a network the marker isn't drawn either (see the style-load item in section 4)

## 2. Owner setup (can't be done by agents)
- [ ] `main` is protected, but require the `checks` and `lint` status checks there
  (the GitHub API lists no required check).

## 3. ‼️ Must fix: battery drain
- [ ] GPS rests while the user is still, but polls at high accuracy every minute during
  all movement. Must be better before any real-world use. See
  [battery](docs/design/battery.md).
- [ ] While GPS rests, *Stop* within a minute of waking the phone loses the locs still to be repeated
  ([location](docs/design/location.md#still)): write them when the recording stops.
- [ ] Later, a larger feature: adaptive GPS sampling, with the interval chosen
  from the activity estimate and from the movement the GPS itself shows
  (see [brainstorm](docs/product/brainstorm.md)).

## 4. POC follow-ups (from the reviews of #8 and #9)
- [ ] Tracking: report the real failure reason. A Room error while saving a
  loc shows as `LocationUnavailable` and a refused foreground start
  (`IllegalStateException`) as `PermissionRevoked`; give each its own reason.
- [ ] Tracking: only a refused resume gives a notification. Also notify when a resumed run fails later, or runs but gets no locs (possible on Android 10–13 without background location).
- [ ] Tracking: a failure message stays on screen until the next successful start (also while the permission prompt is up); clear it when Start is tapped.
- [ ] Map: with no network (or a tile-server outage) the style never loads, so the map is blank and the dots/line aren't drawn; fall back to an empty inline style or handle the style-load failure.
- [ ] Tracking: `ACTION_STOP` on a fresh service briefly posts and removes the notification (flicker).
- [ ] Activity updates: if the process dies while tracking, the Play services registration outlives it until the next Start/Stop.
- [ ] Activity updates: granting the permission while tracking doesn't start updates until the next Start.

## 5. Next features (see [brainstorm](docs/product/brainstorm.md))
- [ ] Reserve a vehicle: the next trip takes the reserved vehicle's pin instead of the closest one, for where several stand together, such as at home. *Navigate* to a vehicle reserves it automatically, with a setting to turn that off. Needs a spec first (how long a reservation lasts, how to see and cancel it)
- [ ] Mode-of-transport change detection (activity estimates + transitions + GPS track)
- [ ] [Data levels](docs/specs/data-levels.md) (draft spec, not scheduled): answer its open questions with the owner, then make tickets of:
  - [ ] Store periods as level 2, nothing deleted (after T43, #124)
  - [ ] Read long time ranges from level 2
  - [ ] Delete raw data older than a set age (say 2 months)
- [ ] Maybe, from the same spec: one loc per period of standing still; approximated tracks; drop uninteresting periods; a space limit that
  degrades data step by step; keep only the park locs of old periods

## 6. Before other devices or a public release
- [ ] Release signing: a secret release key instead of the committed debug key (anyone can sign with the committed one).
- [ ] The APK only contains `arm64-v8a` native code (MapLibre), to keep it small for the one test phone. Before supporting other devices or emulators (x86_64), drop the `abiFilters` in `app/build.gradle.kts` or ship an App Bundle / per-ABI APK splits. See [build](docs/development/build.md).
