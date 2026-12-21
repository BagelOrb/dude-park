# TODO

In priority order. Finished items are removed; the specs and the
[decision log](docs/decisions.md) keep the history.

## 1. Build queue (specs done, build in this order)
- [ ] Next: T18 [track segmentation](docs/specs/track-segmentation.md) (#41), statistics being revised
- [ ] In parallel: T17 [Timeline tab](docs/specs/timeline-and-activity-colors.md) (#40) · T21 [settings carry over](docs/specs/settings-carry-over.md) (#53)

## 2. Verify on the real phone (Galaxy S25 FE)
- [ ] Verify on the real phone (Galaxy S25 FE): ~~install the T4 APK over the current one~~ (confirmed by the owner: newer APKs install over older ones and keep the data); tracking with the screen off (count rises ~1/min), stop from app and notification, map shows dots + line, tap card, attribution visible with 3-button navigation
- [ ] Verify T5 on the real phone: allow activity recognition on Start; after a few minutes the Status tab shows an estimate, and the map tap card shows one per fix
- [ ] Verify T6 on the real phone: after tracking, `Documents/DudePark/dudepark-backup-….db` exists (Files app); uninstall (not keeping data), install the APK again and *Restore from backup* (Account › Data) with that file; the fix count comes back; restoring it a second time adds nothing
- [ ] Verify T7 on the real phone: the bottom bar stays visible on every screen (also with 3-button navigation) and the map attribution sits above it; tabs keep their state when switching; re-tapping Status from the GPS check returns to Status; Account › About shows the permission states
- [ ] Verify T9 on the real phone: Map › Filters › *Merge stationary periods* (on by default): a stretch of lying still shows as one larger dot with an outline and a white ring and a circle, tap card with start–end, fix count, accuracy, activity; switching it off shows every fix again; the filter survives rotation; the Filters button, tap card, compass and attribution don't overlap (also with 3-button navigation); accuracy circles look right on the real map (T8)
- [ ] Verify T10 on the real phone: Map › Filters › *Time range*: default *Last 24 hours*, the button reads `Filters · Last 24 h`; each preset changes the points and the camera refits; *Custom…* (first and last day, no future days; cancel keeps the old choice) shows those whole days and the button reads e.g. `Filters · 3–5 Dec`; a range without fixes says "No fixes in this time range" and the camera stays; a new fix still appears while the map is open and doesn't move the camera; the choice survives rotation; merge stationary still works inside the range
- [ ] Verify T11 on the real phone: Map › Filters: *Hide inaccurate fixes* is on by default and hides fixes worse than 50 m (the dots and circles of vague fixes disappear, and no longer split a still period); *Advanced* opens two chip rows (significance 1/5/10 %, accuracy limit 20/50/100/200 m, defaults 5 % and 50 m); a long still period with one jumped fix becomes one point whose tap card says "· 1 outlier"; walking is not merged; switching the filters changes the map at once and survives rotation
- [ ] Verify T16 on the real phone: map dots are blue (vehicle), orange (on foot), aqua (bicycle), grey (still) or white with a grey ring (unknown) with a thin dark outline and white ring, readable on the real basemap, and the map looks the same in light and dark mode; a stop is coloured by its whole period; the tap card names the class; Map › Filters shows the five-class legend
- [ ] Verify T20 on the real phone: the track is drawn in the colour of the activity between its two points (blue vehicle, orange on foot, aqua bicycle, grey still) with a dark casing; Unknown pieces and gaps longer than *Longest gap in a stop* are grey and dashed, and the dashes show the basemap in their gaps (if the dashes look too faint or too thin, put a solid casing under them: drop the dashed casing layer's `lineDasharray` in `MapLibreAdapter`); a stop with Still and Unknown estimates is grey, not white; hiding inaccurate fixes joins the visible neighbours; the line has no tap target
- [ ] Verify T13 on the real phone: Account › Settings lists Tracking, Map and (collapsed) Detection; a changed number shows a dot and its unit, the dialog refuses values outside the range and has *Reset to default*; Map › Filters shows a "Custom: …" chip for a value that is no preset and its choices survive an app restart; changing *Longest gap in a stop* or the accuracy limit changes the map at once; the fix and activity intervals apply after Stop/Start; overflow *Save to file…* writes `dudepark-settings.json`, *Reset all* then *Load from file…* brings the values back
- [ ] Verify T15 on the real phone: Account › About shows rows only (no paragraphs) in App, Environment, Permissions and Data; Google Play services version is a number (not "—"), activity recognition says `available` (after revoking Physical activity: `not-granted`), MapLibre 13.8.0, tiles host `tiles.openfreemap.org`; long-press selects a value and *Copy all* pastes every row; last backup says "never" on a fresh install and a time after tracking stops; *Imported file* says "none"; there is no Restore button any more
- [ ] Verify T12 on the real phone with the 17:28–18:10 stop: the two stops merge into one stationary point of 24 fixes, whose circle is smaller (about ±5 m) than either stop's before; the tap card shows that accuracy; a trip away and back (activity estimate in a vehicle) keeps two stops; Account › Settings › Detection has the three new settings (*Error correlation time*, *Longest gap bridged between stops*, *Confidence that counts as moving*)

- [ ] Verify T14 on the real phone (and a second phone or the chat on this one): Account › Data has Export…, Open export… and *Restore from backup* (it works from there). *Export…* preselects the map's range, counts the rows and shows the location-history warning; *Share* opens the share sheet and the file arrives in a chat app (open the JSON in a text editor: one record per line, readable); *Save…* writes `dudepark-export-<first day>_<last day>.json` to a folder you pick. Send that file to another phone (or yourself in a chat) and tap it: the app opens on the Map with the banner "Viewing <file> · <model> · <range>", the same track as the sender's map; *Use my settings* in the banner's ⋮ menu changes the result when your settings differ; the banner, Filters button and compass don't overlap (the compass is a little lower than without the banner); Status keeps recording and your own data is not in the view; Account › About shows the file name; *Close* returns to your data; kill the app and start it again: you are on your own data and the file is gone from the app (re-open it from Data). A random text file or a JSON that isn't an export shows a message and changes nothing; Settings › *Load from file…* with the export applies its non-default non-map settings. Also *Export…* of *All* with several days of data finishes without a stall

## 2b. Follow-ups
- [ ] Later (owner's call): T19 [short pauses](docs/specs/track-segmentation.md) (#42), filtering traffic-light stops between stretches of the same transport; specced, not scheduled
- [ ] Follow-up: estimate τ (`detection.errorCorrelationMinutes`) from the user's still periods; check that long stops' shrunk σ doesn't keep separate visits to one spot apart too often
- [ ] Timeline accessibility: per-item semantics for the Canvas (it only has a summary contentDescription now)
- [ ] Segmentation: if the required AR(1) still-phone test fails or the phone shows splits, try a ln(m) change-point penalty (c·ln(m)/2 per segment for the free change point) and a minimum displacement for a Move

## 3. Owner setup (can't be done by agents)
- [ ] Protect `main` in GitHub settings: require a PR, require the `checks`
  status check, require linear history, include administrators. Allow only
  squash merges; delete branches after merge. See [workflow](docs/development/workflow.md).

## 4. ‼️ Must fix: battery drain
- [ ] The POC polls high-accuracy GPS every minute, all the time. Must be
  fixed before any real-world use. The fix uses Activity Recognition
  transitions (ENTER/EXIT events) to only poll GPS around movement. See
  [battery](docs/design/battery.md).
- [ ] Later, a larger feature: adaptive GPS sampling, with the interval chosen
  from the activity estimate and from the movement the GPS itself shows
  (see [brainstorm](docs/product/brainstorm.md)).

## 5. POC follow-ups (from the reviews of #8 and #9)
- [ ] Tracking: report the real failure reason. A Room error while saving a
  fix shows as `LocationUnavailable` and a refused foreground start
  (`IllegalStateException`) as `PermissionRevoked`; give each its own reason.
- [ ] Tracking: a failure message stays on screen until the next successful start (also while the permission prompt is up); clear it when Start is tapped.
- [ ] Map: with no network (or a tile-server outage) the style never loads, so the map is blank and the dots/line aren't drawn; fall back to an empty inline style or handle the style-load failure.
- [ ] Map: camera, "fitted" flag and selected dot are lost on rotation/recreation (`remember`, `onCreate(null)`); save them.
- [ ] Tracking: `ACTION_STOP` on a fresh service briefly posts and removes the notification (flicker).
- [ ] Activity updates: if the process dies while tracking, the Play services registration outlives it until the next Start/Stop.
- [ ] Activity updates: granting the permission while tracking doesn't start updates until the next Start.
- [ ] Map: the tap card reuses the Status screen's accuracy string; give it its own.

## 6. Next features (see [brainstorm](docs/product/brainstorm.md))
- [ ] Mode-of-transport change detection (activity estimates + transitions + GPS track)

## 7. Before other devices or a public release
- [ ] Release signing: a secret release key instead of the committed debug key (anyone can sign with the committed one).
- [ ] The APK only contains `arm64-v8a` native code (MapLibre), to keep it small for the one test phone. Before supporting other devices or emulators (x86_64), drop the `abiFilters` in `app/build.gradle.kts` or ship an App Bundle / per-ABI APK splits. See [build](docs/development/build.md).
