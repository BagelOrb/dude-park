# Glossary

Use these words, with these meanings, in code, tests, docs and UI.

| Term | Meaning |
|------|---------|
| **Fix** | One position reading: latitude, longitude, time and optional accuracy, altitude, speed, bearing, provider. Code: `LocationFix`. Avoid: point, sample, location (too vague). |
| **Location log** | All fixes stored on the device, in time order. |
| **Tracking** | The app is recording fixes in the background (foreground service running; `TrackingState`). |
| **Recorder** | The code that stores every fix a location source delivers into the location log (`LocationRecorder`); the tracking service only hosts it. |
| **Polling interval** | Time between requested fixes (POC: 60 s). |
| **Mode change** | The moment the user switches mode of transport, e.g. from driving to walking. *Planned.* |
| **Candidate** | A fix or place that the filters think may be a mode change. *Planned.* |
| **Filter** | A rule that keeps or drops candidates. *Planned.* |
| **Pruning** | Deleting fixes that are unlikely to matter once the log gets too big. *Planned.* |
| **Vehicle** | Something the user travels in and leaves somewhere (car, bike). *Planned.* |
| **Parking spot** | Where a vehicle was left: the place of a mode change away from that vehicle. *Planned.* |
