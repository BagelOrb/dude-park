# Brainstorm

Ideas for where the app could go. **This is not a spec**: nothing here is
decided. When an idea is picked up, write it up in its own article.
Its real decisions go in the [decision log](../decisions.md).

## Core idea
Build a small on-device database of GPS locations, and use smart filters to
find the points where the mode of transport probably changed (for example,
from driving to walking: that's where the car was parked).

## Data
- On-device database of GPS locs
- Smart filters that narrow the locs down to likely mode-of-transport changes
- Pruning: once the database gets too big, delete the points that are unlikely
  to be candidates (picked up in the draft spec [data levels](../specs/data-levels.md))
- Export data

## Map and places
- View locations on a map
- Check nearby parking locations
- View vehicles on the map
- Links to common map apps (open a location in another maps app)
- Share where a vehicle is parked, as text with a map link
- Keep the map around each parking on the phone, for where there is no network
- Parking timer, and more around parking: paying, rules of the place, choosing where to park (DP-24 in [TODO](../../TODO.md))

## Vehicles
- Track recurring vehicles: match a mode change to the known location of a
  previous mode change (for example, "you're walking back to where you left the car")

## Looking after the app itself
From a look at what is missing (2026-12-30); they are or were items in [TODO](../../TODO.md):
- Come back after a reboot; say so when tracking runs but records nothing
- Backup copies that survive a corrupt database
- See in the app why it stopped
- Delete your own data

## Household
- Connect the app with the other people in the household, so that their trips move your pins too. A pin already belongs to a
  [vehicle](../specs/vehicles.md), so what would be shared is the vehicles and where they stand, not anyone's location log. It needs a server
  or a synced folder, and a way to tell whose word counts when two phones saw the same car

## Map modes
- Default: only the parking locations of the current vehicles
- Candidates: parking candidates that didn't pass the default filters
- Explore: all data, with filters on transport and activity patterns
  (first one is being built, see [map explore](../specs/map-explore.md))

## Account
An **Account** tab opens a menu one level deeper. Entries are added only once
they're built: About (being built), preferences, subscription details,
active vehicle types, …

## Settings
- Preferences
- Search and detection sensitivity settings

## Debugging and insight
- Debug modes
- In-depth debugging screens
- Database explorer

## Recording
- Adaptive GPS sampling: choose the interval from the activity estimate (still,
  on foot, vehicle) and from the movement the GPS track itself shows; sample
  densely around likely mode changes and sparsely while still. A large feature,
  and the likely route to the battery must-fix.

## Open questions
- How often to record GPS, and what that costs in battery (background location
  would need extra permissions; see [location](../design/location.md))
- Which signals make up the "smart filters": speed, stops, activity recognition, …
- Where map tiles and parking data come from
