# TODO

All open work, the most important first. Only work an agent can (partly) do, plus the few steps that wait for the owner; the owner verifies on the
phone, so there are no phone-check items. Finished items are removed; the specs and the [decision log](docs/decisions.md) keep the history.

- **Order** is importance: first what loses data or parkings, or keeps the app from daily use; then what makes the answer better or
  quicker; then comfort, and what only a public release needs. Move an item when that changes.
- **Number:** an item keeps its DP number when it moves, and a number is never used again. Next free number: DP-41.
- **Size** is a rough guess: S is one small PR, M one or two, L several.
- **Needs a decision:** the owner answers first; a proposal helps. New ideas start in the [brainstorm](docs/product/brainstorm.md).

## Highest

### DP-1: Use far less battery while moving
Improvement · L · ready · related DP-6, DP-17, DP-25

GPS rests while the user is still, but polls at high accuracy every minute during all movement. This must be better before any real-world use: an app that drains the phone gets switched off, and then it knows nothing. The owner's phone is needed for the measurements.

- [ ] Write down how to measure drain per hour, and take a baseline; the guessed costs in *Battery use* then become measured ones
- [ ] Use balanced priority where precision isn't needed, and deliver locs in batches (`setMaxUpdateDelayMillis`)
- [ ] Spec for adaptive GPS sampling: the interval follows from the activity estimate and from the movement the GPS itself shows, dense around likely changes of transport. Consider Google's Transition API as a cheap trigger
- [ ] Build adaptive GPS sampling
- [ ] Measure again and record before and after

**Done when:** Drain per hour is recorded before and after, and parkings are found as well as before on the test journeys.

**See:** [Battery](docs/design/battery.md), [Location](docs/design/location.md), [Brainstorm](docs/product/brainstorm.md)

### DP-2: Say so when tracking runs but records nothing
Bug · M · ready · related DP-5, DP-8, DP-12, DP-14

Tracking can stop or go blind without anyone being told: only a refused resume gives a notification. The user finds out when a parking is missing.

- [ ] Notify when a recording fails later on, also after a resume
- [ ] Notify when no locs come in for a set time while GPS should be polling (possible on Android 10–13 without background location). GPS resting while still doesn't count
- [ ] Notice that location is switched off during a recording; now that is only checked when the tracking screen opens
- [ ] Take the notification away when locs come in again

**Done when:** Every way a recording can go blind gives one notification that says what to do, and none appears during a normal still period.

**See:** [Location](docs/design/location.md)

### DP-3: Never lose the database and its backup together
Bug · M · ready · related DP-13, DP-17, DP-28, DP-34

When SQLite finds the database corrupt, Android's default is to delete it, and the app doesn't override that. The next saved loc then makes a new backup copy, which replaces the last good one with a nearly empty one. Unlikely, but it would cost everything.

- [ ] Set a corrupt database aside instead of deleting it
- [ ] Keep the previous backup copies: a few generations instead of one
- [ ] Don't replace a backup copy by one that holds much less
- [ ] Tell the user, and offer *Restore from backup*

**Done when:** A test corrupts the database file: the file is kept, the last good backup copy is still there, and restoring brings the data back.

**See:** [Data storage](docs/design/data.md)

### DP-4: Show the vehicle on a map without a network
Bug · S · ready · blocks DP-36

Without a network, or when the tile server is down, the map style can fail to load. The map is then blank, and the vehicle's marker, dots and line aren't drawn either. That is the app's main question unanswered, for instance in an underground garage.

- [ ] Handle the failed style load: fall back to an empty style inside the app
- [ ] Draw the marker, dots and line on that fallback, on Home and in the raw data
- [ ] Load the real style when the network is back

**Done when:** In flight mode with an empty map cache, Home shows the marker and the phone's own place.

**See:** [User interface](docs/design/ui.md)

## High

### DP-5: Tracking comes back after a reboot or an app update
Feature · M · needs a decision · related DP-2

