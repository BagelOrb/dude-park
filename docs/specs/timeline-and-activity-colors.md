# Spec: Activity colours and the Timeline tab

**Status:** T16 done, T17 built, T20 done (its Move part with T18) · **Tickets:** T16 [#39](https://github.com/BagelOrb/dude-park/issues/39) (done), T17 [#40](https://github.com/BagelOrb/dude-park/issues/40) (built), T20 [#49](https://github.com/BagelOrb/dude-park/issues/49) (done)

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
| Unknown | `TILTING`, `UNKNOWN`, no estimate | see *Unknown* below | no information |

- **Validation:** slots 1–3 are the validated first three of the reference
  categorical palette. They pass the all-pairs colour-vision check in both
  modes (worst ΔE 12.6 light / 12.8 dark). Still and Unknown are neutrals,
  not categorical hues.
- **Shortfall:** the hues do not reach 3:1 contrast everywhere.
  - Light mode against the basemap (~#f8f4f0): orange 2.63, aqua 2.32 and
    blue 3.77 (only blue passes).
  - Dark mode: the aqua↔orange tritan ΔE is only 3.9.
- **Relief (a second cue):** colour is not the only carrier.
  - Every coloured dot gets a 1 dp dark outline (`#1f1f1f` at 70 % alpha in
    light mode, white at 70 % in dark mode). Outside it sits the existing 2 dp
    surface ring.
  - The tap card names the class.
  - The legend uses both colour and name.

  This is accepted as the remedy for the shortfall (see
  [decisions](../decisions.md)).
- **Unknown:**
  - dots: white fill with a 1.5 dp grey (`#8a8a8a`) ring. The grey ring
    replaces the white ring; there is no other ring.
  - timeline bars: surface fill, a 1 dp `#8a8a8a` outline and a 45° hatch in
    `#8a8a8a`, so it is visible on a light surface.
  - Track column ticks: a hollow ring.
- **Code:** the classes are `core.model.ActivityClass`, the rules that give
  one are in `domain.detection.ActivityClasses`, and `ActivityColors` gives
  the class colours for light and dark. They are
  defined once and used by the map, the timeline and the tap card legend.
- **Legend:** colour is never the only cue. The tap card names the activity,
  and a legend with the five classes sits on the map (a collapsible overlay card,
  moved out of the Filters sheet) and at the top of the Timeline.
- **Class of an estimate (one rule everywhere):** sum the confidence per
  class over the estimate's types, take the argmax, and break ties in the
  order Vehicle > Bicycle > On foot > Still > Unknown. An empty or all-zero
  estimate is Unknown. The map and the timeline bars both use this rule; it
  replaces `mostLikely()` for colouring. Example: WALKING 40, RUNNING 30,
  STILL 45 gives On foot (70 against 45).
- **Class of a loc:** the class of the estimate matched to the loc, using the
  same match as the tap card (the latest estimate at most
  `detection.estimateMaxAgeMinutes` before the loc). No match means Unknown.
- **Class of an interval** (a stationary point, a pause, a Move, "most
  time"): `intervalClass`, defined once in
  `domain.detection.ActivityClasses` and reused by [T19](track-segmentation.md).
  - Each estimate is valid from its timestamp until the next estimate or
    `detection.estimateMaxAgeMinutes`, whichever is earlier.
  - Clip each estimate's validity to the interval and sum the clipped
    duration per class (the class of each estimate is the one-class rule
    above).
  - Take the argmax with the same tie order. With no coverage the class is
    Unknown.
  - Optional `exclude` set of classes (default empty): their time is dropped
    before the argmax. T19 passes `{Still, Unknown}` for a Move's transport
    class; if nothing remains, the result is Unknown.

  A stop is usually Still. A stop that Google calls Vehicle is a red flag
  worth seeing.
- **Map:** the dots' fill is the class colour, with the outline and surface
  ring described under *Relief*. The accuracy circles stay neutral. The track
  line is coloured by activity since T20 (below).
- **Terms:** *activity class* is one of the five classes above, the colouring
  unit for estimates, locs and intervals. It is also added to the
  [glossary](../glossary.md).

## Coloured track and regions (T20)
A region of track on the map takes the label that occurs most in it, and
Unknown is never a vote: one Walking estimate among Unknown ones makes the
region On foot. Most-occurring is measured as estimate validity time, which
equals the count for estimates at a fixed interval and stays right when the
interval varies.
- **Region class (map only):** `intervalClass(start, end, estimates, maxAge,
  exclude = {Unknown})`. If no other class remains, the region is Unknown.
  Still is kept: a region where Google mostly said Still is drawn Still.
  (T19's *transport* class also excludes Still, because it asks which
  transport surrounds a stop; T20 shows what happened.)
- **Change to T16:** stationary points on the map now use this rule too, so a
  stop with Still and Unknown estimates is Still, not Unknown. The Timeline
  (T17) classes its stops and Moves the same way; only its Activity bars show
  Unknown estimates as they are, since they show the raw estimates.
- **Regions:**
  - a stationary point (or a T19 pause): its period;
  - a line piece between two successive *visible* map points A and B (after
    hiding inaccurate locs): from A's end time (a stationary point's end, a
    loc's time) to B's start time. If that interval is empty (B starts at or
    before A ends), the piece takes the class of the estimate matched to B
    with the same exclude rule. If B starts more than
    `detection.maxGapMinutes` after A ends, the piece is Unknown: a gap in
    the recording makes no claim;
  - a Move from segmentation: its time span; its locs are drawn in the
    Move's class instead of their own matched estimate, because one estimate
    per loc is noisier than the majority over the Move. This part was built with
    [T18](track-segmentation.md#built-t18).
- **Lone locs** (not in a stop or Move) keep the class of their matched
  estimate (T16).
- **Line style:**
  - each piece is drawn in its class colour (light palette, as the dots), 3 dp
    wide with round caps and joins, over a 5 dp casing in the outline colour
    (`#1f1f1f` at 70 %), so the colour reads on the light basemap;
  - Still pieces are solid Still grey. Unknown pieces are `#8a8a8a` and
    **dashed** (2 dp dash, 2 dp gap), so Still and Unknown differ by more than
    colour. MapLibre's dash pattern is not data-driven, so the line uses
    layers filtered on the class property: solid and dashed (Unknown), each
    with its own casing layer. As built, the Unknown casing is dashed with the
    same pattern, so the gaps show the basemap, and dashes have butt caps;
  - the line source holds one feature per piece (points − 1 features) with a
    `class` and a `color` property, rebuilt when the filters change, as the
    dots are.
- **Tap card:** unchanged (the line has no tap target).

## Timeline tab (T17)
- **Tabs:** four tabs: Status, Map, **Timeline**, Account. The icon is
  Material Symbols `timeline` (outlined), copied in as a vector drawable like
  the others. `Routes`, `AppTab` and `tabForRoute` get a `TIMELINE` route in
  its own nested graph. Back from any tab other than Status goes to Status;
  back from Status leaves the app ([ui](../design/ui.md)).
- **Axes:** time runs top to bottom, newest at the top, along the long axis.
  The width is split into columns:
  - **Time gutter** (48 dp): hour labels, minute ticks at the current zoom,
    and a full-width rule with the date at each local midnight.
  - **Activity (Google)** (the widest column): for each estimate, a horizontal
    stacked bar from its time until the next estimate. The bar is cut at
    `detection.estimateMaxAgeMinutes` and left empty beyond that, so gaps show.
    The segments are the five classes, each the sum of its types'
    confidences, normalised to the bar's width, in a fixed order: Vehicle,
    Bicycle, On foot, Still, Unknown. An empty or all-zero estimate is one
    Unknown segment. There is a 2 px surface gap between segments.
  - **Track (our detection)** (24 dp): a band coloured by what detection made
    of the GPS locs. Stationary periods are drawn grey, single or moving
    locs as thin ticks in their class colour. It uses the full detection
    pipeline (segmentation, bridging, pauses), which is merged before T17.
- **Range and zoom:**
  - The range is the map's time filter (the shared `map.timeRange`
    setting) with the same chips at the top, then the legend below them, so
    the two tabs always show the same data.
  - Pinch zooms the time scale from 10 minutes to 24 hours per screen
    height; it starts at 2 hours per screen. Vertical drag scrolls, and the
    content follows the finger (dragging down shows newer time).
  - "Now" is at the top. Scrolling is clamped to [the start of the oldest
    data in the time range, now]. Pinch is anchored at the focal point.
  - Zoom and scroll live in `TimelineViewModel`, so they survive tab
    switches and rotation.
- **Tap:**
  - A tap in the Track column hits the nearest loc or stop within 24 dp. A tap
    in the Activity column shows the estimate covering that time.
  - The card shows the time, the estimate's full list of types with
    confidences, and the stop or loc there. *Show on map* opens the Map tab
    centred on that point.
  - When nothing is hit, the card shows the time and "No data", and *Show on
    map* is disabled.
- **Drawing:** a single Canvas driven by `scrollable` and `transformable`
  with a visible-span cull, with no chart library, so a week stays smooth.
- **Accessibility:** the Canvas has a `contentDescription` summarising the
  visible span, for example "Timeline 14:00–16:00, mostly Vehicle" (the
  interval class of the span). Per-item semantics are out of scope
  (a follow-up in TODO).
- **Data:** `TimelineViewModel` uses the same repositories, `DataSource`
  ([T14](data-export.md)) and settings as the map. Timeline geometry
  (time → y, the bars from estimates) is a pure function in
  `feature.timeline`, tested without Android.
- **Empty state:** "No activity estimates in this time range". When the
  permission is missing, a short note says activity is not recorded, with
  the same text as Status.

## Tickets

### T16: Activity colours · #39
- Test-first:
  - the `ActivityClass` mapping for all 8 types;
  - the one-class rule: WALKING 40, RUNNING 30, STILL 45 gives On foot; ties
    break Vehicle > Bicycle > On foot > Still > Unknown; an empty or all-zero
    estimate is Unknown;
  - the class of a loc (match and no match);
  - `intervalClass`: validity until the next estimate or the max age,
    clipping to the interval, the argmax with the tie order, and no coverage
    gives Unknown;
  - a table-driven `ActivityColors` test that pins the light and dark hexes.
- The map's dot colours and outlines, and the tap card's class name.
- The legend (colour and name) on the map.
- Docs: [ui](../design/ui.md), glossary (activity class), decisions.

### T20: Coloured track and regions · #49
**Blocked by:** T16 (#39, done). The Move part belongs to T18 (#41).
- Test-first:
  - a stop of Still and Unknown estimates is Still; of Unknown only is
    Unknown; one Walking among Unknowns is On foot; ties follow the tie order;
  - the majority is by time, not count (a 1-minute Walking estimate and three
    10-second Still estimates is On foot);
  - a line piece's interval is A's end to B's start; an empty interval uses
    the estimate matched to B; a piece across more than `maxGapMinutes` is
    Unknown;
  - hidden locs are not line endpoints; the feature count is visible points
    − 1; lone locs keep their matched class;
  - the line features carry `class` and `color`; Unknown pieces are in the
    dashed layer's filter only.
- The line layers (casing, solid, dashed Unknown) with data-driven colour.
- Docs: [ui](../design/ui.md), decisions.

### T17: Timeline tab · #40
**Blocked by:** T16 (#39) for the colours, T13 (#36) for the shared
time-range setting, and T14 (#37) for `DataSource` (all done).
- Test-first:
  - the time → y mapping with zoom, and the clamping to
    [oldest data, now];
  - the bars from estimates (cut at the max age, normalised, classes in a
    fixed order);
  - day boundaries across a DST change, and the day rule when the zone
    changes;
  - the tap hit test (24 dp, nothing hit);
  - `AppTabsTest`: the four tabs appear in order, each navigates, and back
    from Timeline returns to Status.
- The tab with its `TIMELINE` route and icon, the Canvas timeline, the tap
  card and *Show on map*.
- Docs: [ui](../design/ui.md), decisions.

## Done when
T16, T17 and T20 are merged with green checks and the docs describe what was
built.
