# Glossary

Use these words, with these meanings, in code, tests, docs and UI.

| Term | Meaning |
|------|---------|
| **Fix** | One position reading: latitude, longitude, time and optional accuracy, altitude, speed, bearing, provider. Code: `LocationFix`. Avoid: point, sample, location (too vague). |
| **Location log** | All fixes stored on the device, in time order. |
| **Activity estimate** | Google's guess how the user is moving at one moment: a confidence (0–100) per activity type (in a vehicle, on a bicycle, on foot, walking, running, still, tilting, unknown). Recorded about every minute while tracking. Code: `ActivityEstimate`. The estimate of a fix is the latest one at or before it, at most 2 minutes earlier. |
| **Backup copy** | A copy of the whole database in `Documents/DudePark/dudepark-backup-<install id>.db` (Android 11+), refreshed when tracking stops and at most every 30 minutes while tracking. It survives an uninstall. Code: `core.backup`, `BackupRefresher`. Avoid: export, cloud backup (the data never leaves the phone). |
| **Restore** | Merging a picked backup copy into the live database, from the About screen: rows whose time already exists are skipped, nothing is deleted. Code: `BackupRestorer`. |
| **Stationary period** | Consecutive fixes of the user standing still: each within 2 × its own accuracy of the period's weighted mean position, at most 5 minutes apart, with an accuracy of at most 100 m. Code: `mergeStationaryPeriods` in `domain.detection`. |
| **Stationary point** | The one point a stationary period of 2 or more fixes becomes on the map: weighted mean position, start time, end time, fix count and the smallest accuracy among its fixes. Code: `TrackPoint.Stationary`. |
| **Track point** | One point of the track the map draws: a single fix (`TrackPoint.Single`) or a stationary point. |
| **Time filter** | The map filter that shows only fixes inside a time window: Today, Last 24 hours (default), Last 7 days, All, or Custom (whole local days). Code: `TimeFilter` in `feature.map`; its `window(clock)` is a `TimeWindow` `[from, to)` in epoch millis with null for an open bound. |
| **Explore mode** | The map mode that shows any data in the database through filters (time filter, merge stationary periods). The other modes (default, candidates) come later. |
| **Tracking** | The app is recording fixes in the background (foreground service running; `TrackingState`). |
| **Recorder** | The code that stores every fix a location source delivers into the location log (`LocationRecorder`); the tracking service only hosts it. |
| **Polling interval** | Time between requested fixes (POC: 60 s). |
| **Mode change** | The moment the user switches mode of transport, e.g. from driving to walking. *Planned.* |
| **Candidate** | A fix or place that the filters think may be a mode change. *Planned.* |
| **Filter** | A rule that keeps or drops candidates. *Planned.* |
| **Pruning** | Deleting fixes that are unlikely to matter once the log gets too big. *Planned.* |
| **Vehicle** | Something the user travels in and leaves somewhere (car, bike). *Planned.* |
| **Parking spot** | Where a vehicle was left: the place of a mode change away from that vehicle. *Planned.* |
