# Spec: Tracked vehicles

**Status:** done · **Tickets:** T49 (matching, spots set by hand), T50 (Home), T51 (adding a vehicle), T52 (*tracked* instead of *own*)

What this calls *Other places* is now *Detected places*, in *Change location* ([ui](../design/ui.md#home-homescreen--homeviewmodel)).

## Goal
The app follows the cars and bicycles that I told it about, and nothing else, unless I ask. That makes it more reliable, and a bus or a
taxi leaves nothing on my map.

## Words
- **Tracked vehicle:** one the user has told the app about. Whose it is doesn't matter: owned, rented, borrowed or lent out. On screen it
  has no such label: it is there, with its icon and its name. What one doesn't want to track is left alone, and needs no label either.
- **Guess:** where the app thinks something was parked, without knowing that it was a tracked vehicle. It is about where one
  *has* parked, never about where one could. So the app never says "suggested" or "possible parking spot".

## Out of scope
- Asking "was this your car?" after a trip that began near it: a bus commuter would get it every day.
- Telling a car from a bus, and a slow drive that is taken for cycling ([known limits](park-pins.md#trips)).
- A notification or widget.

## User stories
1. I add my car, say where it is, and from then on the app moves its pin when I drive.
2. I take a taxi, and nothing changes on my map.
3. The app missed a drive. I open *Other places*, choose the right place, and it is still my red car.
4. A bus took my car's pin. I choose the place where the car stood under *Other places*, also when it stood there for days, and it is back.
5. I don't know what to add yet, so I let the app find it, and claim a guess later.
6. I return a rental car and remove it.

## Showing, not telling
- A pin is the icon the user chose. There is no sentence about what the app thinks or who said so.
- **A guess is see-through with a dashed outline**, on the map and in lists. The numbered places under *Other places* are too.
- A pin that was left is faded.

## Which vehicle a trip was with (T49)
| Rule | Why |
|------|-----|
| Of the pins within `pins.takeMeters` of the start the closest goes, but a guess has to be more than `pins.nearMeters` closer than a tracked vehicle | A taxi that stopped beside my car must not take over its next trip. A guess at the bus stop, 200 m from my car, does keep the car where it is when I board there |
| Only the newest place of a tracked vehicle counts, and what the user said later goes before that | A car stands in one place |
| A trip that took no pin is with no tracked vehicle, also when it ends beside one | It didn't start there. Where the car is shown is then already within `pins.nearMeters` |

Guesses are stored whether they are shown or not, so showing them changes nothing about the tracked vehicles. `pins.onlyMove`, which threw them away, goes. Who had it on
sees no guesses.

## Spots set by hand (T49)
- What the user says about a place is about a vehicle: *It was here* and *Somewhere else* keep the one that was shown. A guess
  that is corrected becomes a tracked vehicle.
- It is stored as a park pin that was **set by hand**: no trip has to end there for it to stay. The next trip that starts there takes it, and only a trip of that vehicle does.
- The trip that the app thought had moved the vehicle away from where it really was, still going on or ended, was with another vehicle: when its end shifts later, it leaves no place of this one.
- Pointing out a place within `pins.nearMeters` of its pin moves that pin.
- Said while the app thinks the vehicle is under way, that trip was with something else.
- Parking marks that were made on Home before stay as they are. Marks from the raw data map too.
- A trip that was with a vehicle one doesn't track, such as a bus, needs no word about that vehicle: saying where the tracked one stands is enough (T52).
  So *Other places* has where a trip took a tracked vehicle in the last `pins.candidateHours`, however long it stood there. A ride
  that came back there since goes before that old pin.

## Home (T50)
- Every tracked vehicle is there where it is parked or was last. One without any spot isn't, until it is put somewhere.
- `pins.showGuesses` (on): also the newest guess of each transport, after the tracked vehicles, as long as it is the newest of its transport (also
  than the last place of a tracked vehicle that has left) and not beside a tracked
  vehicle. One that has left only when there is nothing else. Off, guesses are only under *Other places*, and in the history when asked for.
- *Other places* lists guesses whether they are shown or not, none older than `pins.guessDays` (14).

## Adding a vehicle (T51)
- **+** on Home opens a map around where the phone is, `pins.addMapMeters` (1000) wide, with a pin in the middle to put in the right
  place, and the guesses. Tapping a guess chooses that place. Car or bicycle, and a name if wanted. A vehicle is never added without a place.
- **First open:** without a vehicle and a guess, Home offers *Add vehicle* and *Start tracking*.
- After adding or claiming one, while guesses are shown: *Hide guesses?*, which can be told not to ask again (`pins.askAboutGuesses`).
- Removing a vehicle, with the bin beside its name while it is edited, takes it off Home and can be undone right after; its parkings stay in the history with its name and look, and no trip is linked to it any more. Without
  either, its parkings are guesses again.

## Tickets
- **T49: Trips follow the tracked vehicles, and so do spots set by hand.** Matching rules, database version 12, corrections.
- **T50: Home shows the tracked vehicles, guesses look like guesses.** Blocked by T49.
- **T51: Add and remove a vehicle, first open.** Blocked by T50.
- **T52: Tracked instead of own, no *Not mine*.** The words everywhere, and *Other places* has the place a vehicle left lately.

## Done when
The tickets are merged, a database of version 11 opens in version 12 with every row intact, and the test journeys score no worse.
