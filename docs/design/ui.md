# User interface

## POC (planned, see [spec](../specs/poc-location-log.md))
- **Home**: Start/Stop tracking, tracking status, number of stored fixes, the
  latest fix, and a button to open the map. Explains missing permissions or
  switched-off location.
- **Map**: all stored fixes as dots joined by a line in time order, zoomed to
  fit; tap a dot for time and accuracy.
- Jetpack Compose with Material 3.

## GPS check screen (home screen until T2)

One Compose screen (`GpsCheckScreen`, state from `GpsCheckViewModel`) with:

- a status line: waiting for permission, approximate-only or denied
  permission, GPS off, searching, fix received, no fix, or 60 s timeout
- latitude and longitude, 6 decimals (about 0.1 m resolution)
- the fix's accuracy, age and provider, so a stale or rough fix is obvious
- a **Refresh** button (disabled while searching)

The screen asks for fine + coarse location on start and whenever Refresh finds
permission missing. It shows the last known fix while it searches for a new
one. Material 3 theme with dynamic colour on Android 12+ (`DudeParkTheme`).