Tracking stays off after a reboot, an app update or a *Force stop*, and only the banner on Home says so. Phones often restart at night for updates, so the next parkings are missed. After a Force stop Android doesn't let an app start itself, so that case stays with the banner.

- [ ] Decide: resume by itself, or only a notification with *Start*. Proposal: resume if it was on, otherwise do nothing
- [ ] Remember that tracking was on. This changes the 2026-12-23 decision to store nothing
- [ ] React to the reboot and to the app update; check what Android allows without background location, and fall back to a notification

**Done when:** After a reboot with tracking on, recording goes on or a notification says it doesn't. With tracking off, nothing happens.

**See:** [Keep tracking](docs/specs/keep-tracking.md), [Location](docs/design/location.md)

### DP-6: Activity updates follow the permission and the recording
Bug · S · ready · related DP-1

Without activity estimates GPS never rests, so this costs battery without a sign of it.

- [ ] Start the updates when the permission is granted while tracking; now that waits for the next *Start*
- [ ] End a registration that outlived a process that died while tracking; now it lasts until the next *Start* or *Stop*

**Done when:** Granting the permission during a recording gives estimates within a minute or so, and none come in when nothing is recorded.

**See:** [Location](docs/design/location.md)

### DP-7: Stop keeps the locs of the last still period
Bug · S · ready

While GPS rests, *Stop* within a minute of waking the phone loses the locs that were still to be repeated, so the end of a still period is missing from the log.

- [ ] Write the waiting locs when the recording stops

**Done when:** A test stops a recording after a long sleep, and the log holds the still period up to the stop.

**See:** [Location](docs/design/location.md)

### DP-8: See why the app stopped
Feature · M · ready · related DP-2, DP-14

Nothing records a crash or why Android ended the app, so a failure on the phone can only be described as "it stopped". This makes every other bug easier to fix, and keeps everything on the phone.

- [ ] Keep the last uncaught errors in a small file
- [ ] Read Android's own list of the app's last exits (Android 11+)
- [ ] Show both in About, with a button to copy or share
- [ ] Optionally add them to the export

**Done when:** A forced crash shows up in About after reopening, with its time and stack trace.

**See:** [Export format](docs/design/export-format.md)

### DP-9: Notification when the app thinks you parked
Feature · M · ready · related DP-19, DP-24, DP-26

A wrong parking is easiest to correct while you still stand next to the car. Now you have to open the app to see what it made of the trip. It says where the vehicle is and asks nothing: "Was this your car?" was rejected earlier.

- [ ] Short spec: when it appears, for which vehicles, and the setting that turns it off
- [ ] Notification with the vehicle and the place, and *Change location*
- [ ] It follows a corrected or withdrawn parking, instead of piling up

**Done when:** Ending a trip gives one notification; *Change location* opens the editor for that parking.

**See:** [Parking first](docs/specs/spot-first-ui.md)

### DP-10: Reserve a vehicle for the next trip
Feature · M · needs a decision · related DP-20

Where several vehicles stand together, such as at home, the next trip takes the closest pin, which may be the wrong vehicle. A reservation makes it take the right one.

- [ ] Spec: how long a reservation lasts, how to see it and how to cancel it
- [ ] The next trip takes the reserved vehicle's pin instead of the closest one
- [ ] *Navigate* to a vehicle reserves it, with a setting to turn that off

**Done when:** With two vehicles side by side, the reserved one moves with the next trip.

**See:** [Brainstorm](docs/product/brainstorm.md), [Vehicles](docs/specs/vehicles.md)

### DP-11: Require green checks on main
Task · S · for the owner · related DP-32

`main` is protected, but GitHub doesn't require the `checks` and `lint` status checks there, so a red PR could be merged. Agents can't change repository settings.

- [ ] Owner: in the branch protection of `main`, require `checks` and `lint`

**Done when:** GitHub refuses to merge a PR with a red or missing check.

**See:** [Workflow](docs/development/workflow.md)

## Medium

### DP-12: Give the real reason when tracking fails
Bug · S · ready · related DP-2

A wrong reason sends the user to the wrong solution.

