# Spec: The parking spot first

**Status:** built, but the details no longer tell what the app saw around a spot (level 2, [#184](https://github.com/BagelOrb/dude-park/issues/184)) · **Ticket:** [#141](https://github.com/BagelOrb/dude-park/issues/141)

## Goal
Opening the app answers one question: where did I park? What backs the answer lies behind it, a level at a time. Raw data is the
deepest level, for finding out why the app is wrong.

## Levels
| Level | Question | Screen |
|-------|----------|--------|
| 0 | Where is it? | Home: one map with a sheet that gives the best guess and **Navigate** |
| 1 | Not there; where else? | the same map and sheet, opened up: other possible spots, numbered |
| 2 | Why there? | the details of a spot: what the app saw around it, and what one can do about it |
| 3 | What was recorded? | Raw data: the full map and the timeline, in developer mode only |

Settings, history and tracking are beside this path. Nothing that existed before is gone; it moved (see below).

## Choices
- **No tabs.** Tabs say that four things matter equally, and one does.
- **One map.** The other spots appear on the map one is looking at, so one compares places instead of screens.
- **The app hedges** (by the look of a pin instead of in words since [T50](own-vehicles.md#home-t50)). It says "Probably parked here", and it gives no percentage, as it has none that means anything. What the user
  pointed out is said plainly.
- **A correction is a parking mark** (a park pin set by hand since [T49](own-vehicles.md#spots-set-by-hand-t49)). *It was here* and *Somewhere else* store a mark, which the app never removes by itself, and take a
  wrong pin away. An earlier mark stays in the history, with its note: the one made last is the one that counts. A park pin would go at
  the keeper's next look, as no trip ends there. A mark holds until a later drive or ride ends in a pin; one that the keeper takes back
  or that the user removes doesn't count.
- **A tracking problem shows on the home screen**, because without tracking the answer is out of date.
- **Settings are split by what they are about**, so *Adjust detection* on a spot opens the ones that decide spots.

## Where everything went
| Before | Now |
|--------|-----|
| Status tab | Settings › Tracking; a banner on the home screen when something is wrong |
| Map tab, with filters, layers, playback, marks | Settings › Advanced › Raw data (developer mode), or *Show raw data* on a spot |
| Timeline tab | the other view of the raw data |
| Park pins on the map | the home screen; still an overlay of the raw data's map |
| Account › Settings | Settings › Parking detection, Tracking › Recording settings, Data & storage › Backup settings, Advanced |
| Map settings | Settings › Advanced › Raw map display (developer mode) |
| *Reset all*, *Save to file*, *Load from file* | the menu of Settings |
| Account › Data | Settings › Data & storage |
| Account › About | Settings › About |
| GPS check | Settings › Advanced (developer mode) |
| Opened export | opens the raw data, also without developer mode |

## Not in it
- A notification after parking, and a widget.
- Street names: looking them up would send places to a server.
