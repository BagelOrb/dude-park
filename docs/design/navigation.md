# Navigation

Every screen, mode, sheet, dialog and menu, and what leads from one to the other. Read it before changing the UI or
reasoning about UX; what the screens hold is in [User interface](ui.md).

## Keeping it true
- A PR that adds, moves or removes an interaction, or changes its condition, updates this file.
- An edge is `from -->|"interaction [condition]"| to`, one per line. What opens a thing, and when, is said only by the edges
  into it; the tables don't repeat it.
- Node ids stay when a label changes. Prefixes: `s_` screen, `m_` mode (a state of a screen), `o_` overlay (sheet, dialog,
  menu, card or panel), `x_` outside the app, `g_` content shared by two places.
- Shapes: `["screen"]`, `(["mode"])`, `{{"overlay"}}`, `[["outside the app"]]`.
- Back (the system's, or a screen's arrow) is in the tables, not drawn.

In the tables, **Presses** is the fewest taps or drags from Home as it opens (`m_answer`).

## UX checks
After a change, walk the graph (how a change is decided on is in [UX](ux.md#deciding)):
- **Depth:** is what is needed daily at most 1 press away, and nothing rare above it?
- **Dead ends and traps:** can every node be left, by back and by something visible? Does back lead where one came from?
- **Two ways:** two edges to one node from the same place, or two nodes answering the same question?
- **Scope:** does anything on a parking or vehicle change something app-wide?
- **Developer things:** can a node meant for development be reached without developer mode?
- **Lost ways:** after removing an edge, is every node still reachable in every state (no vehicle, left, guess)?

## Overview

`s_home` is split into its modes [below](#home). `g_raw` is both views of [Raw data](#raw-data).

```mermaid
flowchart LR
  x_launcher[["App icon"]]
  s_home["Home"]
  s_add["Add vehicle"]
  s_history["History"]
  s_parking["Parking"]
  s_tracking["Tracking"]
  s_settings["Settings menu"]
  g_raw["Raw data: Map and Timeline"]
  x_file[["Export file in another app"]]

  x_launcher -->|"tap"| s_home
  s_home -->|"+ after the last vehicle, or Add vehicle [nothing to show yet, no backup copy to restore]"| s_add
  s_home -->|"History, in the vehicle menu, or its icon on the map [nothing to show]"| s_history
  s_history -->|"select a trip, Parking [it left a pin]"| s_parking
  s_home -->|"banner: Tracking details [off or needs action]"| s_tracking
  s_home -->|"Settings button"| s_settings
  s_settings -->|"Tracking"| s_tracking
  s_settings -->|"Advanced, Raw data [developer mode]"| g_raw
  s_settings -->|"Data & storage, Open export, pick a file"| g_raw
  x_file -->|"open or share to Dude Park"| g_raw
```

## Home
The Settings button is there in every state of Home but `m_location`; so is the `+`, after the last vehicle, once there is
one to show. `m_location`, `m_parking_move` and the map of `s_add` are
the same [location chooser](ui.md#location-chooser-locationchooser).

```mermaid
flowchart TD
  m_answer(["The answer: sheet low"])
  m_details(["Details: sheet raised"])
  m_location(["Location: the vehicle's pin in the middle, address bar, detected places, Set / Cancel"])
  o_places{{"Detected places (expandable list)"}}
  o_hide_guesses{{"Hide guesses?"}}
  o_vehicle_menu{{"Vehicle menu"}}
  o_swap{{"Swap vehicle list"}}
  o_delete{{"Delete this vehicle?"}}
  x_maps[["Maps app"]]
  x_share[["Share sheet"]]
  x_location_perm[["Location permission"]]
  x_perms[["Location, notification, activity permissions"]]
  x_backup_files[["System file picker"]]

  m_answer -->|"Restore from backup [data was damaged, a copy is known]: vehicles come back"| m_answer
  m_answer -->|"Choose backup file [data was damaged, no readable copy known]"| x_backup_files
  x_backup_files -->|"a backup picked: vehicles come back"| m_answer
  m_answer -->|"✕ on the damage notice: Undo offered"| m_answer
  m_answer -->|"drag up or tap the handle [something to show]"| m_details
  m_answer -->|"vehicle chip or map pin"| m_details
  m_answer -->|"Set location [nothing to show, while tracking]"| m_location
  m_answer -->|"⋮ beside the name [something to show]"| o_vehicle_menu
  m_details -->|"⋮ beside the name"| o_vehicle_menu
  o_vehicle_menu -->|"Change location"| m_location
  o_vehicle_menu -->|"Swap vehicle [park pin with another option]"| o_swap
  o_vehicle_menu -->|"Delete vehicle [tracked]"| o_delete
  o_delete -->|"Delete: Undo offered"| m_answer
  m_details -->|"vehicle chip or map pin of another"| m_details
  m_details -->|"Mark as parked [left]"| m_answer
  m_details -->|"Navigate [not left]"| x_maps
  m_details -->|"share icon next to Navigate [not left]"| x_share
  m_details -->|"drag down, tap the handle or back"| m_answer
  m_location -->|"Set here: Undo offered"| m_answer
  m_location -->|"Cancel or back [opened from the answer]"| m_answer
  m_location -->|"Cancel or back [opened from the details]"| m_details
  m_location -->|"map pin of the vehicle it is about [opened from the details]"| m_details
  m_location -->|"map pin of another [same transport]: swaps them, Undo offered"| m_details
  m_location -->|"address bar: centres the map there"| m_location
  m_location -->|"expand [places found]"| o_places
  o_places -->|"tap a row: centres the map and chooses it"| m_location
  m_location -->|"tap a numbered marker: the same"| m_location
  m_location -->|"drag the accuracy ring: zooms to it"| m_location
  m_answer -->|"my-location button [permission missing]"| x_location_perm
  m_details -->|"my-location button [permission missing]"| x_location_perm
  m_location -->|"my-location button [permission missing]"| x_location_perm
  m_answer -->|"Navigate [not left]"| x_maps
  m_answer -->|"Start tracking, in the banner or on an empty Home [something not granted]"| x_perms
  m_answer -->|"Mark as parked [left]"| m_answer
  m_answer -->|"by itself [a vehicle just became tracked, guesses shown, pins.askAboutGuesses]"| o_hide_guesses
```

| Node | Answers | Back | Presses | Code |
|------|---------|------|---------|------|
| `m_answer` | Where is it, since when, how far? | leaves the app | 0 | `HomeScreen`, `HomeAnswer` in `HomeSheet.kt` |
| `m_details` | How did it get there, and what can I add or correct? | `m_answer` | 1 | `ParkingAbout` in `ParkingScreen.kt` |
| `o_vehicle_menu` | What can I do to this vehicle? | closes | 1 | `VehicleMenuButton` |
| `o_delete` | Really stop following it? | closes, nothing deleted (also *Cancel*) | 2 | `DeleteDialog` in `VehicleMenu.kt` |
| `m_location` | Where is it really? | where it was opened from | 2; 1 with nothing to show | `ChangeLocation.kt`, `LocationChooser.kt` |
| `o_places` | Where did the app see something being left? | folds, stays in `m_location` | 3; 2 with nothing to show | `DetectedPlaces` in `LocationChooser.kt` |
| `o_hide_guesses` | Keep seeing guesses? | closes, guesses kept | by itself | `HideGuessesDialog` |

## Parking details, add and history
`g_about` is the same content in Home's raised sheet and on the page of one parking.

```mermaid
flowchart TD
  m_details(["Home: details"])
  s_history["History"]
  m_trip(["History: a trip selected"])
  o_history_vehicles{{"Vehicles to choose from"}}
  o_history_also{{"Walking, Standing still"}}
  s_parking["Parking (page)"]
  g_about["All about a parking"]
  m_parking_move(["Parking: moving the pin"])
  o_editor{{"Vehicle editor"}}
  o_vehicle_menu{{"Vehicle menu"}}
  o_swap{{"Swap vehicle list"}}
  o_photo{{"Photo, full screen"}}
  m_answer(["Home: the answer"])
  s_add["Add vehicle"]
  x_picture[["Photo picker or camera app"]]
  x_maps[["Maps app"]]
  x_share[["Share sheet"]]
  x_location_perm[["Location permission"]]

  m_details --- g_about
  s_parking --- g_about
  m_answer -->|"History icon [nothing to show]: all trips"| s_history
  s_history -->|"vehicle chip"| o_history_vehicles
  o_history_vehicles -->|"All trips, a vehicle or Unassigned"| s_history
  s_history -->|"filter icon"| o_history_also
  o_history_also -->|"Walking, Standing still: in place"| o_history_also
  s_history -->|"scroll the list: other trips on the map"| s_history
  s_history -->|"tap a row, line or pin: zooms to it"| m_trip
  m_trip -->|"tap another one"| m_trip
  m_trip -->|"tap it again: the map goes back"| s_history
  m_trip -->|"a vehicle or Unassigned [trip has ended]: Undo offered"| m_trip
  m_trip -->|"Parking [it left a pin]"| s_parking
  o_vehicle_menu -->|"History [Home]: its trips, or all of a guess or mark"| s_history
  s_parking -->|"⋮ beside the name [something to do]"| o_vehicle_menu
  o_vehicle_menu -->|"Change location [parking is there]: moves only this parking"| m_parking_move
  o_vehicle_menu -->|"Swap vehicle [park pin with another option]"| o_swap
  m_parking_move -->|"Set, Cancel, back or its own pin"| s_parking
  m_parking_move -->|"address bar: centres the map there"| m_parking_move
  m_parking_move -->|"drag the accuracy ring: zooms to it"| m_parking_move
  m_parking_move -->|"my-location button [permission missing]"| x_location_perm
  s_parking -->|"my-location button [permission missing]"| x_location_perm
  s_parking -->|"Show trip / Show location [a trip is known]"| s_parking
  s_parking -->|"Navigate"| x_maps
  s_parking -->|"share icon next to Navigate [parked there now]"| x_share
  g_about -->|"vehicle icon [park pin]"| o_editor
  g_about -->|"Parking situation: choose or take [park pin or mark]"| x_picture
  g_about -->|"tap the photo"| o_photo
  o_editor -->|"choose or take picture"| x_picture
  s_add -->|"Add here: shows the new vehicle"| m_answer
  s_add -->|"drag the accuracy ring: zooms to it"| s_add
  s_add -->|"address bar, or a detected place in the list or on the map: centres the map there"| s_add
  s_add -->|"opens [permission missing, asks once]"| x_location_perm
  s_add -->|"my-location button [permission missing]"| x_location_perm
```

The note is edited in place. A parking of a ride end (no park pin or mark) has no note, photo or editor.

| Node | Answers | Back | Presses | Code |
|------|---------|------|---------|------|
| `s_add` | What else do I track, and where is it? | Home | 1 | `AddVehicleScreen` |
| `s_history` | Where has it been? | Home | 2 | `HistoryScreen` |
| `m_trip` | How did this trip go, and with what? | `s_history` | 3 | `EntryRow` in `HistoryCard.kt` |
| `o_history_vehicles` | Whose trips? | closes | 3 | `VehicleFilter` in `HistoryCard.kt` |
| `o_history_also` | What else than trips? | closes | 3 | `AlsoShown` in `HistoryCard.kt` |
| `s_parking` | All about one past or present parking | `m_trip` | 4 | `ParkingScreen` |
| `m_parking_move` | Where exactly did this one stand? | `s_parking` | 5 | `ParkingScreen` |
| `o_editor` | What is this vehicle called and like? | closes it (also *Done*) | 2 | `VehicleEditor` |
| `o_swap` | Which vehicle was it really? | closes it (also *Cancel*) | 2 | `SwapDialog` |
| `o_photo` | What did it look like there? | closes (also tap) | 2 | `PhotoImage` in `Details.kt` |

## Settings

```mermaid
flowchart LR
  s_settings["Settings menu"]
  o_settings_all{{"Overflow menu"}}
  s_detection["Detection settings"]
  s_tracking["Tracking"]
  s_recording["Recording settings"]
  s_data["Data & storage"]
  s_backup["Backup settings"]
  s_advanced["Advanced"]
  s_map_display["Raw map display"]
  s_gps["GPS check"]
  s_battery["Battery use"]
  s_about["About"]
  o_value{{"Setting's value (number or choice)"}}
  o_export{{"Export dialog"}}
  o_range{{"Custom date range"}}
  o_restore{{"Replace settings?"}}
  g_raw["Raw data"]
  x_files[["System file picker"]]
  x_share[["Share sheet"]]
  x_app_settings[["Android app settings"]]
  x_perms[["Location, notification, activity permissions"]]

  s_settings -->|"Detection settings"| s_detection
  s_settings -->|"Tracking"| s_tracking
  s_settings -->|"Data & storage"| s_data
  s_settings -->|"Advanced"| s_advanced
  s_settings -->|"About"| s_about
  s_settings -->|"⋮"| o_settings_all
  o_settings_all -->|"Reset all: at once"| s_settings
  o_settings_all -->|"Save to file, Load from file"| x_files
  s_tracking -->|"Recording settings"| s_recording
  s_tracking -->|"Start tracking [something not granted]"| x_perms
  s_tracking -->|"Open app settings [a hint is shown]"| x_app_settings
  s_data -->|"Export"| o_export
  o_export -->|"Custom"| o_range
  o_export -->|"Save"| x_files
  o_export -->|"Share"| x_share
  s_data -->|"Open export"| x_files
  x_files -->|"an export picked"| g_raw
  s_data -->|"Restore from backup"| x_files
  x_files -->|"a backup with settings picked, and I have changed mine"| o_restore
  s_data -->|"Backup settings"| s_backup
  s_advanced -->|"Raw data [developer mode]"| g_raw
  s_advanced -->|"Raw map display [developer mode]"| s_map_display
  s_advanced -->|"GPS check [developer mode]"| s_gps
  s_advanced -->|"Battery use [developer mode]"| s_battery
  s_detection -->|"tap a row"| o_value
  s_recording -->|"tap a row"| o_value
  s_backup -->|"tap a row"| o_value
  s_advanced -->|"tap a row"| o_value
  s_map_display -->|"tap a row"| o_value
```

Developer mode is a switch on `s_advanced`. Switches change in place; on `s_advanced` the detection, classification
and battery sections start folded. `s_data` has *Close export* while one is open. `s_about` has *Copy all*, and a press on an error unfolds its stack trace.

| Node | Answers | Back | Presses | Code |
|------|---------|------|---------|------|
| `s_settings` | What can I change or manage? | Home | 1 | `SettingsMenuScreen` |
| `o_settings_all` | Reset, save or load all settings | closes | 2 | `AllSettingsMenu` in `SettingsMenuScreen.kt` |
| `s_detection` | When is a parking set, how does it look? | `s_settings` | 2 | `SettingsScreen`, page `PARKING` |
| `s_tracking` | Is it recording, and what does it lack? | `s_settings`, or Home from the banner | 2; 1 by the banner | `TrackingScreen` |
| `s_recording` | What is recorded, how often? | `s_tracking` | 3; 2 by the banner | `SettingsScreen`, page `TRACKING` |
| `s_data` | Export, open, restore, back up | `s_settings` | 2 | `DataScreen` |
| `s_backup` | How often is the backup refreshed, how many stay? | `s_data` | 3 | `SettingsScreen`, page `BACKUP` |
| `s_advanced` | Fine-tuning; developer mode | `s_settings` | 2 | `SettingsScreen`, page `ADVANCED`; `DeveloperEntries` |
| `s_map_display` | What does the raw data map draw? | `s_advanced` | 3 | `SettingsScreen`, page `MAP` |
| `s_gps` | Does GPS work right now? | `s_advanced` | 3 | `GpsCheckScreen` |
| `s_battery` | How much battery does recording take? | `s_advanced` | 3 | `BatteryScreen` |
| `s_about` | Which version, permissions, amounts? Why did the app stop? | `s_settings` | 2 | `AboutScreen` |
| `o_value` | Change one number or choice | closes | 3 | `EditDialog` in `SettingsScreen.kt` |
| `o_export` | Which time range, and where to? | closes | 3 | `ExportDialog` in `DataScreen.kt` |
| `o_range` | From which day to which? | closes | 4 | `CustomRangeDialog` |
| `o_restore` | Whose settings from now on? | keeps mine | 4 | `SettingsPromptDialog` in `DataScreen.kt` |

## Raw data
Of my own log or of an opened export. An export is read-only and has no park pins.

```mermaid
flowchart TD
  s_raw_map["Raw data: Map"]
  s_timeline["Raw data: Timeline"]
  o_banner{{"Export banner [an export is open]"}}
  o_filters{{"Filters sheet"}}
  o_range_raw{{"Custom date range"}}
  o_loc{{"Loc card"}}
  o_inspect{{"Inspect dialog"}}
  o_marker{{"Parking mark or park pin card"}}
  o_actions{{"Map action sheet"}}
  o_event{{"Event card"}}
  o_selection{{"Timeline action sheet"}}
  o_date{{"Date picker"}}
  x_location_perm[["Location permission"]]

  s_raw_map -->|"Timeline tab"| s_timeline
  s_timeline -->|"Map tab"| s_raw_map
  s_raw_map --- o_banner
  s_timeline --- o_banner
  s_raw_map -->|"Filters button"| o_filters
  s_raw_map -->|"my-location button [permission missing]"| x_location_perm
  o_filters -->|"Custom"| o_range_raw
  s_raw_map -->|"tap a loc"| o_loc
  o_loc -->|"Inspect [not in a period]"| o_inspect
  s_raw_map -->|"tap a parking mark or park pin"| o_marker
  s_raw_map -->|"tap the track, or long-press and drag"| o_actions
  o_actions -->|"Show in Timeline"| s_timeline
  s_timeline -->|"tap an event"| o_event
  s_timeline -->|"long-press and drag"| o_selection
  o_event -->|"Select"| o_selection
  o_event -->|"Show on map"| s_raw_map
  o_selection -->|"Show on map"| s_raw_map
  s_timeline -->|"Date"| o_date
  s_timeline -->|"Custom range chip"| o_range_raw
```

In place on the map: the *Park pins* and *Raw data* switches, the legend, the control bar (play, speed, *Follow*, previous and
next stop, scrubber), the my-location button. On the Timeline: time range, day and zoom chips, scroll and pinch.

| Node | Answers | Back | Presses | Code |
|------|---------|------|---------|------|
| `s_raw_map` | Where was the phone? | the screen the raw data was opened over | 3 | `MapScreen` |
| `s_timeline` | When was it doing what? | the same | 4 | `TimelineScreen` |
| `o_banner` | Whose data is this? *Close export* returns to own data in place; *⋮* has *Use my settings* | — | with the views | `ImportBanner` |
| `o_filters` | What of the log is shown, how is it detected? | closes | 4 | `FiltersSheet` |
| `o_loc` | What is this point? | leaves the raw data | 4 | `TapCard` |
| `o_inspect` | Everything known about one loc | closes | 5 | `InspectDialog` |
| `o_marker` | What is this marker? *Delete* | leaves the raw data (*Close* closes it) | 4 | `ParkingCard`, `ParkPinCard` |
| `o_actions` | What can I do with this stretch? | leaves the raw data (*Close* closes it) | 4 | `SelectionActionSheet` |
| `o_event` | What happened then? | leaves the raw data | 5 | `HitCard` in `TimelineCards.kt` |
| `o_selection` | What can I do with this time? | leaves the raw data (*Close* closes it) | 5 | `SelectionActionSheet` |
| `o_range_raw` | From which day to which? | closes | 5 from the map | `CustomRangeDialog` |
| `o_date` | Which day? | closes | 5 | `DayDialog` in `TimelineHeader.kt` |

## From outside the app

```mermaid
flowchart LR
  x_launcher[["App icon"]]
  x_tracking_note[["Tracking notification"]]
  x_stopped_note[["Tracking-has-stopped notification"]]
  x_blind_note[["New-parkings-are-not-noticed notification"]]
  x_parking_note[["Notification after parking"]]
  x_file[["Export file in another app"]]
  s_app["The app, where it was left (at first Home)"]
  m_details(["Home: details"])
  m_location(["Home: location"])
  s_raw_map["Raw data: Map"]
  s_tracking["Tracking"]
  x_location_settings[["System's location settings"]]
  x_app_settings[["Android app settings"]]
  x_stopped[["Tracking stops, app not opened"]]
  x_started[["Tracking starts, app not opened"]]

  x_launcher -->|"tap"| s_app
  x_tracking_note -->|"tap"| s_app
  x_tracking_note -->|"Stop tracking"| x_stopped
  x_tracking_note -->|"swipe away: it comes back"| x_tracking_note
  x_stopped_note -->|"tap [couldn't resume]"| x_started
  x_stopped_note -->|"tap [otherwise]"| s_app
  x_blind_note -->|"tap [location is off]"| x_location_settings
  x_blind_note -->|"tap [resumed without background location]"| x_app_settings
  x_blind_note -->|"tap [no locs otherwise]"| s_tracking
  x_parking_note -->|"tap [its parking is on Home]"| m_details
  x_parking_note -->|"Change location [its parking is on Home]"| m_location
  x_file -->|"open or share [also without developer mode]"| s_raw_map
```

A file that can't be read shows a toast and opens nothing. Code: `MainActivity`, `importUriOf`, `TrackingNotifications`,
`SystemParkingNotification`, `openParkingOf`, `openRawData` in `RawDataGraph.kt`. The [notification after parking](../specs/parking-notification.md) closes the screens over Home; when its
parking is no longer there it opens `m_answer`. Back from its `m_location` leads to `m_details`. The tracking
screen closes them too (`GoesToTrackingWhen`), so back leads to Home. There are no widgets, app shortcuts or deep links.