- [ ] Give a database error while saving a loc its own reason; now it shows as `LocationUnavailable`
- [ ] Give a refused foreground start (`IllegalStateException`) its own reason; now it can show as `PermissionRevoked`
- [ ] Clear the message when *Start* is tapped; now it stays until the next successful start, also while the permission prompt is up

**Done when:** Each failure has its own text, and an old one is gone after tapping *Start*.

**See:** [Location](docs/design/location.md)

### DP-13: Show that the backup copy is healthy
Improvement · S · ready · related DP-3, DP-17

A failing backup is only written to the system log. About shows when the last one was made, but nobody looks there until it is needed.

- [ ] Warn when backups keep failing or the last one is old, with the limit as a setting
- [ ] *Back up now* in Settings › Data & storage
- [ ] Say on Android 7–10 that there is no backup copy

**Done when:** With the backup folder made unwritable, the app says so without opening About.

**See:** [Data storage](docs/design/data.md)

### DP-14: Keep Android from putting the app to sleep
Improvement · S · ready · related DP-2, DP-8

Some phones, Samsung's among them, restrict apps in the background to save battery. The app neither checks for that nor mentions it.

- [ ] Read whether the app is restricted, and show it in About
- [ ] A hint beside the ones for background location and notifications, with a button to the right system screen

**Done when:** On a phone that restricts the app the hint shows; after lifting the restriction it is gone.

**See:** [Keep tracking](docs/specs/keep-tracking.md)

### DP-15: Measure the app with years of data
Task · M · ready · blocks DP-17 · related DP-16, DP-23

The log grows for ever, and several screens watch all of it: Home reads every park pin ever made, and the number of locs is counted live. Nobody knows yet when that gets slow.

- [ ] Make a database of several made-up years
- [ ] Measure opening Home, one saved loc, and one backup copy
- [ ] Fix what is slow, or make a ticket of it

**Done when:** The measured times for 1, 3 and 5 years are written down.

**See:** [Data storage](docs/design/data.md), [Data levels](docs/specs/data-levels.md)

### DP-16: Make long time ranges finish while tracking
Improvement · M · ready · related DP-15, DP-23

A week recorded without a gap of 5 minutes takes several seconds on a 4-core computer (estimated from a day), and longer on the phone. A new loc starts it over, so *Last 7 days* or *All* may never finish while tracking.

- [ ] Keep the last result per block; the outcome stays exactly the same
- [ ] Only if that isn't enough: a bounded segment length, or cutting blocks. Needs the owner's approval

**Done when:** *Last 7 days* finishes and stays up to date while tracking, on a week without gaps.

**See:** [Track segmentation](docs/specs/track-segmentation.md)

### DP-17: Make backup copies cheaper
Improvement · M · blocked · blocked by DP-15 · related DP-1, DP-3, DP-13, DP-23

While tracking, the whole database is copied every 30 minutes. The data levels spec estimates 80 MB a year, so that becomes a lot of writing every day, for battery and storage both.

- [ ] Skip the copy when hardly anything was added, as during a night of standing still
- [ ] Make the interval depend on the size, or wait for the charger

**Done when:** The amount written per day is measured before and after, and no more than a set time of data can be lost.

**See:** [Data storage](docs/design/data.md)

### DP-18: Share where a vehicle is parked
Feature · S · ready · related DP-37

"Where did you leave the car?" now takes a screenshot or a phone call. Only the data export can be shared.

- [ ] A share icon next to *Navigate*: the vehicle's name, a map link and the note, through Android's share sheet

**Done when:** The shared text opens the right place in a maps app on another phone.

**See:** [Brainstorm](docs/product/brainstorm.md)

### DP-19: Home-screen widget and shortcuts
Feature · M · ready · related DP-9

The answer without opening the app.

- [ ] Widget with the tracked vehicle's place, its distance and *Navigate*
- [ ] Launcher shortcuts per vehicle
- [ ] Quick Settings tile to start and stop tracking

**Done when:** The widget follows a new parking without opening the app.

