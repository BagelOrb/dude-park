# Spec: Vehicles

**Status:** built · **Tickets:** T46 (vehicles, the detail view), T47 (it was another one), T48 (exact place, note, photo)

What this calls *Other places* is now *Detected places*, in *Change location* ([ui](../design/ui.md#home-homescreen--homeviewmodel)).

## Goal
A pin stands for one car or bicycle, not just for "a car". Tapping it opens a view that says which one it is, shows its last
trip and lets me manage it.

## Out of scope
- Sharing with the household, so that their trips move my pins too: an [idea](../product/brainstorm.md#household) for later. It needs an account or
  a server, which the app doesn't have.
- Recognising a vehicle by itself (Bluetooth, the way it drives).
- Vehicles for spots set by hand: a parking mark doesn't tell what is parked there.

## User stories
1. I choose a vehicle on the home map, by its pin or its chip, and see its details right there, not on another screen.
2. I see the last trip without asking for it: when, how long, how far, and its whole way on the map.
3. I give my car a name and its own pin: a logo and a colour, a picture I have, or one I take now. It keeps them wherever it is parked.
4. Two cars stood close together and the app moved the wrong one. I say which one it was, and both pins are right again.
5. The pin is a little off. I put it exactly where the car is, and driving off still takes it.
6. I note "level 2, row C" and take a photo of the place.
7. An update of the app, a backup and a restore lose none of it.

## Vehicles (T46)
- A **vehicle** has a transport, a name, a logo, a colour and possibly a picture, which goes before the logo. What isn't set comes from
  the settings of its transport, as for a pin without a vehicle.
- Every pin is of a vehicle, the same one as the pins that trips connect it with. It isn't [tracked](tracked-vehicles.md) until the user says something about it at
  any of them, by tapping the icon in the details, so a bus ride leaves no vehicle that the lists offer.
- **A trip carries the vehicle along:** the new pin has that of the pin the trip took. A trip that took none is with none of the
  tracked vehicles (T49). When the pin a trip took only gets a vehicle later (a restore), the pins after it get it too.
- **Two vehicles can stand side by side.** A new pin replaces the pins within `pins.nearMeters`, but not that of another vehicle than its own.
- Home shows the newest pin of each tracked vehicle, and a guess only while it is the newest of its transport and `pins.showGuesses` is on: that may
  be a bus.
- **Last trip:** the trip that ended at the pin, read from the log as the keeper does, over the `pins.catchUpHours` before it. The map
  shows all of it as soon as the details open.
- **Current trip:** once a trip took the pin, and the vehicle stood nowhere else since, it is that trip instead: from the spot to the newest
  loc. It grows with each loc, and Home shows all of it without opening the details.
- Pictures are cut to a square and scaled to `pins.vehiclePicturePixels`, and stored in the database, so that the backup holds them.

## It was another one (T47)
*Swap vehicle*, next to *Navigate* in the details, lists the other tracked vehicles of that transport and *New vehicle*. When it was none of them, a bus say, it is about
where the tracked one is: *Other places* has the place it stood ([T52](tracked-vehicles.md#spots-set-by-hand-t49)).

| Chosen | Effect |
|--------|--------|
| Another one that is parked | The trip that ended last of the two is that one's. Its pin gets the other vehicle, the pin that stood where that vehicle was goes, and the pin the trip wrongly took comes back. |
| One that is under way | The same, for the trip that is going on: the tapped pin goes and the other comes back. |
| One that isn't parked, or a new one | The pin gets that vehicle, and the pin its trip wrongly took comes back. |

Of a guess no trip was wrong: what is chosen stands there, and no longer where the app had it.

- When no trip took anything, the two pins exchange their vehicles.
- Where the two stood side by side is where the app went wrong: all trips since then were the other one's, not only the last.
- The user's word is final: no trip from before takes the pin that came back, and the one that went stays gone.
- Both are tracked vehicles afterwards, also without a name, or the app couldn't tell them apart.
- *Undo* puts all of it back, unless a trip has changed one of the pins since or has ended and left another.

## Exact place, note, photo (T48)
- *Move the pin*: the map moves under a fixed pin, as on the home screen. The app keeps the place it found itself, by which it knows the
  pin's trip, and uses the user's for everything else: the map, *Navigate*, and which pin a next trip takes. A trip from before the move doesn't take it any more.
- A note and one photo per parking, not per vehicle: a next trip leaves them in the history. A new photo replaces the old one.
- A pin with any of these stays when the end of its trip turns out a little elsewhere.
- *It was here* on a spot passes its note and photo on to the pin that this makes.
- Adding any of these to a guess, or moving it, makes its vehicle a tracked one: one doesn't do that for a bus.
- For parking marks too. A possible spot isn't stored, so it has none.
- Photos are scaled to at most `pins.spotPhotoPixels` and stored in the database, in a table of their own, so that lists don't read them.

## Tickets
- **T46: Vehicles and the detail view.** Table, migration, restore, the vehicle carried along by the keeper, the pin's look, the last trip.
- **T47: It was another one.** Blocked by T46.
- **T48: Exact place, note and photo of a parking.** Blocked by T46.

## Done when
The three tickets are merged, and a database of version 6 with data opens in the newest version with every row intact.
