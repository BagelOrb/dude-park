# Spec: Trip history

**Status:** first version built · **Tickets:** #269

## Goal
See on a map where a vehicle has been, trip by trip, and put it right when a trip was missed or given to the wrong one. It replaces the
list of parkings, from which nothing could be done.

## Out of scope
- Days or weeks to choose from, a calendar, searching a place, statistics, sharing a trip.
- Joining, splitting or deleting trips, or changing a drive into a bicycle ride.
- Trips themselves in the database: they are worked out from the log each time ([DP-20](../../TODO.md) plans to store them).
- New locs while the history is open.

## User stories
1. I open my car's history and see its last trips, on the map and in a list.
2. I scroll the list back, and the map goes along.
3. I choose a trip, on the map or in the list; the map zooms to it. I choose it again and the map is back where it was.
4. A drive isn't there. I look at all trips, find it, and say it was with my car.
5. A bus ride was given to my car. I say that it is of no vehicle, and my car is back where it stood.

## Ways considered
| | Way | Presses to put a missed trip right, from Home | Why (not) |
|-|-----|-----|-----|
| A | **A map above a list of its own, opened from the vehicle** | the menu, history, *All trips* (2), the trip, the vehicle: 6 | The list tells when, the map where; each leads to the other. Chosen |
| B | The history as another state of Home's sheet | the same | Home's map, sheet and back would do two jobs, which puts finding the vehicle at risk |
| C | Only the map, with a slider for the time | more: a slider is hard to aim | Nothing says which trip is which; that is what the raw data already are |

## Behaviour
### Which trips
- Opened with *History* in the menu beside the vehicle's name; it then has only the trips of that vehicle, or all when it is a guess. With no vehicle on Home a clock icon on the map there opens it. The chip on
  the card chooses: *All trips*, a vehicle (removed ones too, faded), or *Unassigned*.
- Trips are drives and bicycle rides. The filter icon beside it adds *Walking* and *Standing still*, both off at first, whichever vehicle is chosen.
- A trip is of the vehicle whose park pin it left at its end. A guess, or no pin, is *Unassigned*.

### Card and map
- The map has the last `pins.historyTrips` (10) trips, each in the colour of its vehicle, with the pin where it ended. The card lists them, the newest first.
- Scrolling moves the map's ten along: from the first one in view on. The lines follow at once, the camera when the list comes to rest, so it doesn't
  jump about. Older trips are looked up shortly before the end of the list, or at once when the list is too short to scroll.
- The map belongs to the user after that: more trips being found doesn't move it.

### One trip
- A tap on its row, line or pin selects it. The map zooms to it, the others fade, the row unfolds. The same tap, or back, unselects it, and the map returns
  to exactly where it was, unless the list has been scrolled to others. Scrolling the list meanwhile leaves the camera alone.
- The row has a chip for every tracked vehicle of its transport and *Unassigned*; the one it has is chosen. One press gives the trip to another, with *Undo*.
- It stays in the list until it is unselected, also when it is no longer of the vehicle that is shown.
- *Parking* leads to all about where it ended, with its note and photo, when there is a pin.
- A trip still under way can't be given away: it has no end yet.

### What giving a trip away changes
Only that trip, by the rule that the user's word never changes what another trip did:

| | Then |
|-|------|
| The pin at its end | is of the new vehicle; a new pin when there was none |
| The new vehicle was nowhere later | it stands at the end of the trip, and no longer where it was before |
| It was somewhere later, or the user has said since where it stands | that stays, and the pin is one it has left |
| The vehicle it was wrongly given to | is back where the trip took it from, or was there until it was seen somewhere else. The order in which trips are put right makes no difference |

After that the park pin keeper leaves every trip up to then as it is (`trip_said_millis`, [data](../design/data.md#park-pins)); only later ones still move pins, until the user [merges a period](park-pins.md).

### Time
The log is read back a day at a time, only as far as needed for the list, and each day once. For one vehicle the days without a pin of it are skipped.

## Done when
- The stories work on the pictures and in tests, a next look of the park pin keeper changes nothing back, and Home has no list button any more.
