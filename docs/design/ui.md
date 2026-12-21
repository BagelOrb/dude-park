# User interface

## POC (see [spec](../specs/poc-location-log.md))
- **Home** (built in T2, `TrackingScreen` + `TrackingViewModel`): tracking
  status line, Start/Stop button, number of stored fixes, the latest fix
  (time, latitude, longitude, accuracy) and a **GPS check** button that opens
  the screen below. Shows a red message when precise location was denied or
  only approximate location was allowed, or when location is switched off in
  the system (re-checked each time the screen resumes). Start asks for fine +
  coarse location and, on Android 13+, notifications, and on Android 10+
  activity recognition (optional: tracking starts without it). Below the latest
  fix it shows the latest **activity estimate** (most likely type and
  confidence, e.g. "Walking (80%)"), or that activity isn't recorded because
  the permission is missing, or that there is no estimate yet. A **Show map**
  button opens the map. A **Restore from backup** button opens the system
  file picker (starting in `Documents/DudePark/`); afterwards a message says
  e.g. "Restored 120 fixes and 40 activity estimates (15 already present)", or
  why the file was refused (newer database version, not a Dude Park backup).
- **Map** (T3, `MapScreen` + `MapViewModel`): MapLibre `MapView` in an
  `AndroidView`, OpenFreeMap liberty style, attribution and logo kept visible.
  All stored fixes are red dots joined by a blue line in time order. The
  camera fits all fixes once when data first arrives (fixes within about
  100 m of each other: street-level zoom on their middle instead of an extreme fit); after that, new fixes only update the data, so panning isn't
  undone. Each fix with a known, positive accuracy also gets a shaded
  accuracy circle (T8): a geodesic ring of 64 points (`accuracyCircle`, pure) in
  a `FillLayer` below the line and dots, dot colour at 15 % opacity with a thin
  outline; overlapping circles darken where many fixes agree. Android reports
  one accuracy radius (68 % confidence), so it is a circle, not an ellipse. The
  camera fit ignores the circles. Tapping a dot (24 dp tolerance) shows a card with its time,
  accuracy and the activity estimate that belongs to the fix (if any); it sits at the top, so it never covers the attribution at the bottom. The logo, attribution and compass margins follow the system-bar insets (the map is edge-to-edge). With no fixes the map shows the default view (the Netherlands) and
  a card "No fixes recorded yet." Back returns to the home screen.
- Jetpack Compose with Material 3.

## GPS check screen (opened from home since T2)

One Compose screen (`GpsCheckScreen`, state from `GpsCheckViewModel`) with:

- a status line: waiting for permission, approximate-only or denied
  permission, GPS off, searching, fix received, no fix, or 60 s timeout
- latitude and longitude, 6 decimals (about 0.1 m resolution)
- the fix's accuracy, age and provider, so a stale or rough fix is obvious
- a **Refresh** button (disabled while searching)

The screen asks for fine + coarse location on start and whenever Refresh finds
permission missing. It shows the last known fix while it searches for a new
one. Material 3 theme with dynamic colour on Android 12+ (`DudeParkTheme`).
