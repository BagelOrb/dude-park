# Spec: Bottom tabs and accuracy circles

**Status:** T7 built, since replaced by [the parking spot first](spot-first-ui.md); T8 planned · **Tickets:** T7 [#20](https://github.com/BagelOrb/dude-park/issues/20),
T8 [#21](https://github.com/BagelOrb/dude-park/issues/21)

## Goal
The app gets a fixed bottom bar with three tabs (Status, Map, Account), and the
map shows how inaccurate each loc is.

## Out of scope
Settings, a debug tab, a database explorer (see the
[brainstorm](../product/brainstorm.md)); per-axis (elliptical) accuracy.

## User stories
1. A bar with three simple icons and labels is always at the bottom of the
   screen: **Status**, **Map**, **Account**. Tapping one switches to it; the
   selected tab is highlighted.
2. **Status** shows whether tracking is on (with Start/Stop), the GPS state
   (location on/off, permission, the latest loc with its age and accuracy,
   number of stored locs) and the latest activity estimate. The GPS check
   opens from here.
3. **Map** is the existing map.
4. **Account** (account-circle icon) opens an **Account menu**: a simple
   list of entries, each opening a sub-screen, one level deeper than the
   tabs. For now the only entry is **About**; more entries (preferences,
   subscriptions, vehicle types, …) are added only when they are built.
   **About** shows the app name and what it does, the version (`v<name>`,
   commit, database version), what the app uses and why (permissions and
   their current state: precise location, notifications, physical activity;
   services: Google Play services location and Activity Recognition,
   OpenFreeMap map tiles over the internet), and data: number of locs and
   activity estimates, where the backup copy is kept, and *Restore from
   backup*.
5. On the map every loc with a known accuracy has a shaded circle around its
   dot, with the accuracy as its radius in metres, so it grows and shrinks
   correctly when zooming.

## Behaviour details
- **Tabs:** Material 3 `NavigationBar` inside a `Scaffold` in `app`, one
  nested graph per tab (`status-graph` with `status` and `gps-check`, `map-graph` with `map`, `account-graph` with `account-menu` and `about`); the GPS check is
  a destination pushed on top of Status (the bar stays visible). Switching
  tabs keeps each tab's state (`saveState`/`restoreState`, `launchSingleTop`).
  Tapping the tab that is already selected pops it to its root (so Status
  from the GPS check shows Status); a tab counts as selected when any
  destination in its graph is on top (Status holds `status` and `gps-check`, Account holds `account-menu` and
  `about`).
  Back from Map goes to Status; back from About goes to the Account menu, and from there to Status; back from Status leaves the app.
  The start destination is Status. The map content is laid out above the bar,
  so the attribution stays visible.
- **Icons:** Material Symbols outlined, copied in as vector drawables
  (`ic_tab_status` = "monitoring"/pulse, `ic_tab_map` = "map",
  `ic_tab_account` = "account_circle"); no `material-icons-extended` dependency (too
  large without shrinking).
- **Feature packages:** `feature.tracking` keeps the Status screen
  (`TrackingScreen` becomes the Status screen), `feature.map` the map, new
  `feature.account` the Account menu and the About screen. The version footer and the *Restore
  from backup* button move from the Status screen to About (under Account). Features still
  don't depend on each other; `app` wires the tabs.
- **Accuracy circle:** Android only reports one horizontal accuracy value
  (`Location.getAccuracy()`, the radius in metres of 68 % confidence), so
  the shape is a circle, not an ellipse. A pure function builds, per loc with
  accuracy > 0, a geodesic circle polygon (64 points) around it; the
  `MapLibreAdapter` draws them in a `FillLayer` under the line and dots, in
  the dot colour at about 15 % opacity with a thin outline. Locs without
  accuracy get no circle. The camera fit stays based on the dots only.
  Overlapping circles darken where they stack, which shows where many locs
  agree.

## Tickets

### T7: Bottom tabs: Status, Map, Account · #20
**Blocked by:** T6 (#14), which adds the restore button that moves to About.
- Scaffold + `NavigationBar` + per-tab back stack in `app`; icons as vector
  drawables; Status = current home screen minus version footer and restore;
  `feature.account` (`AccountMenuScreen`, `AboutScreen` + `AboutViewModel`, with permission states
  from `LocationPrerequisites` and counts from the repositories).
- Tests: `AboutViewModel` state (version, permission states, counts,
  restore result); a pure tab model (tab list, start tab, which tab is
  selected for a destination route) with unit tests.
- Docs: [ui](../design/ui.md), [architecture](../design/architecture.md),
  decisions, TODO.

### T8: Accuracy circle around each loc on the map · #21 (done)
**Blocked by:** nothing.
- Pure `accuracyCircle(center, radiusMeters, points = 64)` returning a closed
  ring of `GeoPoint`s; included in the map features; drawn by the adapter.
- Tests: ring is closed, has the right number of points, every point is at
  the radius from the centre (haversine, within 0.5 %), correct at high
  latitude (longitude spread wider than latitude spread), no circle for
  missing or zero accuracy.
- Docs: [ui](../design/ui.md), decisions.

## Done when
T7 and T8 are merged with green checks and the docs describe what was built.
