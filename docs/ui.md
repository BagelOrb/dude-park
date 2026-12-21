# User interface

One screen, built in code (no XML layouts), with:

- a status line: waiting for permission, searching, fix received, or an error
- latitude and longitude, 6 decimals (about 0.1 m resolution)
- the fix's accuracy and age, so a stale or rough fix is obvious
- a **Refresh** button

Uses the framework Material theme (`Theme.Material.Light.DarkActionBar`), so
there's no AndroidX/Material Components dependency.