**See:** [Parking first](docs/specs/spot-first-ui.md), [Navigation](docs/design/navigation.md)

### DP-20: Placing one vehicle never moves another
Bug · M · ready · related DP-10

Saying where one vehicle stands can, rarely (15 of 40,000 random days), let an earlier trip take another tracked vehicle beside its start at the next look. A pin has room for one `keptMillis` only, and a new pin beside the one a trip took lets that trip choose again (`placeVehicle`).

- [ ] Keep the start of the trip on the pin it left from; `PinChain.stoodElsewhere` must look there too
- [ ] Database migration with its test, if a column is needed
- [ ] Let the random-day test check that the other vehicles stay put

**Done when:** The random-day test passes with that check on, for all 40,000 days.

**See:** [Park pins](docs/specs/park-pins.md)

### DP-21: Make the app usable with TalkBack and large text
Improvement · M · ready

Some parts are only drawn, so a screen reader finds nothing there.

- [ ] Timeline: an own description for each item; the Canvas has one summary now
- [ ] Accuracy ring: a way to set it without dragging
- [ ] Vehicles on the map: readable and selectable
- [ ] Settings and Filters: the switches have no name (`SettingItem`, `SwitchRow`), and in Settings each is met twice, as its row too. Make the row `toggleable` with `Role.Switch` and give the `Switch` no action of its own
- [ ] Check every screen at the largest text size: `scripts/ui-shots.py --looks large` ([pictures](docs/development/ui-shots.md)); the map and dialogs aren't on those

**Done when:** A parking can be found, corrected and navigated to with TalkBack alone.

**See:** [User interface](docs/design/ui.md)

### DP-22: Delete my own data
Feature · M · needs a decision · related DP-23, DP-28, DP-35

The app keeps a full history of where you were, and offers no way to delete any of it except by removing the app.

- [ ] Decide what goes along: parkings and notes, and whether the backup copy is made anew at once
- [ ] Delete a time range
- [ ] Delete everything, backup copy included

**Done when:** A deleted range is gone from the map, the export and the next backup copy, and a restore of an older one warns that it comes back.

**See:** [Data storage](docs/design/data.md)

### DP-23: Data levels: keep the history without all raw locs
Epic · L · needs a decision · related DP-15, DP-16, DP-17, DP-22

Raw data grows without a limit. The draft spec stores periods as a second level, so old raw locs can go. Not scheduled; deleting can't be undone, so the owner decides first.

- [ ] Answer the ten open questions in the spec with the owner
- [ ] A: store periods as level 2, nothing deleted (T43 is done; needs question 1)
- [ ] B: read long time ranges from level 2
- [ ] C: delete raw data older than a set age, say 2 months
- [ ] Maybe, D: one loc per period of standing still
- [ ] Maybe, E: approximated tracks
- [ ] Maybe, F: drop uninteresting periods
- [ ] Maybe, G: a space limit that degrades data step by step
- [ ] Maybe, H: keep only the park locs of old periods

**Done when:** Each slice has its own ticket; no data is deleted before A and B are in use.

**See:** [Data levels](docs/specs/data-levels.md)

### DP-24: Parking timer
Feature · M · needs a decision · related DP-9

Paid parking has an end time, and the app knows both when and where you parked. A reminder that counts in the walk back is something a normal alarm can't do.

- [ ] Spec: setting the end time, one reminder or more, and what a new trip does to it
- [ ] Set *paid until* on a parking and see the time left on Home
- [ ] Reminder in time to walk back, with *Navigate*

**Done when:** The reminder comes on time with the phone asleep, and disappears when the vehicle leaves.

**See:** [Brainstorm](docs/product/brainstorm.md)

### DP-25: Fewer false stops during a stroll
Improvement · M · ready · related DP-1, DP-29, DP-30, DP-31

Slow walking with GPS errors that drift together is sometimes seen as standing still. Google's activity estimates are the main candidate to tell them apart; now they only count afterwards, for the class.

- [ ] Evaluate the estimates as evidence in the segment-type likelihood, on the test journeys and real tracks
- [ ] Build it if it helps

