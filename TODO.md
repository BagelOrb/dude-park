# TODO

All open work, the most important first. Only work an agent can (partly) do, plus the few steps that wait for the owner; the owner verifies on the
phone, so there are no phone-check items. Finished items are removed; the specs and the [decision log](docs/decisions.md) keep the history.

- **Order** is importance: first what loses data or parkings, or keeps the app from daily use; then what makes the answer better or
  quicker; then comfort, and what only a public release needs. Move an item when that changes.
- **Number:** an item keeps its DP number when it moves, and a number is never used again. Next free number: DP-54.
- **Size** is a rough guess: S is one small PR, M one or two, L several.
- **Chosen:** the owner said to do it, so it goes before the others under its heading. **Postponed:** not to be started until the owner says so.
- **Needs a decision:** the owner answers first; a proposal helps. New ideas start in the [brainstorm](docs/product/brainstorm.md).

**Who works on what** (31 December 2026). Look here and at the open PRs before starting an item, and keep it up to date:

| State | Items |
|-------|-------|
| Chosen, not started | DP-20, DP-25 |
| Waits for the owner | DP-10, DP-11, DP-27, DP-28, DP-30, DP-34, DP-37, DP-50 |
| Open, not chosen yet | DP-26, DP-29, DP-32, DP-33, DP-35, DP-36, DP-38, DP-39, DP-41 to DP-49, DP-51 to DP-53 |
| Postponed by the owner | DP-15, DP-19, DP-22, DP-23, DP-24, DP-31 |

## Highest

Nothing now.

## High

### DP-10: Reserve a vehicle for the next trip
Feature · M · needs a decision · related DP-20, DP-45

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

### DP-25: Fewer false stops during a stroll
Improvement · M · chosen · related DP-29, DP-30, DP-31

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
- **Lost:** merging activity periods no longer moves pins; the user does that with *Change location* or *Swap vehicle*. This reverses a decision of 2026-12-25
- **Exception:** a restore still looks at the last 24 hours, as it brings in new data
- **Not touched:** the suggested places, the Timeline and the map, which never change a pin

Steps:
- [ ] Store what each trip did: its start, end, class and the pin it took, or none; and until when trips are final. Database migration with its test, and restore
- [ ] A stored choice stays when pins change, also before the trip is final; only other locs or estimates can change it
- [ ] Remove what this makes needless, such as the new look after a merge, and update the [decision log](docs/decisions.md) and the spec
- [ ] Let the random-day test check that the other vehicles stay put

**Done when:** On random days with user edits in between, no edit changes the pin of a vehicle it isn't about, also after a restart of the app.

**See:** [Park pins](docs/specs/park-pins.md)

### DP-42: Selecting a vehicle doesn't open its card
Improvement · S · ready · related DP-43, DP-45, DP-46

Selecting another vehicle raises the sheet with its details. It should only show that vehicle; opening the card is up to the user. This reverses a [decision](docs/decisions.md) of 2026-12-29.

- [ ] Selecting a vehicle, by its chip or its pin, leaves the sheet as low or as high as it was
- [ ] Settle when the map shows the whole last trip, as that now comes with the details
- [ ] Update the decision log and the docs

**Done when:** With the card closed, selecting another vehicle shows its answer and the card stays closed.

**See:** [User interface](docs/design/ui.md), [Navigation](docs/design/navigation.md)

### DP-43: No flicker when the vehicle's card opens
Bug · S · ready · related DP-42

The sheet slides up smoothly, then the layout changes abruptly: some unused vertical space suddenly collapses. Probably the room for the navigation bar under the answer, which `HomeScreen` takes away at once when the sheet's mode changes; not reproduced yet.

- [ ] Reproduce it, by dragging and by tapping the handle
- [ ] Let that space shrink along with the sheet, and check what else changes at that moment: the pencil, *Share* and the map's camera

**Done when:** Opening and closing the card is one smooth movement, without a jump in the layout.

**See:** [User interface](docs/design/ui.md)

### DP-44: Show the distance as just "350 m"
Improvement · S · ready

"350 m from where you were at 14:05" takes a line of its own. Only the distance is needed.

- [ ] Shorten it to the distance alone
- [ ] Find it a place that takes no vertical space, such as on the line of the name or the time

**Done when:** The distance reads like "350 m", and the closed card is a line lower.

**See:** [User interface](docs/design/ui.md)

### DP-45: *Navigate* only on the opened card
Improvement · S · ready · related DP-10, DP-42

The button should not be visible while the card is closed, only when it is open. The specs now promise it on the closed card, so they change too.

