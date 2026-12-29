# Glossary

Use these words, with these meanings, in code, tests, docs and UI.

| Term | Meaning |
|------|---------|
| **Setting** | One tunable number or choice (a key like `detection.maxGapMinutes`) with a type, unit, range and default, all defined in `assets/settings/defaults.json`; the user's changes live in `filesDir/settings.json`. Code: `SettingDef`, `Settings`, `SettingsRepository`. Avoid: preference, config, constant (for a tunable number). |
| **Loc** | One position reading: latitude, longitude, time and optional accuracy, altitude, speed, bearing, provider, and optional extra info (now only the speed accuracy; `LocExtra`). Short for location reading; plural *locs*. Code: `Loc`; only stored names still say fix (the export key `fixes`, the table `location_fix`, the setting `tracking.fixIntervalSeconds`). Avoid: fix (ambiguous with bug fix), point, sample. |
| **Location log** | All locs stored on the device, in time order. |
| **Activity estimate** | Google's guess how the user is moving at one moment: a confidence (0–100) per activity type (in a vehicle, on a bicycle, on foot, walking, running, still, tilting, unknown). Recorded about every minute while tracking. Code: `ActivityEstimate`. The estimate of a loc is the latest one at or before it, at most 2 minutes earlier. |
| **Activity class** | One of four: Vehicle, Bicycle, On foot, Still. Every tracked point and line piece has one, from the classification of speed, distance and estimates. Google's types *Tilting* and *Unknown* belong to none. Code: `core.model.ActivityClass`, `classifyActivity` (`domain.classification`), `ActivityColors`. |
| **Activity period** | A stretch of successive tracked time in one activity class, `[start, end)`; a short one is absorbed into a neighbour. Code: `ActivityPeriod`, `AnalysedTrack.periods`. |
| **Merge (a period)** | The user joins an activity period with one it touches, by giving it the class of that one. Stored as a **class correction**: a time and the class the user says it was, which goes over the classification. Code: `PeriodEdits`, `ClassCorrection`. Not *merge stationary periods*, which joins locs into stops. |
| **Untracked** | A time between two successive points longer than `detection.maxGapMinutes`: no class, no line, in no period. |
| **Unit** | A part of the track the classification scores: a dot (single loc), a stop or a piece between two points. |
| **Evidence** | What one source says about a unit's class: a loc's own speed, the distance covered (the way), or Google's estimate. |
| **Parking mark** | A user-assigned moment and place where something was parked (time, lat, lon, optional note), made on the map of the raw data; before T49 also by correcting a spot on Home. Code: `ParkingMark`. Not a park pin, which is of a vehicle and which trips take. |
| **Park pin** | Where the car or the bicycle was left: set by the app where a trip ended, or by the user; removed when a trip of the same class starts and it is the closest pin within reach. Is of a **vehicle**. Code: `ParkPin`, `ParkPinKeeper`. Not a parking mark, which no trip takes. |
| **Trip** | One drive or ride, read from the track: line pieces of class Vehicle or Bicycle with less than `pins.minStopMinutes` between them. Code: `domain.pins.Trip`. |
| **Overlay** | One of the two things the raw data's Map can show over the basemap, each with its own switch: *Park pins* and *Raw data* (all that is recorded or follows from it, chosen further by the layers). Code: `ShownOverlays`. |
| **Selection** | The period picked on the Map or the Timeline (the two views of the raw data) that the action sheet acts on: a loc's moment, a stop, a Move, a line piece or a dragged range. Code: `core.selection.Selection`, `SelectionStore`. |
| **Playhead** | The moment the scrubber (Map) or the cursor line (Timeline) points at; its place on the track is the cursor dot. |
| **Map request** | What the Map is asked to move its camera to: a place or the selection from the Timeline, the playhead after previous/next, the selection for *Zoom to selection*, the phone for *My location*. Code: `core.selection.MapRequest`. |
| **Recording gap** | A time with nothing recorded (no loc, no estimate) for more than `detection.maxGapMinutes`. |
| **Backup copy** | A copy of the whole database in `Documents/DudePark/dudepark-backup-<install id>.db` (Android 11+), refreshed when tracking stops and at most every 30 minutes while tracking. It survives an uninstall. Code: `core.backup`, `BackupRefresher`. Avoid: export, cloud backup (the data never leaves the phone). |
| **Restore** | Merging a picked backup copy into the live database, from Settings › Data & storage: rows whose time already exists are skipped, nothing is deleted. Code: `BackupRestorer`. |
| **Export** | One JSON file (`dudepark-export`) with a time range of the location log, activity estimates and parking marks, the effective settings and the app version, for sharing a failure case. Written by *Export…* in Settings › Data & storage. Not the same as a backup copy (the whole database, for the same phone). Code: `ExportWriter`, `DataExporter`; format: [export-format](design/export-format.md). |
| **Imported file** | An export that is open for viewing: its rows live in a separate database (`imported.db`) and the Map and the Timeline show them, with the sender's settings in memory, instead of your own data. Never merged into your log; closed with *Close*, and gone after a cold start. Code: `DataView.Imported`, `RoomImportStore`. Avoid: restore (that merges a backup). |
| **Data source** | Which data the Map and the Timeline read: your own log or the imported file. Code: `core.datasource.DataSource`, `DataView`, `ViewedData`. |
| **Track analysis** | What detection and classification make of the viewed log in the chosen time range: the track, the class of each point and line piece, and the activity periods. One for the Map and the Timeline. Code: `core.track.AnalysedTrack`, `TrackAnalysis`. |
| **Segment** | One part of the most likely explanation of the track ([segmentation](specs/track-segmentation.md)): a Stop, a Move or a Lone loc. Code: `TrackSegment`, `segmentTrack`. |
| **Stop** | A segment of at least `detection.minStopLocs` locs (default 5) around one position; a loc is in a Stop only where its [stop probability](specs/track-segmentation.md#less-merging-t25) says so. Bridging turns it into a stationary point. |
| **Stop probability** | P(Stop) of a loc, the posterior probability, summed over all segmentations of its block, that it lies in a Stop. The labels Stop and Move follow it. Code: `stopProbabilities`. |
| **Move** | A segment of at least 3 locs at a constant velocity; a block of 3 locs or more that is too short for a Stop is one Move. Its locs are drawn as single locs. Code: `TrackSegment.Move`, `TrackMove`. |
| **Lone loc** | A loc in no Stop or Move: without usable accuracy (none, 0 or above 100 m), the second of two locs at one time, or in a block of fewer than 3 fitted locs. |
| **Block** | A run of fitted locs (usable accuracy, one per time) no more than `detection.maxGapMinutes` apart; the segmentation fits each block on its own. |
| **Stationary period** | The locs of the user standing still: a Stop segment (at least `detection.minStopLocs` locs; accuracy at most 100 m), bridged with others at the same spot across gaps of up to 30 minutes. Code: `mergeStationaryPeriods` in `domain.detection`. |
| **Correlation time** | τ (default 5 min, `detection.errorCorrelationMinutes`): the time constant of the AR(1) model behind n_eff in bridging, because successive GPS errors share most of their cause. The segmentation estimates its own correlation. |
| **Effective sample size** | n_eff = 1 + Σ tanh(Δt/(2τ)) over the intervals between a period's successive locs; below the loc count, and a long gap adds less than one. The period's σ² is σ_iv² · n / n_eff. Code: `StillPeriod.effectiveSamples`. |
| **Bridging** | Merging two stationary periods at one spot across a gap of at most `detection.maxBridgeGapMinutes` (30), together with the visible locs between (they become outliers), when no loc between (hidden ones included) and no activity estimate shows movement. Code: `bridgePeriods`. |
| **Outlier** | A shown loc between two bridged stops (of a Move, or a Lone loc) that is plausible as GPS noise at the spot (Šidák test). Counted in the period's loc count and `outlierCount`, left out of its mean and accuracy. |
| **Significance level** | The one cutoff α (default 5 %) of bridging's tests: comparing two periods and accepting the locs between them. The segmentation uses none. Setting `detection.significancePercent`; code: `DetectionSettings.significance`, `chiSquare2Critical`. |
| **Walking speed** | V, normal walking: 80 m/min (about 5 km/h), the scale of a Move's velocity in the segmentation. A *stroll* (Dutch *slenteren*), the slowest pace still called walking, is 40 m/min. Setting `detection.walkingSpeedMetersPerMinute`. |
| **Position reach** | How far you can plausibly be from where a segment's position prior is centred, expressed as minutes of walking: σ_p = walking speed × position reach (default 30 min). It only affects the segmentation; bridging has its own gap limit. Setting `detection.positionReachMinutes`. |
| **Jump** | A single loc far away that the detection leaves out: getting there and straight back would both take more than `detection.jumpSpeedKmh` (30), while the locs around it are at most a walk apart. Code: `withoutJumps`. |
| **Accuracy limit** | The worst accuracy in metres (default 50 m; 20 / 50 / 100 / 200) that *Hide inaccurate locs* still shows; locs without accuracy are always hidden then. Setting `detection.accuracyLimitMeters`; code: `filterInaccurate`. |
| **Stationary point** | The one point a stationary period (at least `detection.minStopLocs` locs, default 5) becomes on the map: weighted mean position, start time, end time, loc count (outliers included), outlier count and the combined accuracy of its locs (the 68 % radius of the period's σ). Code: `TrackPoint.Stationary`. |
| **Track point** | One point of the track the map draws: a single loc (`TrackPoint.Single`) or a stationary point. |
| **Time filter** | The map filter that shows only locs inside a time window: Today, Last 24 hours (default), Last 7 days, All, or Custom (whole local days). Code: `core.model.TimeFilter`; its `window(clock)` is a `TimeWindow` `[from, to)` in epoch millis with null for an open bound. |
| **Timeline** | The view of the raw data that shows what happened over time as the day view of an agenda, earliest at the top: the hours in a gutter, the *events* and a line at now. Code: `feature.timeline`. |
| **Event** | An activity period as it is drawn on the Timeline: a block in its class colour with its class and times in it. |
| **Explore mode** | The map mode that shows any data in the database through filters (time filter, hide inaccurate locs, merge stationary periods). The other modes (default, candidates) come later. |
| **Tracking** | The app is recording locs in the background (foreground service running; `TrackingState`). It goes on until the user stops it. |
| **Resume** | Android ended the app's process while tracking and recreates the tracking service, which records again without the user's *Start*. |
| **Recorder** | The code that stores every loc a location source delivers into the location log (`LocationRecorder`); the tracking service only hosts it. |
| **Polling interval** | Time between requested locs (POC: 60 s). |
| **Mode change** | The moment the user switches mode of transport, e.g. from driving to walking. *Planned.* |
| **Candidate** | A loc or place that the filters think may be a mode change. *Planned.* |
| **Filter** | A rule that keeps or drops candidates. *Planned.* |
| **Pruning** | Deleting locs that are unlikely to matter once the log gets too big; the draft spec [data levels](specs/data-levels.md) works it out. *Planned.* |
| **Data level** | How coarse stored data is: 1 raw (locs and estimates), 2 periods, 3 park locs. *Planned.* |
| **Vehicle** | One car or bicycle, with a name, a logo, a colour and possibly a picture. All park pins that trips connect are of the same vehicle. It is a **tracked vehicle** once the user has told the app about it (`isTracked`), whoever owns it; until then it can be a bus. (Not the same as *Tracking*, recording locs.) Code: `core.model.Vehicle`. Avoid: own, mine, known, registered. Not the activity class *Vehicle*, which is any motor traffic. |
| **Former vehicle** | One that was tracked until the user removed it. Its parkings keep its name and look in the history; nothing new is linked to it. Code: `Vehicle.isFormer`. |
| **Guess** | A park pin of something that isn't a tracked vehicle, as far as the app knows: where one *has* parked, perhaps. Setting `pins.showGuesses`; code: `ParkPin.trackedVehicle` is null, `ParkingSpot.isGuess`, `PinLook.isGuess`. Avoid: suggestion, possible parking spot (as if one could park there). |
| **Set by hand** | Of a park pin: the user said that the vehicle stands there, so no trip has to end there. Code: `ParkPin.isSet`, `placeVehicle`. |
| **Last trip** | The trip that ended at a park pin, as the details of the spot show it. Code: `domain.spots.LastTrip`. |
| **Swap** | Saying that a park pin is of another vehicle than the app thought, which gives back the pin that its trip wrongly took. Code: `domain.pins.swapVehicle`, `SwapOption`. |
| **Details** | What the user adds to one parking: its exact place, a note and a photo. Code: `core.spots.ParkingDetails`. |
| **Photo** | How something is parked, kept with a park pin or parking mark. Not a picture, which stands for a vehicle. Code: `SpotPhotoRepository`. |
| **Picture** | A small square image that stands for a vehicle in its pin. Code: `core.model.Picture`. |
| **Parking spot** | Where something was left, as Home, the history and the details show it: a park pin, a parking mark, or the end of a drive or ride that became neither. Code: `domain.spots.ParkingSpot`, `SpotSource`. |
| **Location chooser** | The map with a pin in its middle, the address bar, *My location* and the detected places, on which one points out where a vehicle is; the same in *Add vehicle* and *Change location*. Code: `LocationChooser`. |
| **Detected place** | A parking spot that the location chooser offers: another end of a drive or ride, or another pin or mark, or where a trip took a tracked vehicle, of the last `pins.candidateHours`, or a guess of the last `pins.guessDays`. Code: `otherSpots`. Avoid: other place, possible spot, candidate (a planned filter term). |
| **Raw data** | All that was recorded or follows directly from it, on a map and a timeline. Reached through Settings › Advanced in developer mode, or by opening an export. |
| **Developer mode** | The setting `app.developerMode` (off by default) that shows the ways to the raw data, its map settings and the GPS check. |