**Done when:** The numbers of false and missed stops, before and after, are in the spec.

**See:** [Track segmentation](docs/specs/track-segmentation.md), [Test journeys](docs/development/test-journeys.md)

### DP-40: Make correcting a wrong place easier
Improvement · M · needs a decision

What the first [UX review](docs/design/ux.md#reviewing) found on the way from Home to a corrected pin. Each is a proposal.

- [ ] A vehicle that has left still has *Navigate* as its main button, to where it no longer is. Proposal: only *Mark as parked* there
- [ ] On Home the pencil is the only sign for changing something, and it opens the name and look; *Change location* is behind the arrow. Proposal: show the pencil only in the raised sheet
- [ ] While choosing the place, nothing tells which vehicle it is for. Proposal: give the middle pin that vehicle's look
- [ ] Suspected, check first: *Set here* ends in the low sheet for a detected place, but in the raised one for a place chosen on the map
- [ ] At the largest text size the number of a detected place doesn't fit its circle
- [ ] Shoot what has no picture yet: a vehicle that left, the distance line, the tracking banner, many vehicles, a long name

**Done when:** The owner has decided on each, and what was chosen is built.

**See:** [Users](docs/product/users.md), [Navigation](docs/design/navigation.md#home)

## Low

### DP-26: Proper icons and a calm notification
Bug · S · ready · related DP-9

The launcher icon doubles as the notification icon. It is a filled square, and Android shows only the outline there, so it probably appears as a plain block.

- [ ] Own one-colour icon for notifications
- [ ] Adaptive launcher icon, with a themed version
- [ ] *Stop* on a fresh service briefly shows and removes the notification; avoid that flicker

**Done when:** The status bar shows a recognisable P, and *Stop* never flashes a notification.

**See:** [User interface](docs/design/ui.md)

### DP-27: Finish the dark theme
Improvement · S · needs a decision

The app follows dark mode, but the map stays light and the first window is light, which probably gives a flash at opening.

- [ ] Dark first window
- [ ] Decide on a dark map. It was kept light on purpose

**Done when:** Opening the app at night shows no white screen.

**See:** [User interface](docs/design/ui.md)

### DP-28: Protect the backup copy
Improvement · M · needs a decision · related DP-3, DP-22, DP-35

The backup copy lies unencrypted in `Documents/DudePark/`, with the whole location history, photos and number plates. Copies of earlier installs pile up there.

- [ ] Decide: encrypt or not. A forgotten password means the data is gone
- [ ] Offer to clean up copies of earlier installs after a restore

**Done when:** The choice is in the decision log, and after a restore the user can remove the old copies.

**See:** [Data storage](docs/design/data.md)

### DP-29: Estimate how long GPS errors hang together
Task · M · ready · related DP-25

The setting `detection.errorCorrelationMinutes` (τ) is one fixed guess for everyone.

- [ ] Estimate τ from the user's still periods
- [ ] Check that the smaller σ of long stops doesn't keep separate visits to one place apart too often

**Done when:** The estimate and its effect on the test journeys are in the spec.

**See:** [Still period gaps](docs/specs/still-period-gaps.md)

### DP-30: Test detection on what a real walk shows
Task · S · blocked · related DP-25

Made-up walks may miss what goes wrong in a real one. The repo is public, so the walk itself never goes in: only what was odd about it is rebuilt. Waits for an export from the owner.

- [ ] Owner: export a real walk (Settings › Data & storage › Export) and share it in the chat
- [ ] Rebuild what was odd about it as a test journey

**Done when:** A test journey fails on the old behaviour for the same reason as the real walk.

**See:** [Test journeys](docs/development/test-journeys.md)

### DP-31: T19: hide short pauses within one transport type
Improvement · M · postponed by the owner · related DP-25

A stop at a traffic light is still drawn as a stop in the middle of a ride. Since T43 it mostly has the class of the ride around it; not drawing it is what is left.

- [ ] Build T19 as specced in [#42](https://github.com/BagelOrb/dude-park/issues/42), when the owner says so

**Done when:** A ride with traffic lights shows as one ride.

**See:** [Track segmentation](docs/specs/track-segmentation.md)

### DP-32: Test the parts that only the phone checks now
Task · M · blocked · blocked by DP-33 · related DP-11

No test starts the real app, so drawing on the map and the real tracking service are only checked on the owner's phone.

- [ ] Smoke test on an emulator: open the app, start and stop tracking
- [ ] Pictures of the main screens from that emulator, with the map and the dialogs, which `scripts/ui-shots.py` lacks; to look at, not to compare ([decision](docs/decisions.md))
- [ ] Automatic PRs for library updates

**Done when:** CI fails when the app crashes at opening.

**See:** [Testing](docs/development/testing.md)

### DP-33: Run on more than one kind of phone
Task · S · ready · blocks DP-32, DP-35

The APK only contains `arm64-v8a` native code (MapLibre), to stay small for the one test phone. It doesn't install on emulators (x86_64) or 32-bit phones.

- [ ] Add x86_64 to a build for emulators
- [ ] For a release: drop the `abiFilters` in `app/build.gradle.kts`, or ship an App Bundle or an APK per kind

**Done when:** The app installs and draws its map on an x86_64 emulator.

**See:** [Build](docs/development/build.md)

### DP-34: Sign releases with a secret key
Task · M · needs a decision · blocks DP-35 · related DP-3

Anyone can sign with the committed debug key. A different key can't update the installed app, so this is also a move for the owner's own data. The signing key of the current app never changes: that would break updates.

- [ ] Decide when to switch, and where the key is kept
- [ ] Try the move: backup copy, uninstall, install, restore
- [ ] Release signing in the build, with the key outside the repo

**Done when:** A release APK is signed with the secret key, and the move has been tried with real data.

**See:** [Build](docs/development/build.md), [Data storage](docs/design/data.md)

### DP-35: Ready for a public release
Epic · L · blocked · blocked by DP-33, DP-34 · related DP-22, DP-28, DP-38

Only needed if other people are going to use the app.

- [ ] Decide on a licence: the repo is public, but has none
- [ ] Privacy policy, and an explanation before asking for background location
- [ ] Release build: smaller code, and a workflow that makes it
- [ ] List of the open-source licences used, in About
- [ ] Check the target Android version (35 now) and the other rules of the app store at that moment

**Done when:** Someone else can install a signed release and read what happens to their data.

**See:** [Build](docs/development/build.md)

### DP-36: Map of the surroundings without a network
Feature · M · blocked · blocked by DP-4

After the fallback the marker shows without a network, but on an empty background.

- [ ] Save the map around each parking when it is made, within a space limit
- [ ] Check what the tile server allows

**Done when:** In flight mode the streets around a tracked vehicle still show.

**See:** [User interface](docs/design/ui.md), [Brainstorm](docs/product/brainstorm.md)

### DP-37: Share vehicles with the household
Epic · L · needs a decision · related DP-18

When someone else moves the car, the app still shows the old place. What would be shared is the vehicles and where they stand, not anyone's location log.

- [ ] Decide: a server or a synced folder. The app has neither now
- [ ] Decide whose word counts when two phones saw the same car
- [ ] Spec and slices

**Done when:** A trip on one phone moves the vehicle on the other.

**See:** [Brainstorm](docs/product/brainstorm.md)

### DP-38: More languages and miles
Feature · M · ready · related DP-35

The app is in English, with metres and kilometres only.

- [ ] Distances in feet and miles where the phone is set to that
- [ ] Choose the first other language and translate
- [ ] Check that longer texts fit

**Done when:** The app follows the phone's language and units.

**See:** [User interface](docs/design/ui.md)

### DP-39: Use the space in landscape and on tablets
Improvement · M · ready

Only the Timeline adapts to a low screen; Home has one layout for all.

- [ ] Put the sheet beside the map on wide screens

**Done when:** In landscape, the map and the vehicle's buttons are visible together.

**See:** [User interface](docs/design/ui.md)
