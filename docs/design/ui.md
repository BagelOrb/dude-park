# User interface

## POC (see [spec](../specs/poc-location-log.md))
- **Home** (built in T2, `TrackingScreen` + `TrackingViewModel`): tracking
  status line, Start/Stop button, number of stored fixes, the latest fix
  (time, latitude, longitude, accuracy) and a **GPS check** button that opens
  the screen below. Shows a red message when precise location was denied or
  only approximate location was allowed, or when location is switched off in
  the system (re-checked each time the screen resumes). Start asks for fine +
  coarse location and, on Android 13+, notifications. A **Show map** button
  opens the map.
- **Map** (T3, `MapScreen` + `MapViewModel`): MapLibre `MapView` in an
  `AndroidView`, OpenFreeMap liberty style, attribution and logo kept visible.
  All stored fixes are red dots joined by a blue line in time order. The
  camera fits all fixes once when data first arrives (one fix: street-level
  zoom on it); after that, new fixes only update the data, so panning isn't
  undone. Tapping a dot (24 dp tolerance) shows a card with its time and
  accuracy. With no fixes the map shows the default view (the Netherlands) and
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
