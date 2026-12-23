# Glossary

Use these words, with these meanings, in code, tests, docs and UI.

| Term | Meaning |
|------|---------|
| **Setting** | One tunable number or choice (a key like `detection.maxGapMinutes`) with a type, unit, range and default, all defined in `assets/settings/defaults.json`; the user's changes live in `filesDir/settings.json`. Code: `SettingDef`, `Settings`, `SettingsRepository`. Avoid: preference, config, constant (for a tunable number). |
| **Loc** | One position reading: latitude, longitude, time and optional accuracy, altitude, speed, bearing, provider. Short for location reading; plural *locs*. Code: `Loc`; only stored names still say fix (the export key `fixes`, the table `location_fix`, the setting `tracking.fixIntervalSeconds`). Avoid: fix (ambiguous with bug fix), point, sample. |
| **Location log** | All locs stored on the device, in time order. |
| **Activity estimate** | Google's guess how the user is moving at one moment: a confidence (0–100) per activity type (in a vehicle, on a bicycle, on foot, walking, running, still, tilting, unknown). Recorded about every minute while tracking. Code: `ActivityEstimate`. The estimate of a loc is the latest one at or before it, at most 2 minutes earlier. |
| **Activity class** | One of five groups the eight activity types fold into for colouring: Vehicle, Bicycle, On foot, Still, Unknown. An estimate's class sums confidence per class and takes the largest (ties: Vehicle > Bicycle > On foot > Still > Unknown); an interval's class sums the clipped validity time of its estimates. Code: `core.model.ActivityClass`, `intervalClass` and `stopClass` (`domain.detection`), `ActivityColors`. |
| **Label** | A user-assigned period `[start, end)` with a label class and an optional note: ground truth, shown next to detection, never changing it. Labels never overlap and none is shorter than 10 s. Code: `Label`, `LabelEdits`, `LabelEditor`. Avoid: tag, annotation, activity (that is Google's estimate). |
| **Label class** | Vehicle, Bicycle, On foot or Still: the activity classes without Unknown. Code: `LabelClass`. |
| **Parking mark** | A user-assigned moment and place where a vehicle was parked (time, lat, lon, optional note). Code: `ParkingMark`. Not a park pin, which the app sets. |
| **Park pin** | Where the car or the bicycle was left: set by the app where a trip ended, removed when a trip of the same class starts near it. Code: `ParkPin`, `ParkPinKeeper`. Not a parking mark, which the user sets. |
| **Trip** | One drive or ride, read from the track: line pieces of class Vehicle or Bicycle with less than `pins.minStopMinutes` between them. Code: `domain.pins.Trip`. |
| **Overlay** | One of the two things the Map can show over the basemap, each with its own switch: *Park pins* and *Raw data* (all that is recorded or follows from it, chosen further by the layers). Code: `ShownOverlays`. |
| **Agreement** | The share of labelled time, among the time detection gives a class, where detection's class equals the label's. Unknown and not covered time are reported apart; with nothing to compare it is "no labelled time", not 0 %. Code: `domain.labels.Agreement`. |
| **Selection** | The period picked on the Map or the Timeline that the action sheet acts on: a loc's moment, a stop, a Move, a line piece or a dragged range. Code: `core.selection.Selection`, `SelectionStore`. |
| **Disagreement** | A labelled stretch where detection gives another class (Unknown and not covered don't count). Code: `disagreements`. |
| **Playhead** | The moment the scrubber (Map) or the cursor line (Timeline) points at; its place on the track is the cursor dot. |
| **Map request** | What the Map is asked to move its camera to: a place or the selection from the Timeline, the playhead after previous/next, the selection for *Zoom to selection*. Code: `core.selection.MapRequest`. |
| **Recording gap** | A time with nothing recorded (no loc, no estimate) for more than `detection.maxGapMinutes`; hatched on the Timeline. Code: `recordingGaps`. |
| **Move boundary** | The edit that moves the shared edge of two touching labels, keeping both. Code: `LabelEdits.moveBoundary`. |
| **Backup copy** | A copy of the whole database in `Documents/DudePark/dudepark-backup-<install id>.db` (Android 11+), refreshed when tracking stops and at most every 30 minutes while tracking. It survives an uninstall. Code: `core.backup`, `BackupRefresher`. Avoid: export, cloud backup (the data never leaves the phone). |
| **Restore** | Merging a picked backup copy into the live database, from Account › Data: rows whose time already exists are skipped, live labels win over backup labels (which are clipped around them), nothing is deleted. Code: `BackupRestorer`. |
| **Export** | One JSON file (`dudepark-export`) with a time range of the location log, activity estimates, labels and parking marks, the effective settings and the app version, for sharing a failure case. Written by *Export…* in Account › Data. Not the same as a backup copy (the whole database, for the same phone). Code: `ExportWriter`, `DataExporter`; format: [export-format](design/export-format.md). |
| **Imported file** | An export that is open for viewing: its rows live in a separate database (`imported.db`) and the Map and the Timeline show them, with the sender's settings in memory, instead of your own data. Never merged into your log; closed with *Close*, and gone after a cold start. Code: `DataView.Imported`, `RoomImportStore`. Avoid: restore (that merges a backup). |
| **Data source** | Which data the Map and the Timeline read: your own log or the imported file. Code: `core.datasource.DataSource`, `DataView`, `ViewedData`. |
| **Track analysis** | What detection makes of the viewed log in the chosen time range: the track, the class of each stop, loc and line piece, and the spans over time. One for the Map and the Timeline. Code: `core.track.AnalysedTrack`, `TrackAnalysis`. |
| **Segment** | One part of the most likely explanation of the track ([segmentation](specs/track-segmentation.md)): a Stop, a Move or a Lone loc. Code: `TrackSegment`, `segmentTrack`. |
| **Stop** | A segment of at least `detection.minStopLocs` locs (default 5) around one position; a loc is in a Stop only where its [stop probability](specs/track-segmentation.md#less-merging-t25) says so. Bridging turns it into a stationary point. |
| **Stop probability** | P(Stop) of a loc, the posterior probability, summed over all segmentations of its block, that it lies in a Stop. The labels Stop and Move follow it. Code: `stopProbabilities`. |
| **Move** | A segment of at least 3 locs at a constant velocity; a block of 3 locs or more that is too short for a Stop is one Move. Its locs are drawn as single locs, in the class that occurs most over its span. Code: `TrackSegment.Move`, `TrackMove`. |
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
| **Accuracy limit** | The worst accuracy in metres (default 50 m; 20 / 50 / 100 / 200) that *Hide inaccurate locs* still shows; locs without accuracy are always hidden then. Setting `detection.accuracyLimitMeters`; code: `filterInaccurate`. |
| **Stationary point** | The one point a stationary period (at least `detection.minStopLocs` locs, default 5) becomes on the map: weighted mean position, start time, end time, loc count (outliers included), outlier count and the combined accuracy of its locs (the 68 % radius of the period's σ). Code: `TrackPoint.Stationary`. |
| **Track point** | One point of the track the map draws: a single loc (`TrackPoint.Single`) or a stationary point. |
| **Time filter** | The map filter that shows only locs inside a time window: Today, Last 24 hours (default), Last 7 days, All, or Custom (whole local days). Code: `core.model.TimeFilter`; its `window(clock)` is a `TimeWindow` `[from, to)` in epoch millis with null for an open bound. |
| **Timeline** | The tab that draws what happened over time, newest at the top: a time gutter and the lanes *Activity* (one stacked bar per Google estimate, five classes), *Detected* (stationary periods, Moves and locs), *Labels* and *Speed*. Code: `feature.timeline`. |
| **Explore mode** | The map mode that shows any data in the database through filters (time filter, hide inaccurate locs, merge stationary periods). The other modes (default, candidates) come later. |
| **Tracking** | The app is recording locs in the background (foreground service running; `TrackingState`). It goes on until the user stops it. |
| **Resume** | Android ended the app's process while tracking and recreates the tracking service, which records again without the user's *Start*. |
| **Recorder** | The code that stores every loc a location source delivers into the location log (`LocationRecorder`); the tracking service only hosts it. |
| **Polling interval** | Time between requested locs (POC: 60 s). |
| **Mode change** | The moment the user switches mode of transport, e.g. from driving to walking. *Planned.* |
| **Candidate** | A loc or place that the filters think may be a mode change. *Planned.* |
| **Filter** | A rule that keeps or drops candidates. *Planned.* |
| **Pruning** | Deleting locs that are unlikely to matter once the log gets too big. *Planned.* |
| **Vehicle** | Something the user travels in and leaves somewhere (car, bike). *Planned.* |
| **Parking spot** | Where a vehicle was left: the place of a mode change away from that vehicle. *Planned.* |
