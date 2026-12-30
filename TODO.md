# TODO

All open work, the most important first. Only work an agent can (partly) do, plus the few steps that wait for the owner; the owner verifies on the
phone, so there are no phone-check items. Finished items are removed; the specs and the [decision log](docs/decisions.md) keep the history.

- **Order** is importance: first what loses data or parkings, or keeps the app from daily use; then what makes the answer better or
  quicker; then comfort, and what only a public release needs. Move an item when that changes.
- **Number:** an item keeps its DP number when it moves, and a number is never used again. Next free number: DP-42.
- **Size** is a rough guess: S is one small PR, M one or two, L several.
- **Chosen:** the owner said to do it, so it goes before the others under its heading. **Postponed:** not to be started until the owner says so.
- **Needs a decision:** the owner answers first; a proposal helps. New ideas start in the [brainstorm](docs/product/brainstorm.md).

**Who works on what** (30 December 2026). Look here and at the open PRs before starting an item, and keep it up to date:

| State | Items |
|-------|-------|
| Being built | DP-1 ([#243](https://github.com/BagelOrb/dude-park/issues/243)), DP-5 ([#250](https://github.com/BagelOrb/dude-park/pull/250)), DP-40 ([#247](https://github.com/BagelOrb/dude-park/pull/247)) |
| Chosen, agents start on the evening of 30 December | DP-12, DP-14, DP-16, DP-17, DP-18, DP-20, DP-25 |
| Waits for the owner | DP-10, DP-11, DP-27, DP-28, DP-30, DP-34, DP-37 |
| Open, not chosen yet | DP-26, DP-29, DP-32, DP-33, DP-35, DP-36, DP-38, DP-39, DP-41 |
| Postponed by the owner | DP-15, DP-19, DP-22, DP-23, DP-24, DP-31 |

## Highest

### DP-1: Use far less battery while moving
Improvement · L · ready · related DP-17, DP-25

GPS rests while the user is still, but polls at high accuracy every minute during all movement. This must be better before any real-world use: an app that drains the phone gets switched off, and then it knows nothing. The owner's phone is needed for the measurements.

- [ ] Write down how to measure drain per hour, and take a baseline; the guessed costs in *Battery use* then become measured ones
- [ ] Use balanced priority where precision isn't needed, and deliver locs in batches (`setMaxUpdateDelayMillis`)
- [ ] Spec for adaptive GPS sampling: the interval follows from the activity estimate and from the movement the GPS itself shows, dense around likely changes of transport. Consider Google's Transition API as a cheap trigger
- [ ] Build adaptive GPS sampling
- [ ] Measure again and record before and after

**Done when:** Drain per hour is recorded before and after, and parkings are found as well as before on the test journeys.

**See:** [Battery](docs/design/battery.md), [Location](docs/design/location.md), [Brainstorm](docs/product/brainstorm.md)

## High

### DP-5: Tracking comes back after a reboot or an app update
Feature · M · needs a decision

Tracking stays off after a reboot, an app update or a *Force stop*, and only the banner on Home says so. Phones often restart at night for updates, so the next parkings are missed. After a Force stop Android doesn't let an app start itself, so that case stays with the banner.

- [ ] Decide: resume by itself, or only a notification with *Start*. Proposal: resume if it was on, otherwise do nothing
- [ ] Remember that tracking was on. This changes the 2026-12-23 decision to store nothing
- [ ] React to the reboot and to the app update; check what Android allows without background location, and fall back to a notification

**Done when:** After a reboot with tracking on, recording goes on or a notification says it doesn't. With tracking off, nothing happens.

**See:** [Keep tracking](docs/specs/keep-tracking.md), [Location](docs/design/location.md)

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
Bug · S · chosen

A wrong reason sends the user to the wrong solution.

- [ ] Give a database error while saving a loc its own reason; now it shows as `LocationUnavailable`
- [ ] Give a refused foreground start (`IllegalStateException`) its own reason; now it can show as `PermissionRevoked`
- [ ] Clear the message when *Start* is tapped; now it stays until the next successful start, also while the permission prompt is up

**Done when:** Each failure has its own text, and an old one is gone after tapping *Start*.

**See:** [Location](docs/design/location.md)

### DP-14: Keep Android from putting the app to sleep
Improvement · S · chosen

Some phones, Samsung's among them, restrict apps in the background to save battery. The app neither checks for that nor mentions it.

- [ ] Read whether the app is restricted, and show it in About
- [ ] A hint beside the ones for background location and notifications, with a button to the right system screen

**Done when:** On a phone that restricts the app the hint shows; after lifting the restriction it is gone.

**See:** [Keep tracking](docs/specs/keep-tracking.md)

### DP-16: Make long time ranges finish while tracking
Improvement · M · chosen · related DP-15, DP-23

A week recorded without a gap of 5 minutes takes several seconds on a 4-core computer (estimated from a day), and longer on the phone. A new loc starts it over, so *Last 7 days* or *All* may never finish while tracking.

- [ ] Keep the last result per block; the outcome stays exactly the same
- [ ] Only if that isn't enough: a bounded segment length, or cutting blocks. Needs the owner's approval

**Done when:** *Last 7 days* finishes and stays up to date while tracking, on a week without gaps.

**See:** [Track segmentation](docs/specs/track-segmentation.md)

### DP-18: Share where a vehicle is parked
Feature · S · chosen · related DP-37

"Where did you leave the car?" now takes a screenshot or a phone call. Only the data export can be shared.

- [ ] A share icon next to *Navigate*: the vehicle's name, a map link and the note, through Android's share sheet

**Done when:** The shared text opens the right place in a maps app on another phone.

**See:** [Brainstorm](docs/product/brainstorm.md)

### DP-25: Fewer false stops during a stroll
Improvement · M · chosen · related DP-1, DP-29, DP-30, DP-31

Slow walking with GPS errors that drift together is sometimes seen as standing still. Google's activity estimates are the main candidate to tell them apart; now they only count afterwards, for the class.

- [ ] Evaluate the estimates as evidence in the segment-type likelihood, on the test journeys and real tracks
- [ ] Build it if it helps

**Done when:** The numbers of false and missed stops, before and after, are in the spec.

**See:** [Track segmentation](docs/specs/track-segmentation.md), [Test journeys](docs/development/test-journeys.md)

### DP-20: What the user says never changes what another trip did
Bug · L · chosen · related DP-10

The owner's rule: no user interaction ever makes the app analyse other trips again; the analysis runs once, to update the pins and to suggest places.

**Now:** each look decides the trips of the last 40 minutes anew, and those of the last 24 hours after a restart of the app. It reads the pins as the user has changed them since, so placing one vehicle can, rarely, let an earlier trip take another tracked vehicle beside its start. Merging activity periods and a restore ask for such a look on purpose.

**The rule in full, agreed by the owner:** new locs may still change what a trip did until the trip is final, about 40 minutes after it. Then that is stored and never decided again. What the user says changes only the vehicles and parkings it is about, never which pin a trip took.

- Literally once, as soon as a trip ends, is too early: a ride that first looked like a drive, or a short stop, could no longer be put right by the locs that follow. Waiting 40 minutes instead would make the notification late
- **Lost:** merging activity periods no longer moves pins; the user does that with *Change location* or *Change vehicle*. This reverses a decision of 2026-12-25
- **Exception:** a restore still looks at the last 24 hours, as it brings in new data
- **Not touched:** the suggested places, the Timeline and the map, which never change a pin

Steps:
- [ ] Store what each trip did: its start, end, class and the pin it took, or none; and until when trips are final. Database migration with its test, and restore
- [ ] A stored choice stays when pins change, also before the trip is final; only other locs or estimates can change it
- [ ] Remove what this makes needless, such as the new look after a merge, and update the [decision log](docs/decisions.md) and the spec
- [ ] Let the random-day test check that the other vehicles stay put

**Done when:** On random days with user edits in between, no edit changes the pin of a vehicle it isn't about, also after a restart of the app.

**See:** [Park pins](docs/specs/park-pins.md)

### DP-17: Stop copying the whole database every half hour
Improvement · M · chosen · related DP-1, DP-15, DP-23

**Why there is a copy at all:** the database is in the app's private storage, which Android deletes with the app, and a file can get damaged. The copy in `Documents/DudePark/` survives both. It doesn't help when the phone is lost, as it never leaves the phone.

**Why the whole database:** no reason was written down. It is the simple way: one file that is a complete database, which a restore can open like any other. Nearly all of it is raw locs and activity estimates that were in the last copy too. What can't be replaced (vehicles, parkings, notes) is tiny, apart from the photos.

**What it costs:** a day adds about 0.2 MB, but each copy writes everything, twice: to a cache file and then to `Documents/`. After a year of non-stop tracking (80 MB, an estimate) that is up to 48 × 2 × 80 MB, over 7 GB a day.

**Decided by the owner:** when the app is removed or the database gets damaged, at most a day of raw locs may be lost, but never a vehicle, parking or note.

- [ ] A small copy of only the vehicles, parkings, notes, photos, corrections and settings, soon after each change, also while tracking; now an edit made while tracking waits for the next full copy
- [ ] The full copy once a day and when tracking stops, no longer every 30 minutes and not at each restart of the app
- [ ] Keep the two kinds apart when deleting old copies, and restore from both

**Done when:** The amount written per day is measured before and after, and a restore brings back every vehicle, parking and note, and all locs but those of the last day.

**See:** [Data storage](docs/design/data.md#backup-copy-and-restore)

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
Bug · S · ready

The launcher icon is a filled square that can't adapt to the phone's icon shape or theme.

- [ ] Adaptive launcher icon, with a themed version
- [ ] *Stop* on a fresh service briefly shows and removes the notification; avoid that flicker

**Done when:** The launcher shows the icon in the phone's shape and theme, and *Stop* never flashes a notification.

**See:** [User interface](docs/design/ui.md)

### DP-27: Finish the dark theme
Improvement · S · needs a decision

The app follows dark mode, but the map stays light and the first window is light, which probably gives a flash at opening.

- [ ] Dark first window
- [ ] Decide on a dark map. It was kept light on purpose

**Done when:** Opening the app at night shows no white screen.

**See:** [User interface](docs/design/ui.md)

### DP-28: Protect the backup copy
Improvement · M · needs a decision · related DP-22, DP-35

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
Task · M · needs a decision · blocks DP-35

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
Feature · M · ready

Without a network the marker shows, but on an empty basemap unless MapLibre still has the streets in its cache.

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

### DP-41: Announce a guess that is linked to its vehicle later
Bug · S · ready

A pin can be added as a guess and be linked to its tracked vehicle only one look later. It is a guess when it is announced, and those are left out while Home has a tracked vehicle, so that parking never gets a notification. Rare: 1 of 1500 random days.

- [ ] Test with a bicycle and a car tracked: `stay(20).cycle(2).stay(5).drive(3).walk(3).stay(30)`
- [ ] Announce the pin once it is linked, unless it is late by then

**Done when:** That day ends with a notification about the car.

**See:** [Notification after parking](docs/specs/parking-notification.md)

## Postponed

### DP-15: Measure the app with years of data
Task · M · postponed by the owner · related DP-16, DP-17, DP-23

The log grows for ever, and several screens watch all of it: Home reads every park pin ever made, and the number of locs is counted live. Nobody knows yet when that gets slow.

- [ ] Make a database of several made-up years
- [ ] Measure opening Home, one saved loc, and one backup copy
- [ ] Fix what is slow, or make a ticket of it

**Done when:** The measured times for 1, 3 and 5 years are written down.

**See:** [Data storage](docs/design/data.md), [Data levels](docs/specs/data-levels.md)

### DP-19: Home-screen widget and shortcuts
Feature · M · postponed by the owner

The answer without opening the app.

- [ ] Widget with the tracked vehicle's place, its distance and *Navigate*
- [ ] Launcher shortcuts per vehicle
- [ ] Quick Settings tile to start and stop tracking

**Done when:** The widget follows a new parking without opening the app.

**See:** [Parking first](docs/specs/spot-first-ui.md), [Navigation](docs/design/navigation.md)

### DP-22: Delete my own data
Feature · M · postponed by the owner · related DP-23, DP-28, DP-35

The app keeps a full history of where you were, and offers no way to delete any of it except by removing the app.

- [ ] Decide what goes along: parkings and notes, and whether the backup copy is made anew at once
- [ ] Delete a time range
- [ ] Delete everything, backup copy included

**Done when:** A deleted range is gone from the map, the export and the next backup copy, and a restore of an older one warns that it comes back.

**See:** [Data storage](docs/design/data.md)

### DP-23: Data levels: keep the history without all raw locs
Epic · L · postponed by the owner · related DP-15, DP-16, DP-17, DP-22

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

### DP-24: Help with everything around parking
Epic · L · postponed by the owner · related DP-10, DP-18, DP-36, DP-37

The app knows when and where you parked, and could help with more than finding the way back. These are ideas for later; each gets its own ticket and spec when it is picked up.

**Paying and time limits**
- [ ] Parking timer: set *paid until* on a parking, see the time left on Home, and get a reminder that leaves time for the walk back, with *Navigate*. It must come on time with the phone asleep, and go when the vehicle leaves
- [ ] Time limits without paying, such as a blue zone: when the parking disc runs out, counted from the arrival the app already knows
- [ ] Reminder to pay, at places where the user paid before
- [ ] Reminder to stop a running parking session when the vehicle leaves
- [ ] Open the user's own parking app from the parking, with the number plate ready to paste
- [ ] What parking costs: note the price, and see the total per month and vehicle
- [ ] Photo of the ticket or receipt, for a fine that isn't right

**Rules of the place**
- [ ] Warn for paid parking, permit zones, or a street that must be empty for a market or cleaning. First find out whether there is open data for it
- [ ] Remember rules the user typed in, and show them when parking there again
- [ ] Permits: which vehicle has one, where it counts, and when it ends

**Choosing where to park**
- [ ] Parkings near the destination: car parks, bicycle parkings, park and ride, from OpenStreetMap
- [ ] What suits the vehicle: price, height limit, disabled parking, charging
- [ ] Places where the user parked before near there, and how long the walk was
- [ ] Free places in car parks, where a city publishes them

**Finding the vehicle again**
- [ ] Floor, row or number of the place in a car park, asked for when GPS is lost on the way in
- [ ] The entrance for pedestrians, and when the car park closes
- [ ] The last metres in a large bicycle parking: direction and distance, or a photo

**While it is parked**
- [ ] Charging: remind when the car should be full and has to make room
- [ ] A bicycle left too long at a station, where it gets removed after some weeks
- [ ] Frost or a storm coming, for a vehicle that stands outside

**Done when:** Each idea is a ticket of its own, or dropped.

**See:** [Brainstorm](docs/product/brainstorm.md)

### DP-31: T19: hide short pauses within one transport type
Improvement · M · postponed by the owner · related DP-25

A stop at a traffic light is still drawn as a stop in the middle of a ride. Since T43 it mostly has the class of the ride around it; not drawing it is what is left.

- [ ] Build T19 as specced in [#42](https://github.com/BagelOrb/dude-park/issues/42), when the owner says so

**Done when:** A ride with traffic lights shows as one ride.

**See:** [Track segmentation](docs/specs/track-segmentation.md)
