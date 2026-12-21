# Spec: Activity colours and the Timeline tab

**Status:** ready · **Tickets:** T16 [#39](https://github.com/BagelOrb/dude-park/issues/39), T17 [#40](https://github.com/BagelOrb/dude-park/issues/40)

## Goal
Show Google's activity estimates (recorded since T5) as colours: on the map,
each dot is coloured by the activity at its time, and a new **Timeline** tab
draws activity over time along the long axis of the screen.

## Activity colours (T16)
Google reports eight types. For colour they fold into **five classes**,
because a map with more than three categorical hues can't be told apart by
everyone (colour-vision deficiency):

| Class | Types | Colour (light / dark) | Why |
|-------|-------|-----------------------|-----|
| Vehicle | `IN_VEHICLE` | blue `#257de0` / `#338ced` | categorical slot 1 |
| On foot | `ON_FOOT`, `WALKING`, `RUNNING` | orange `#f47230` / `#e76624` | slot 2 |
| Bicycle | `ON_BICYCLE` | aqua `#00b894` / `#00a888` | slot 3 |
| Still | `STILL` | neutral grey `#8a8a8a` / `#9c9c9c` | not moving; recessive |
| Unknown | `TILTING`, `UNKNOWN`, no estimate | white fill, grey ring | no information |

- **Validation:** slots 1–3 are the validated first three of the reference
  categorical palette. They pass the all-pairs colour-vision check in both
  modes (worst ΔE 12.6 light / 12.8 dark), so they are safe on a map. Still
  and Unknown are neutrals, not categorical hues.
- **Code:** `core.ui.ActivityClass` maps each `ActivityType` to its class,
  and `ActivityColors` gives the class colours for light and dark. They are
  defined once and used by the map, the timeline and the tap card legend.
- **Legend:** colour is never the only cue. The tap card names the activity,
  and a legend row with the five classes sits in the Filters sheet and at
  the top of the Timeline.
- **Class of a fix:** the most likely type of the estimate matched to the fix,
  using the same rule as the tap card (the latest estimate at most
  `detection.estimateMaxAgeMinutes` before the fix). No match means Unknown.
- **Class of a stationary point:** the class that holds most of the period's
  time, over the estimates inside it. A stop is usually Still. A stop that
  Google calls Vehicle is a red flag worth seeing.
- **Map:** the dots' fill is the class colour, with the white ring kept. The
  track line and the accuracy circles stay neutral, so that colour means only
  activity.

## Timeline tab (T17)
- **Tabs:** four tabs: Status, Map, **Timeline**, Account. The icon is
  Material Symbols `timeline` (outlined), copied in as a vector drawable like
  the others.
- **Axes:** time runs top to bottom, newest at the top, along the long axis.
  The width is split into columns:
  - **Time gutter** (48 dp): hour labels, minute ticks at the current zoom,
    and a full-width rule with the date at each local midnight.
  - **Activity (Google)** (the widest column): for each estimate, a horizontal
    stacked bar from its time until the next estimate. The bar is cut at
    `detection.estimateMaxAgeMinutes` and left empty beyond that, so gaps show.
    The segments are the five classes, each the sum of its types'
    confidences, normalised to the bar's width, in a fixed order: Vehicle,
    Bicycle, On foot, Still, Unknown. There is a 2 px surface gap between
    segments.
  - **Track (our detection)** (24 dp): a band coloured by what detection made
    of the GPS fixes. Stationary periods are drawn grey, single or moving
    fixes as thin ticks in their class colour. Before T18 exists, this
    column shows the stationary periods from `mergeStationaryPeriods` and a
    tick per other fix.
- **Range and zoom:**
  - The range is the map's time filter (the shared `map.timeRange`
    setting) with the same chips at the top, so the two tabs always show the
    same data.
  - Pinch zooms the time scale from 10 minutes to 24 hours per screen
    height; it starts at 2 hours per screen. Vertical drag scrolls.
- **Tap:** tapping shows a card for that moment: time, the estimate's full
  list of types with confidences, and the stop or fix there. *Show on map*
  opens the Map tab centred on that point.
- **Drawing:** a single Compose `Canvas` in a `LazyColumn`-free custom
  scroller, with no chart library. Only the visible time span is drawn, so a
  week stays smooth.
- **Data:** `TimelineViewModel` uses the same repositories, `DataSource`
  ([T14](data-export.md)) and settings as the map. Timeline geometry
  (time → y, the bars from estimates) is a pure function in
  `feature.timeline`, tested without Android.
- **Empty state:** "No activity estimates in this time range". When the
  permission is missing, a short note says activity is not recorded, with
  the same text as Status.

## Tickets

### T16: Activity colours · #39
- Test-first: the `ActivityClass` mapping for all 8 types, the class of a fix
  (match and no match), and the class of a stationary period (the
  majority of its time).
- The map's dot colours and the tap card's class name.
- The legend in the Filters sheet.
- Docs: [ui](../design/ui.md), glossary (activity class), decisions.

### T17: Timeline tab · #40
**Blocked by:** T16 (#39) for the colours, and T13 (#36) for the shared
time-range setting.
- Test-first: the time → y mapping with zoom, the bars from estimates (cut at
  the max age, normalised, classes in a fixed order), day boundaries across
  a DST change, and the tap hit test.
- The tab with its route, icon and `AppTabs` test update, the Canvas
  timeline, the tap card and *Show on map*.
- Docs: [ui](../design/ui.md), decisions, TODO (phone verification).

## Done when
T16 and T17 are merged with green checks and the docs describe what was
built.
