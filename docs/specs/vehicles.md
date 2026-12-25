# Spec: Vehicles

**Status:** built · **Tickets:** T46 (vehicles, the detail view), T47 (it was another one), T48 (exact place, note, photo) · **Changed since:** every pin is of a
vehicle from the start, which is unknown until the user says something about it ([data](../design/data.md#vehicles))

## Goal
A pin stands for one of my cars or bicycles, not just for "a car". Tapping it opens a view that says which one it is, shows its last
trip and lets me manage it.

## Out of scope
- Sharing with the household, so that their trips move my pins too: an [idea](../product/brainstorm.md#household) for later. It needs an account or
  a server, which the app doesn't have.
- Recognising a vehicle by itself (Bluetooth, the way it drives).
- Vehicles for spots set by hand: a parking mark doesn't tell what is parked there.

## User stories
1. I tap a pin on the home map and see the details of what is parked there.
2. I see the last trip: when, how long, how far, and its way on the map.
3. I give my car a name and its own pin: a logo and a colour, a picture I have, or one I take now. It keeps them wherever it is parked.
4. Two cars stood close together and the app moved the wrong one. I say which one it was, and both pins are right again.
5. The pin is a little off. I put it exactly where the car is, and driving off still takes it.
6. I note "level 2, row C" and take a photo of the place.
7. An update of the app, a backup and a restore lose none of it.

## Vehicles (T46)
- A **vehicle** has a transport, a name, a logo, a colour and possibly a picture, which goes before the logo. What isn't set comes from
  the settings of its transport, as for a pin without a vehicle.
- A pin has a vehicle only once the user says something about it: tapping the icon in the details and choosing a name or a look makes it. So a bus ride leaves no vehicle.
- **A trip carries the vehicle along:** the new pin has that of the pin the trip took. A trip that took none gets the vehicle of the pin it
  replaces at its end, as before that is thought to be the same car. When the pin a trip took only gets a vehicle later (a restore), the pins after it get it too.
- **Two vehicles can stand side by side.** A new pin replaces the pins within `pins.nearMeters`, but not that of another vehicle than its own.
- Home shows the newest pin of each vehicle, and one without a vehicle only while it is the newest of its transport: that may
  be a bus.
- **Last trip:** the trip that ended at the pin, read from the log as the keeper does, over the `pins.catchUpHours` before it.
- Pictures are cut to a square and scaled to `pins.vehiclePicturePixels`, and stored in the database, so that the backup holds them.

## It was another one (T47)
*Not this one?* in the detail view lists the other pins of that transport, the other vehicles, and *A new one*.

| Chosen | Effect |
|--------|--------|
| Another one that is parked | The trip that ended last of the two is that one's. Its pin gets the other vehicle, the pin that stood where that vehicle was goes, and the pin the trip wrongly took comes back. |
| One that is under way | The same, for the trip that is going on: the tapped pin goes and the other comes back. |
| One that isn't parked, or a new one | The pin gets that vehicle, and the pin its trip wrongly took comes back. |

- When no trip took anything, the two pins exchange their vehicles.
- Where the two stood side by side is where the app went wrong: all trips since then were the other one's, not only the last.
- When the trip took none and was thought to be with what stood where it arrived, that one comes back.
- The user's word is final: no trip from before takes the pin that came back, and the one that went stays gone.
- Both have a vehicle afterwards, also without a name, or the app couldn't tell them apart.
- *Undo* puts all of it back, unless a trip has changed one of the pins since or has ended and left another.

## Exact place, note, photo (T48)
- *Move the pin*: the map moves under a fixed pin, as on the home screen. The app keeps the place it found itself, by which it knows the
  pin's trip, and uses the user's for everything else: the map, *Navigate*, and which pin a next trip takes. A trip from before the move doesn't take it any more.
- A note and one photo per parking, not per vehicle: a next trip leaves them in the history. A new photo replaces the old one.
- A pin with any of these stays when the end of its trip turns out a little elsewhere.
- *It was here* on a spot passes its note and photo on to the parking mark that this makes.
- For parking marks too. A possible spot isn't stored, so it has none.
- Photos are scaled to at most `pins.spotPhotoPixels` and stored in the database, in a table of their own, so that lists don't read them.

## Tickets
- **T46: Vehicles and the detail view.** Table, migration, restore, the vehicle carried along by the keeper, the pin's look, the last trip.
- **T47: It was another one.** Blocked by T46.
- **T48: Exact place, note and photo of a parking.** Blocked by T46.

## Done when
The three tickets are merged, and a database of version 6 with data opens in the newest version with every row intact.
