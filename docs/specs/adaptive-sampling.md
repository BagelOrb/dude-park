# Spec: Adaptive sampling

**Status:** built · **Ticket:** [#243](https://github.com/BagelOrb/dude-park/issues/243)

## Goal
Recording costs far less battery, and finds the parkings as well as before. Where the two conflict, the parkings win: the smaller saving is
taken. What it saves is [counted](../design/battery.md#before-and-after), not measured.

## Out of scope
- Measuring the drain on a phone: there is no equipment for it.
- Changes to the detection. Resting while the user is surely still: that [exists](../design/location.md#still) and stays as it is.

## When locs come how often
The normal interval is `tracking.fixIntervalSeconds` (60 s), the sparse one `tracking.sparseIntervalSeconds` (120 s). `PollPlan` decides anew
at each loc; the first line that applies wins.

| The user | Seen from | Locs |
|----------|-----------|------|
| has the app open | a visible screen | normal, with GPS: they may be looking at it |
| travels fast | the last two moves were `tracking.fastKmh` (70 km/h) or more, beyond the errors, and the phone doesn't say it goes slower | sparse |
| may be changing how they move | an estimate sure of another class than the last sure one, less than `tracking.steadyMinutes` (5 min) ago | normal; the first one at once |
| stays in one place | all locs of the last `tracking.stayMinutes` (6 min) are within `pins.nearMeters` of the newest, which is accurate enough to tell | sparse; without GPS while activity estimates come in and [the network can place the phone](#without-gps) |
| walks on | sure of *On foot* for `tracking.steadyMinutes`, estimates still coming, and the last loc at a walking pace | sparse |
| does anything else, such as a ride in town | | normal |

- **Doubt ends it.** An estimate can only make the locs come sooner, at once; only a loc can make them sparser.
- **Without the activity permission** there are no estimates. Then fast travel and staying still save, staying with GPS on, as only the locs
  can tell that one leaves; a walk isn't seen.
- **Why 120 s:** one loc can be missed without a recording gap (`detection.maxGapMinutes`, 5 min).
- **Off:** a sparse interval no longer than the normal one turns all of it off.
- **Others' locs are free:** while sparse, a loc that another app makes the phone find, such as navigation, is still taken once a minute.
- **A loc is late** ([blind](../design/location.md#blind)) only after the longest of the two intervals.

### Without GPS
Wi-Fi places a phone within tens of metres, but some phones and places have only cell towers, or nothing. While the user stays in one place:
- **Too coarse:** a loc less accurate than `pins.nearMeters` isn't recorded, as it can't tell whether the user left. One with GPS is asked for at once.
- **Too late:** none within the sparse interval and the normal one together (3 min). Then too GPS is asked at once, in time to leave no recording gap.
  Only an estimate can notice that: if the estimates and the locs stop together, it asks without GPS until one of them returns.
- **GPS stays on for the rest of the stay** after either, also when recording goes on after a rest, until an accurate loc is elsewhere. So one coarse
  loc on good Wi-Fi costs some of the saving.

A loc from before the last one is dropped, as Play services can begin with one it still had. Only if it is older by more than the sparse interval
was the clock set back, and then it counts.

## Decided against
- **A sparse ride at a normal speed**, with Google sure of *Vehicle* or *Bicycle* for a while. It saved 9 % more GPS with a Google that is
  always right, but lost 56 of 567 parkings (of 600, 40 runs of each made-up day): the end of a trip is the last loc before the walk, which is then up to two minutes of
  riding away, also when a loc comes in seconds after getting out. It needs a detection that reckons with that first ([idea](../product/brainstorm.md#recording)).
- **Batches** (`setMaxUpdateDelayMillis`). Each loc decides when the next is needed, so a late one is a change noticed late; the activity
  estimates wake the app each minute anyway, so little would be saved; and what waits in a batch is lost when the process dies or needs
  collecting at *Stop*.
- **180 s.** It saved a tenth more, but one missed loc is then a recording gap.
- **The Transition API.** It needs the same permission as the estimates and tells the same later or as late, and the estimates are needed
  for the classes anyway.
- **Transport left without GPS** in fast travel: cell towers can be kilometres off, and the speed is what tells that the fast travel ends.

## How it is tested
- `PollPlanTest` and `AdaptiveSourceTest`: the rules above, one by one.
- `PollingTest` (a simulation) sends the real `StillSkippingSource`, `AdaptiveSource` and `PollPlan` through the [test journeys](../development/test-journeys.md), each day
  with a Google that is right, vague, late or silent, against the same days asked every minute. It does so for a phone that without GPS finds good Wi-Fi locs,
  only cell towers, or nothing. The same limits for the parkings hold for each; the least saving is set per kind. It fails when more than 1 % of the parkings are lost or
  wrong ones come, when they are found later or further off, or when the saving is gone.
- `RealTracksTest` does the same on the [real tracks](../development/test-journeys.md#real-tracks), in CI: at most one car and one bicycle fewer.

### Is a thinned track a fair stand-in for asking less often?
For the decisions and the detection it is: `PollingTest` asks a made-up phone directly and through a track recorded every 5 s, and finds
equally many parkings. What it can't show:
- A GPS that was off needs time, and its first loc can be worse than that of one that was always on, more so between buildings. The
  tracks come from GPS that was always on.
- **Stale network locs.** Without GPS Play services may give a loc that is minutes old, accurate for where the user was then. Right after leaving
  that can look like staying; the made-up locs without GPS are always of the moment itself.
- Play services decides itself when GPS goes on, and may give a loc sooner, later or from another app.
- Locs without GPS are made up in both, with a guessed error, as are Google's estimates on the real tracks.