- [ ] Hide *Navigate* while the card is closed
- [ ] Settle whether *Mark as parked*, which takes the same place for a vehicle that has left, goes along
- [ ] Update the specs and the docs

**Done when:** The closed card has no *Navigate*, and opening it shows the button.

**See:** [Parking first](docs/specs/spot-first-ui.md), [User interface](docs/design/ui.md)

### DP-46: Highlight the selected vehicle's pin
Improvement · S · ready · related DP-42, DP-47

On Home all pins look alike, so the map doesn't show which one the card is about.

- [ ] Make the selected vehicle's pin stand out, such as by size or a ring, and draw it on top. Fading the others is taken: a faded pin means that the vehicle has left

**Done when:** With several vehicles on the map, it is clear at a glance which one is selected.

**See:** [User interface](docs/design/ui.md)

### DP-47: Trips in the colour of the vehicle's pin
Improvement · S · ready · related DP-46

The trip history already does this, but Home and the page of a parking draw the trip in a fixed blue, the same as the dot for the user.

- [ ] Draw the trip in the colour of the vehicle's pin on every map that shows a vehicle's trip

**Done when:** A vehicle's trip and its pin have the same colour on every such map.

**See:** [Trip history](docs/specs/trip-history.md), [User interface](docs/design/ui.md)

### DP-48: Smooth zooming on the map
Improvement · M · ready

When the app moves or zooms the map, it jumps at once. It should be a fast, smooth movement that speeds up and slows down, perhaps zooming out a bit extra on the way when that makes it feel smoother.

- [ ] Animate the moves the app makes in `MapCameraDriver`; try MapLibre's own animations first
- [ ] Settle which moves stay instant, such as the first one at opening
- [ ] A touch on the map stops the movement, and a new move takes over from where the map is
- [ ] Update the docs, which say that every move is instant

**Done when:** Selecting another vehicle glides the map there quickly, without a jump.

**See:** [User interface](docs/design/ui.md)

## Low

### DP-49: One form for adding and changing a vehicle
Improvement · M · ready · related DP-50

Adding a vehicle offers fewer choices than changing one: the colour and the picture are missing. The two screens share some parts but each has its own form and state, so they drifted apart.

- [ ] One shared form with all choices: name, number plate, icon, logo, colour and picture
- [ ] Use it for both adding and changing, and remove the separate versions
- [ ] Save the colour and the picture with a new vehicle

**Done when:** Both screens show the same choices from the same code, so a new choice appears in both.

**See:** [User interface](docs/design/ui.md)

### DP-50: Better icons to tell vehicles apart
Improvement · M · needs a decision · related DP-49

The icons include public transport, but nobody needs to know where they parked a bus or a train. Vehicles now differ by icon, colour, logo or picture, name and number plate.

- [ ] Remove the public transport icons, also from the settings; a vehicle that already has one keeps a sensible look
- [ ] Think through how to tell vehicles apart, such as text or initials on the pin, and two vehicles of the same kind. Propose it to the owner with pictures
- [ ] Redo the set of icons to match. The icon also says which kind of trip moves the vehicle, so a pin with only text needs another way to say that

**Done when:** No public transport icon can be chosen, and two cars can be told apart on the map without tapping them.

**See:** [Park pins](docs/specs/park-pins.md), [User interface](docs/design/ui.md)

### DP-51: Show the battery use in the settings
Improvement · S · ready · related DP-53

The app estimates its battery use, but the page is only reachable with developer mode on.

- [ ] Make it reachable from the settings menu for everyone, still clearly as an estimate

**Done when:** Without developer mode, the estimated battery use can be found from the settings menu.

**See:** [Battery](docs/design/battery.md), [Navigation](docs/design/navigation.md)

### DP-52: About as a menu
Improvement · S · ready

About is one long page with all its sections below each other.

- [ ] Make each section a menu item that opens its own page
- [ ] *Copy all* still covers every section
- [ ] Update the spec, which asks for one plain overview

**Done when:** About fits on one screen as a short menu, and every section is one tap away.

**See:** [About overview](docs/specs/about-overview.md), [Navigation](docs/design/navigation.md)

### DP-53: No "(advanced)" in the categories of *Advanced*
Improvement · S · ready · related DP-51

Three categories, such as "Battery use (advanced)", repeat the title of the page they are on.

- [ ] Remove "(advanced)" from those titles, and from the settings spec

**Done when:** No category on the *Advanced* page mentions "(advanced)".

**See:** [Settings](docs/specs/settings.md)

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
Epic · L · needs a decision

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
Task · M · postponed by the owner · related DP-23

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
Epic · L · postponed by the owner · related DP-15, DP-22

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
Epic · L · postponed by the owner · related DP-10, DP-36, DP-37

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
