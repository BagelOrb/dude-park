# Spec: Park pins

**Status:** built, revised by T45 ([#143](https://github.com/BagelOrb/dude-park/issues/143): the closest pin, only moving pins) · **Tickets:** T38 (recorded and kept, [#104](https://github.com/BagelOrb/dude-park/issues/104)), T39 (map overlays, logos, [#105](https://github.com/BagelOrb/dude-park/issues/105))

## Goal
The app remembers by itself where the car and the bicycle are: a pin appears where a drive or a ride ended and goes when the next
one starts there.

## Out of scope
- Telling a car from a bus or train: Google's estimate has one class for them, so a bus ride leaves a pin too (delete it by hand).
- Several cars or bicycles by name (later: [vehicles](vehicles.md)).
- Pins in the export file: they follow from the log it already holds. While an export is open no pins are shown.

## User stories
1. I park, walk off, and find a car pin at the car, also days later.
2. I drive off from the pin and it disappears.
3. Cycling away from home leaves the car's pin alone.
4. If I only want the pins I have to move, a bus ride leaves none.
5. I switch the map between the pins, the raw data, both or neither.
6. I choose the logo and colour of each pin.
7. An update of the app changes none of my pins, logos or other data.

## Trips
The keeper runs the analysis of the Map (detection, always with merging, and [classification](activity-classification.md)) over the recent
log and reads **trips** from the track, for Vehicle and Bicycle apart. So a ride without any estimate counts too.

- A **leg** is a line piece of that class. Standing still is never part of a trip, whatever Google says.
- Legs with less than `pins.minStopMinutes` (5) between them are one trip, so a traffic light or a jam doesn't end it.
- Two legs around a recording gap of at most `detection.maxBridgeGapMinutes` (30) are one trip too when the place changed by
  more than `pins.nearMeters` over the gap: the ride went on unrecorded (a tunnel).
- A trip counts when it got at least `pins.minTripMeters` (300) away from its start: one wrong estimate at a desk makes no pin.
- A trip that lies within a trip of the other class doesn't count (a bicycle taken for a car for a minute).
- **Start and end place.** The class can lag a minute or two behind, in which a car covers a kilometre. So the start moves back,
  and the end on, over pieces classed Still, or classed On foot without really being so, up to the stop they lead to, by at most
  `pins.minStopMinutes`. A piece classed On foot is really on foot at a pace of at most `pins.walkMetersPerMinute` (120); faster,
  only when the estimate at its end says On foot too, as a run does and a slow ride doesn't; above `pins.runMetersPerMinute` (300:
  faster than anyone runs) never.
- A walk to or from the transport can end up in one Move with the ride. So up to `pins.minStopMinutes` at a walking pace at either
  end of a trip isn't part of it, when an estimate in it says On foot: without one it is slow driving or parking. A trip that begins
  slowly can have begun at every place along that part. At the end the walk or run starts at the
  first On foot estimate that no Vehicle or Bicycle estimate follows: a single wrong estimate within a ride is ordinary noise. What
  comes before it is slow driving or parking. There a run is left out too: the pace can be up to `pins.runMetersPerMinute`, or the
  walking pace if that is set higher.
- **A late start.** Google often notices a ride a minute or two late, and the class follows. When the ride left is then not known,
  and class, pace and Move there are those of the minutes before. So the ride can also have begun at every place passed up to
  `pins.estimateLagMinutes` (3) before the trip's beginning, back to a stop. Of that time only `pins.lateStartWalkMinutes` (1) can
  have been at a walking pace or slower, counted to the nearest loc: more would take the pin of a parked car that one walks past on
  the way to a bus. This widens only which pin is taken, not the trip's time, length or start.
- **Known limit:** the class can lag behind, as Google's does, on a short walk from the car. The pin is then off by the part of the walk that was still
  classed Vehicle, some 80 m per minute. When the class turns to *On foot* only near the end of the walk, or not at all, the pin is up to
  about 300 m from the car. So it can be with a walk of two minutes after minutes of slow parking, about 150 m off. The log looks the
  same as that of slow parking. With estimates two minutes late the pin is often about 160 m from the car. Riding off takes such a pin
  when it is the closest one within `pins.takeMeters` of where the ride can have begun.
- **Known limit:** a wrong On foot estimate in the very last minute of a ride, at cycling pace, looks like the start of a run. The
  pin is then one minute's travel early, up to about 300 m (`pins.runMetersPerMinute`; 250 m at 15 km/h), and riding off leaves it there
  until it is deleted.
- **Known limit:** without any estimate speed is all there is. A car crawling at 200–280 m/min (12–17 km/h) can leave the car pin
  about 1200–1700 m short and a bicycle pin at the parking place; at 150 m/min there is only the bicycle pin. A bicycle ridden off at 150 m/min is taken to have been walked, and its
  old pin stays, 1.5 km back in that test.
- **Known limit:** a car that covers its whole way at about 200 m/min (12 km/h), with speeds in the locs, can be classed Bicycle
  although Google says Vehicle: its pin is then a bicycle pin, and the car's earlier one stays.
- **Known limit:** boarding a bus within `pins.takeMeters` of the parked car takes the car's pin, as does boarding one up to about three
  minutes (`pins.estimateLagMinutes`) after running or cycling past that area. A smaller distance prevents it, but leaves more old pins.
- A trip has **ended** once `pins.minStopMinutes` have passed since its last leg, or when tracking stops.

## Pins
| Event | Effect |
|-------|--------|
| A trip ended | A pin of its class at the end place. It replaces pins of that class within `pins.nearMeters` (100). |
| A trip started | The pin of its class closest to its likeliest start is removed, among those within `pins.takeMeters` (500) of a place where it can have begun. Only that one. |
| A trip went on after a pin was set (tracking was stopped and started) | The pin inside the trip is removed. |
| *Delete* on a pin | It is removed and doesn't come back; *Undo* brings it back. |

- A trip takes one pin, once: when its pin is gone for good, or the user deleted it on the way, it doesn't take the next closest one.
  So a pin that is set and taken within one look (the app was gone, or the pins were off) is stored too, as removed.
- The distance is there because pins and starts can be some 300 m off, while a bus boarded across town must leave the car's pin alone.
  At its highest (100 km) the closest pin practically always goes. It is never less than `pins.nearMeters`.
- Only the class of the trip counts: cycling away leaves the car's pin.
- [Parking marks](../design/data.md#parking-marks) are the user's own ground truth: never added, moved or removed by this.
- **Decisions stay open for a while.** The class of a ride can turn as it goes on (a bicycle ride whose first minutes look like a drive). So what
  trips did in the last 40 minutes (`detection.maxBridgeGapMinutes` + 2 × `pins.minStopMinutes`), or since the start of a trip that went on in
  that time, is decided anew at each look: a pin comes back when the trip that took it is no longer in the track, and a pin goes when its own
  trip isn't. Older decisions are final, and so is every removal by the user. What one trip did becomes final as a whole.
- **A merge opens them again.** When the user merges an activity period or undoes that, what trips did from that period on is decided anew, as far
  as it lies in the last `pins.catchUpHours`. This request is kept in memory only: when the app is killed before the look that follows is done,
  pins older than the open decisions stay as they were.
- A removed pin stays in the table with who removed it (a trip or the user) and when, so looking at the same log again doesn't add it again.
- Pins are shown whatever the time range is: a car parked last week is still there.
- **When:** after each saved loc, when tracking stops, and at app start. A look covers the open decisions and the 40 minutes
  before them; the first one after a start covers `pins.catchUpHours` (24), and so does the one after a restore. A
  trip in the first 40 minutes of a log that is cut there does nothing: its beginning may be missing. A look analyses nothing when all its locs are within half of `pins.minTripMeters` of the first, as
  no trip can be in them. Looks run beside the recording, one at a time, so a slow one
  holds up no loc; when tracking stops, a running one is abandoned for the last. A failure is logged and never stops tracking.
- **Only moving pins:** with `pins.onlyMove` (off) a trip leaves a pin only when it took one; otherwise it does nothing, also not to
  the pins where it ends. A trip that starts within `pins.takeMeters` of the last parking mark leaves a pin too, unless a pin of its
  own class was set after it: correcting a spot by hand deletes the pin, so there would be none left to move. A mark has no transport,
  so a drive and a ride both can leave from it. Pins that are there when it is switched on stay. When it is switched off, trips of the last
  `pins.catchUpHours` can still get their pin at the next start of the app.
- `pins.automatic` (on) switches it off; the pins that exist stay until deleted.

## Map overlays
Two chips on the map, each a setting:
- **Park pins** (`map.showParkPins`): the pins.
- **Raw data** (`map.showRawData`): everything recorded or derived from it: locs, track, stops, parking marks,
  ticks. The layer switches in *Filters* choose within it. Off also hides the legend, the
  control bar and the action sheet; the selection stays for the Timeline, whatever is tapped. An export opens with it on.

Tapping a pin opens a card with its class, time and *Delete*. Just under its tip a tap is for the stop where the trip ended.

## Logos
`pins.vehicleIcon`, `pins.bicycleIcon` and `pins.vehicleColor`, `pins.bicycleColor` are settings with a list of options, in
Account › Settings › Park pins. Defaults: a blue car and a green bicycle, close to the colours of their classes. The choices are
15 logos (car, electric car, van, truck, bus, train, motorcycle, moped, scooter, bicycle, cyclist, electric bicycle, parking sign, star,
heart) and 8 colours.

## Keeping it
- Pins: table `park_pins`, database version 5, an additive migration; in the backup copy and merged on restore (a pin that is
  already stored, removed or not, is skipped).
- Logos, colours and switches: settings, so in `settings.json` and in the backup.

## Tickets
- **T38: Pins are recorded and kept.** Trips, the pin rules, the table with its migration, the keeper wired into tracking, the `pins.*`
  rule settings, restore. Done when a simulated drive leaves one pin and driving off removes it, also after a restart.
- **T39: Pins on the map.** The two overlays, the pins with their logos and colours, the card with *Delete* and *Undo*. Blocked by T38.

## Done when
Both tickets are merged, and a database of version 4 with data opens in version 5 with every row intact.
