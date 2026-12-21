# User interface

## POC (planned, see [spec](../specs/poc-location-log.md))
- **Home**: Start/Stop tracking, tracking status, number of stored fixes, the
  latest fix, and a button to open the map. Explains missing permissions or
  switched-off location.
- **Map**: all stored fixes as dots joined by a line in time order, zoomed to
  fit; tap a dot for time and accuracy.
- Jetpack Compose with Material 3.

## Current GPS check screen

One screen, built in code (no XML layouts), with:

- a status line: waiting for permission, searching, fix received, or an error
- latitude and longitude, 6 decimals (about 0.1 m resolution)
- the fix's accuracy and age, so a stale or rough fix is obvious
- a **Refresh** button

Uses the framework Material theme (`Theme.Material.Light.DarkActionBar`), so
there's no AndroidX/Material Components dependency.
